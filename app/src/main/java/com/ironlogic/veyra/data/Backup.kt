package com.ironlogic.veyra.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One zip file with your settings, progress, tags, comments, pins, drawings and playlists.
 * The media files are not in it, and neither are the pairing passes of other devices.
 */
object Backup {
    private val PREFS = listOf(
        "veyra_prefs", "veyra_progress", "veyra_details", "veyra_subs", "veyra_stats", "veyra_notes",
        "veyra_music", "veyra_heat",
    )
    private val STUDY_FILE = Regex("study\\.json|pin_\\d+\\.jpg")
    private const val MARKER = "veyra-backup.txt"
    private const val MAX_BYTES = 200L * 1024 * 1024

    fun write(context: Context, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put(MARKER, "1".toByteArray())
            PREFS.forEach { name ->
                val root = JSONObject()
                context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                    val (type, stored) = when (value) {
                        is Boolean -> "b" to value
                        is Int -> "i" to value
                        is Long -> "l" to value
                        is Float -> "f" to value.toDouble()
                        is String -> "s" to value
                        is Set<*> -> "t" to JSONArray(value.toList())
                        else -> return@forEach
                    }
                    root.put(key, JSONArray().put(type).put(stored))
                }
                put("prefs/$name.json", root.toString().toByteArray())
            }
            File(context.filesDir, "study").listFiles()
                ?.filter { STUDY_FILE.matches(it.name) }
                ?.forEach { put("study/${it.name}", it.readBytes()) }
            File(context.filesDir, "profile.jpg").takeIf { it.isFile }?.let { put("profile.jpg", it.readBytes()) }
        }
    }

    /** Replaces what is here. Everything is read and checked before anything is changed. */
    fun restore(context: Context, input: InputStream) {
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(input).use { zip ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                val bytes = ByteArrayOutputStream()
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= MAX_BYTES) { "Backup is too large" }
                    bytes.write(buffer, 0, n)
                }
                entries[entry.name] = bytes.toByteArray()
            }
        }
        require(MARKER in entries) { "Not a Veyra backup" }
        val prefs = PREFS.mapNotNull { name ->
            entries["prefs/$name.json"]?.let { name to JSONObject(String(it)) }
        }
        prefs.forEach { (name, root) ->
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            root.keys().forEach { key ->
                val pair = root.getJSONArray(key)
                when (pair.getString(0)) {
                    "b" -> edit.putBoolean(key, pair.getBoolean(1))
                    "i" -> edit.putInt(key, pair.getInt(1))
                    "l" -> edit.putLong(key, pair.getLong(1))
                    "f" -> edit.putFloat(key, pair.getDouble(1).toFloat())
                    "s" -> edit.putString(key, pair.getString(1))
                    "t" -> {
                        val array = pair.getJSONArray(1)
                        edit.putStringSet(key, (0 until array.length()).mapTo(HashSet()) { array.getString(it) })
                    }
                }
            }
            edit.commit()
        }
        val study = File(context.filesDir, "study").apply { mkdirs() }
        entries.forEach { (name, bytes) ->
            val file = name.removePrefix("study/")
            // Only known names, so a crafted zip cannot write anywhere else.
            if (name.startsWith("study/") && STUDY_FILE.matches(file)) File(study, file).writeBytes(bytes)
        }
        entries["profile.jpg"]?.let { File(context.filesDir, "profile.jpg").writeBytes(it) }
    }
}
