package com.ironlogic.veyra.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.util.Revision
import com.ironlogic.veyra.util.StudyLogic
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.ThreadLocalRandom

/**
 * Lectures, pins and labels, kept in one small file inside the app. Deleted records stay behind as
 * markers so that syncing does not bring them back. Change it from the main thread only.
 */
class StudyStore(context: Context, private val myUid: String) {
    private val dir = File(context.filesDir, "study")
    private val file = File(dir, "study.json")

    private var allLectures by mutableStateOf<List<Lecture>>(emptyList())
    private var allPins by mutableStateOf<List<Pin>>(emptyList())
    private var allLabels by mutableStateOf(DefaultLabels)

    val lectures: List<Lecture> get() = allLectures.filter { !it.deleted }
    val pins: List<Pin> get() = allPins.filter { !it.deleted }
    val labels: List<PinLabel> get() = allLabels.filter { !it.deleted }

    init {
        load()
    }

    fun lectureOf(videoId: Long): Lecture? = allLectures.firstOrNull { it.videoId == videoId && !it.deleted }

    fun isLecture(videoId: Long): Boolean = lectureOf(videoId) != null

    fun labelOf(id: String): PinLabel? = labels.firstOrNull { it.id == id }

    fun pinsOf(videoId: Long): List<Pin> = pins.filter { it.videoId == videoId }.sortedBy { it.positionMs }

    /** Pins of lectures that are due today. */
    fun due(today: Long = LocalDate.now().toEpochDay()): List<Pin> {
        val ids = lectures.mapTo(HashSet()) { it.videoId }
        return pins.filter { it.videoId in ids && Revision.isDue(it.dueDay, today) }.sortedBy { it.dueDay }
    }

    // ---- lectures -------------------------------------------------------------------------------

    /** [added] carry owner, mediaId and facts about the file; subject and chapter are set here. */
    fun addLectures(added: List<Lecture>, subject: String, chapter: String) {
        val name = subject.trim().ifEmpty { "General" }.take(40)
        val now = System.currentTimeMillis()
        val records = added.map {
            it.copy(subject = name, chapter = chapter.trim().take(60), addedAt = now, updatedAt = now, deleted = false)
        }
        val keys = records.mapTo(HashSet()) { it.key }
        allLectures = allLectures.filter { it.key !in keys } + records
        store()
    }

    fun setPlace(videoId: Long, subject: String, chapter: String) {
        val now = System.currentTimeMillis()
        allLectures = allLectures.map {
            if (it.videoId != videoId || it.deleted) it else it.copy(
                subject = subject.trim().ifEmpty { "General" }.take(40),
                chapter = chapter.trim().take(60),
                updatedAt = now,
            )
        }
        store()
    }

    /** A file of this device got a new id (it came back from the vault): its study things follow. */
    fun moveVideo(from: Long, to: Long) {
        val now = System.currentTimeMillis()
        fun mine(owner: String) = owner.isEmpty() || owner == myUid
        // The old lecture record is kept as deleted, so that paired devices drop it too.
        allLectures = allLectures.flatMap {
            if (it.videoId != from || it.deleted || !mine(it.owner)) listOf(it) else listOf(
                it.copy(deleted = true, updatedAt = now),
                it.copy(videoId = to, mediaId = to, updatedAt = now),
            )
        }
        allPins = allPins.map {
            if (it.videoId != from || !mine(it.owner)) it else it.copy(videoId = to, mediaId = to, updatedAt = now)
        }
        store()
    }

    /** Takes a video out of Study. Its pins stay; they belong to the video. */
    fun removeLecture(videoId: Long) {
        val now = System.currentTimeMillis()
        allLectures = allLectures.map {
            if (it.videoId == videoId && !it.deleted) it.copy(deleted = true, updatedAt = now) else it
        }
        store()
    }

    // ---- pins -----------------------------------------------------------------------------------

    /** The saved frame of a pin, or null. */
    fun imageFile(pin: Pin): File? = if (pin.image.isEmpty()) null else File(dir, pin.image)

    /** Adds a new pin (id 0) or replaces the one with the same id. [frame] is saved with a new one. */
    fun save(pin: Pin, frame: Bitmap? = null) {
        val now = System.currentTimeMillis()
        var saved = pin.copy(updatedAt = now)
        if (saved.id == 0L) {
            // Random digits keep two devices pinning in the same millisecond apart.
            val id = now * 1000 + ThreadLocalRandom.current().nextInt(1000)
            saved = saved.copy(id = id, dueDay = Revision.firstDue(LocalDate.now().toEpochDay()))
            if (frame != null) {
                val name = imageName(id)
                runCatching {
                    dir.mkdirs()
                    File(dir, name).outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    saved = saved.copy(image = name)
                }
            }
        }
        allPins = allPins.filter { it.id != saved.id } + saved
        store()
    }

