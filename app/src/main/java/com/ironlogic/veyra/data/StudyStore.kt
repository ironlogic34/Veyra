package com.ironlogic.veyra.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.util.Revision
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** A video you added to Study. The title is kept so it can be named even if the file goes. */
data class Lecture(val videoId: Long, val title: String, val subject: String, val addedAt: Long)

/** One drawn line. [points] are x, y pairs and [width] is a size, all as parts of the picture. */
data class DrawStroke(val color: Long, val width: Float, val highlighter: Boolean, val points: List<Float>)

/** A named moment in a video, with an optional note, picture and drawing. */
data class Pin(
    val id: Long,
    val videoId: Long,
    val videoTitle: String,
    val positionMs: Long,
    val name: String,
    val note: String = "",
    /** File name of the saved frame; empty = none. */
    val image: String = "",
    val strokes: List<DrawStroke> = emptyList(),
    val stage: Int = 0,
    val dueDay: Long = 0L,
)

/** Lectures and pins, kept in one small file inside the app. */
class StudyStore(context: Context) {
    private val dir = File(context.filesDir, "study")
    private val file = File(dir, "study.json")

    var lectures by mutableStateOf<List<Lecture>>(emptyList())
        private set
    var pins by mutableStateOf<List<Pin>>(emptyList())
        private set

    init {
        load()
    }

    fun isLecture(videoId: Long): Boolean = lectures.any { it.videoId == videoId }

    fun pinsOf(videoId: Long): List<Pin> = pins.filter { it.videoId == videoId }.sortedBy { it.positionMs }

    /** Pins of lectures that are due today. */
    fun due(today: Long = LocalDate.now().toEpochDay()): List<Pin> =
        pins.filter { isLecture(it.videoId) && Revision.isDue(it.dueDay, today) }.sortedBy { it.dueDay }

    fun addLectures(videos: List<VideoItem>, subject: String) {
        val name = subject.trim().ifEmpty { "General" }.take(40)
        val ids = videos.mapTo(HashSet()) { it.id }
        lectures = lectures.filter { it.videoId !in ids } +
            videos.map { Lecture(it.id, it.title, name, System.currentTimeMillis()) }
        store()
    }

    /** Takes a video out of Study. Its pins stay; they belong to the video. */
    fun removeLecture(videoId: Long) {
        lectures = lectures.filter { it.videoId != videoId }
        store()
    }

    /** The saved frame of a pin, or null. */
    fun imageFile(pin: Pin): File? = if (pin.image.isEmpty()) null else File(dir, pin.image)

    /** Adds a new pin (id 0) or replaces the one with the same id. [frame] is saved with a new one. */
    fun save(pin: Pin, frame: Bitmap? = null) {
        val today = LocalDate.now().toEpochDay()
        var saved = pin
        if (saved.id == 0L) {
            val id = System.currentTimeMillis()
            saved = saved.copy(id = id, dueDay = Revision.firstDue(today))
            if (frame != null) {
                val name = "pin_$id.jpg"
                runCatching {
                    dir.mkdirs()
                    File(dir, name).outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    saved = saved.copy(image = name)
                }
            }
        }
        pins = pins.filter { it.id != saved.id } + saved
        store()
    }

    fun delete(pin: Pin) {
        imageFile(pin)?.delete()
        pins = pins.filter { it.id != pin.id }
        store()
    }

    fun review(id: Long, remembered: Boolean) {
        val today = LocalDate.now().toEpochDay()
        pins = pins.map {
            // Practising a pin before it is due does not push it further away.
            if (it.id != id || (remembered && !Revision.isDue(it.dueDay, today))) it else {
                val (stage, due) = Revision.review(it.stage, remembered, today)
                it.copy(stage = stage, dueDay = due)
            }
        }
        store()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val root = JSONObject(file.readText())
            val l = root.getJSONArray("lectures")
            lectures = (0 until l.length()).map {
                val o = l.getJSONObject(it)
                Lecture(o.getLong("v"), o.getString("t"), o.getString("s"), o.getLong("a"))
            }
            val p = root.getJSONArray("pins")
            pins = (0 until p.length()).map {
                val o = p.getJSONObject(it)
                val d = o.getJSONArray("d")
                Pin(
                    o.getLong("i"), o.getLong("v"), o.getString("t"), o.getLong("p"), o.getString("n"),
                    o.getString("o"), o.getString("m"),
                    (0 until d.length()).map { n ->
                        val s = d.getJSONObject(n)
                        val xy = s.getJSONArray("p")
                        DrawStroke(
                            s.getLong("c"), s.getDouble("w").toFloat(), s.getBoolean("h"),
                            (0 until xy.length()).map { k -> xy.getDouble(k).toFloat() },
                        )
                    },
                    o.getInt("g"), o.getLong("u"),
                )
            }
        } catch (_: Exception) {
            // Keep the unreadable file aside instead of writing over it.
            runCatching { file.copyTo(File(dir, "study-unreadable.json"), overwrite = true) }
        }
    }

    private fun store() {
        val root = JSONObject()
        val l = JSONArray()
        lectures.forEach {
            l.put(JSONObject().put("v", it.videoId).put("t", it.title).put("s", it.subject).put("a", it.addedAt))
        }
        val p = JSONArray()
        pins.forEach { pin ->
            val d = JSONArray()
            pin.strokes.forEach { s ->
                val xy = JSONArray()
                s.points.forEach { xy.put(it.toDouble()) }
                d.put(JSONObject().put("c", s.color).put("w", s.width.toDouble()).put("h", s.highlighter).put("p", xy))
            }
            p.put(
                JSONObject().put("i", pin.id).put("v", pin.videoId).put("t", pin.videoTitle)
                    .put("p", pin.positionMs).put("n", pin.name).put("o", pin.note).put("m", pin.image)
                    .put("d", d).put("g", pin.stage).put("u", pin.dueDay),
            )
        }
        root.put("lectures", l).put("pins", p)
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "study.tmp")
            temp.writeText(root.toString())
            if (!temp.renameTo(file)) file.writeText(root.toString())
        }
    }
}