    fun delete(pin: Pin) {
        imageFile(pin)?.delete()
        allPins = allPins.map {
            if (it.id != pin.id) it else it.copy(
                deleted = true, updatedAt = System.currentTimeMillis(),
                note = "", image = "", strokes = emptyList(),
            )
        }
        store()
    }

    fun setResolved(id: Long, resolved: Boolean) = change(id) { it.copy(resolved = resolved) }

    fun review(id: Long, remembered: Boolean) {
        val today = LocalDate.now().toEpochDay()
        change(id) {
            // Practising a pin before it is due does not push it further away.
            if (remembered && !Revision.isDue(it.dueDay, today)) it else {
                val (stage, due) = Revision.review(it.stage, remembered, today)
                it.copy(stage = stage, dueDay = due, misses = it.misses + if (remembered) 0 else 1)
            }
        }
    }

    private fun change(id: Long, edit: (Pin) -> Pin) {
        var changed = false
        allPins = allPins.map {
            if (it.id != id || it.deleted) it else {
                val next = edit(it)
                if (next == it) it else {
                    changed = true
                    next.copy(updatedAt = System.currentTimeMillis())
                }
            }
        }
        if (changed) store()
    }

    // ---- labels ---------------------------------------------------------------------------------

    fun addLabel(name: String, color: Long): PinLabel? {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return null
        labels.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it }
        val now = System.currentTimeMillis()
        val label = PinLabel("l$now", clean, color, now)
        allLabels = allLabels + label
        store()
        return label
    }

    fun removeLabel(id: String) {
        allLabels = allLabels.map {
            if (it.id == id) it.copy(deleted = true, updatedAt = System.currentTimeMillis()) else it
        }
        store()
    }

    // ---- syncing --------------------------------------------------------------------------------

    /** Everything that may travel to a paired device. [hidden] are local files marked private. */
    fun export(hidden: Set<Long>): JSONObject {
        fun secret(owner: String, mediaId: Long) = owner == myUid && mediaId in hidden
        return encode(
            allLectures.filter { !secret(it.owner, it.mediaId) },
            allPins.filter { !secret(it.owner, it.mediaId) },
            allLabels,
        )
    }

    /** Short fingerprint of [export]; equal fingerprints mean there is nothing to exchange. */
    fun digest(hidden: Set<Long>): String {
        fun secret(owner: String, mediaId: Long) = owner == myUid && mediaId in hidden
        val lines = ArrayList<String>()
        allLectures.filter { !secret(it.owner, it.mediaId) }.forEach { lines.add("L${it.key}@${it.updatedAt}") }
        allPins.filter { !secret(it.owner, it.mediaId) }.forEach { lines.add("P${it.id}@${it.updatedAt}") }
        allLabels.forEach { lines.add("T${it.id}@${it.updatedAt}") }
        lines.sort()
        return MessageDigest.getInstance("MD5").digest(lines.joinToString("\n").toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    /** Takes in what another device sent; the newer version of each record wins. */
    fun merge(data: JSONObject) {
        val lecturesIn = decodeLectures(data.optJSONArray("lectures"))
        val pinsIn = decodePins(data.optJSONArray("pins"))
        val labelsIn = decodeLabels(data.optJSONArray("labels"))
        val nextLectures = StudyLogic.merge(allLectures, lecturesIn, { it.key }, { it.updatedAt })
        val nextPins = StudyLogic.merge(allPins, pinsIn, { it.id }, { it.updatedAt })
        val nextLabels = StudyLogic.merge(allLabels, labelsIn, { it.id }, { it.updatedAt })
        if (nextLectures == allLectures && nextPins == allPins && nextLabels == allLabels) return
        nextPins.filter { it.deleted }.forEach { File(dir, imageName(it.id)).delete() }
        allLectures = nextLectures
        allPins = nextPins
        allLabels = nextLabels
        store()
    }

    /** Pins whose picture has not arrived here yet. */
    fun missingImages(): List<Long> =
        pins.filter { it.image.isNotEmpty() && !File(dir, it.image).exists() }.map { it.id }

    fun imageBytes(id: Long): ByteArray? = File(dir, imageName(id)).takeIf { it.isFile }?.readBytes()

    fun writeImage(id: Long, bytes: ByteArray) {
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "pin_$id.tmp")
            temp.writeBytes(bytes)
            temp.renameTo(File(dir, imageName(id)))
        }
    }

    /** Makes screens reload pictures that have just arrived. */
    var imagesArrived by mutableStateOf(0)
        private set

    fun noteImagesArrived() {
        imagesArrived++
    }

    // ---- the file -------------------------------------------------------------------------------

    /** The picture name comes from the id only, never from text another device sent. */
    private fun imageName(id: Long) = "pin_$id.jpg"

    private fun localId(owner: String, mediaId: Long): Long =
        if (owner == myUid) mediaId else StudyLogic.remoteId(owner, mediaId)

    private fun load() {
        if (!file.exists()) return
        try {
            val root = JSONObject(file.readText())
            allLectures = decodeLectures(root.optJSONArray("lectures"))
            allPins = decodePins(root.optJSONArray("pins"))
            val stored = decodeLabels(root.optJSONArray("labels"))
            allLabels = StudyLogic.merge(DefaultLabels, stored, { it.id }, { it.updatedAt })
        } catch (_: Exception) {
            // Keep the unreadable file aside instead of writing over it.
            runCatching { file.copyTo(File(dir, "study-unreadable.json"), overwrite = true) }
        }
    }

    private fun decodeLectures(array: JSONArray?): List<Lecture> = objects(array).map { o ->
        // Files written before 0.7 have no owner: those videos are this device's own.
        val owner = o.optString("w").ifEmpty { myUid }
        val mediaId = if (o.has("m")) o.getLong("m") else o.getLong("v")
        Lecture(
            localId(owner, mediaId), o.getString("t"), o.getString("s"), o.optLong("a"), owner, mediaId,
            o.optString("c"), o.optLong("d"), o.optLong("z"), o.optLong("u"), o.optBoolean("x"),
        )
    }

    private fun decodePins(array: JSONArray?): List<Pin> = objects(array).map { o ->
        val owner = o.optString("w").ifEmpty { myUid }
        val mediaId = if (o.has("mv")) o.getLong("mv") else o.getLong("v")
        val id = o.getLong("i")
        val d = o.optJSONArray("d")
        Pin(
            id = id,
            videoId = localId(owner, mediaId),
            videoTitle = o.optString("t"),
            positionMs = o.optLong("p"),
            name = o.optString("n"),
            note = o.optString("o"),
            image = if (o.optString("m").isEmpty()) "" else imageName(id),
            strokes = objects(d).map { s ->
                val xy = s.getJSONArray("p")
                DrawStroke(
                    s.getLong("c"), s.getDouble("w").toFloat(), s.getBoolean("h"),
                    (0 until xy.length()).map { k -> xy.getDouble(k).toFloat() },
                )
            },
            stage = o.optInt("g"),
            // 0.6 kept the due day under "u"; since 0.7 "u" is the time of the last change.
            dueDay = if (o.has("y")) o.getLong("y") else o.optLong("u"),
            label = o.optString("lb"),
            resolved = o.optBoolean("r"),
            misses = o.optInt("ms"),
            owner = owner,
            mediaId = mediaId,
            updatedAt = if (o.has("y")) o.optLong("u") else 0L,
            deleted = o.optBoolean("x"),
        )
    }

    private fun decodeLabels(array: JSONArray?): List<PinLabel> = objects(array).map { o ->
        PinLabel(o.getString("i"), o.getString("n"), o.getLong("c"), o.optLong("u"), o.optBoolean("x"))
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).map { array.getJSONObject(it) }

    private fun encode(lectures: List<Lecture>, pins: List<Pin>, labels: List<PinLabel>): JSONObject {
        val l = JSONArray()
        lectures.forEach {
            l.put(
                JSONObject().put("v", it.videoId).put("t", it.title).put("s", it.subject).put("a", it.addedAt)
                    .put("w", it.owner).put("m", it.mediaId).put("c", it.chapter).put("d", it.durationMs)
                    .put("z", it.sizeBytes).put("u", it.updatedAt).put("x", it.deleted),
            )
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
                    .put("d", d).put("g", pin.stage).put("y", pin.dueDay).put("lb", pin.label)
                    .put("r", pin.resolved).put("ms", pin.misses).put("w", pin.owner).put("mv", pin.mediaId)
                    .put("u", pin.updatedAt).put("x", pin.deleted),
            )
        }
        val t = JSONArray()
        labels.forEach {
            t.put(JSONObject().put("i", it.id).put("n", it.name).put("c", it.color).put("u", it.updatedAt).put("x", it.deleted))
        }
        return JSONObject().put("lectures", l).put("pins", p).put("labels", t)
    }

    private fun store() {
        val root = encode(allLectures, allPins, allLabels)
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "study.tmp")
            temp.writeText(root.toString())
            if (!temp.renameTo(file)) file.writeText(root.toString())
        }
    }
}
