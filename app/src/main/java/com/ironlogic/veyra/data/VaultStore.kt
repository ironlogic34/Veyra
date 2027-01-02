package com.ironlogic.veyra.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.stream.Transfers
import com.ironlogic.veyra.util.FolderPath
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A video whose file Veyra keeps a private copy of. */
data class VaultEntry(
    val id: Long,
    val title: String,
    /** The file's real name, so it goes back the way it came. */
    val name: String,
    /** MediaStore's relative path, such as "Movies/Anime/". */
    val folder: String,
    val mime: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    /** File name inside the private vault folder. */
    val file: String,
    val original: String,
    /** True once Android has removed the original, so no other app can see the video. */
    val moved: Boolean = false,
)

/**
 * The private side of the vault. The files sit in the app's own storage, which the gallery, file
 * managers and cloud backups cannot reach. Nothing here ever removes an original: Android asks you
 * for that, and only after a complete copy exists.
 */
class VaultStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("veyra_vault", Context.MODE_PRIVATE)
    private val dir: File get() = File(context.noBackupFilesDir, "vault")

    var entries by mutableStateOf(load())
        private set

    fun entry(id: Long): VaultEntry? = entries.firstOrNull { it.id == id }

    fun fileOf(entry: VaultEntry): File = File(dir, entry.file)

    fun item(entry: VaultEntry) = VideoItem(
        id = entry.id,
        uri = Uri.fromFile(fileOf(entry)),
        title = entry.title,
        folder = FolderPath.normalize(entry.folder),
        durationMs = entry.durationMs,
        sizeBytes = entry.sizeBytes,
        dateAddedSec = entry.dateAddedSec,
        shareable = false,
    )

    fun put(entry: VaultEntry) = store(entries.filter { it.id != entry.id } + entry)

    /** Forgets the entry and deletes the private copy. Only call once the video exists elsewhere. */
    fun discard(entry: VaultEntry) {
        store(entries.filter { it.id != entry.id })
        fileOf(entry).delete()
    }

    /** Makes the private copy and checks that it is complete. */
    suspend fun copyIn(video: VideoItem, progress: (Int) -> Unit): VaultEntry {
        val resolver = context.contentResolver
        val columns = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val (name, folder, mime) = resolver.query(video.uri, columns, null, null, null)!!.use { c ->
            check(c.moveToFirst()) { "File not found" }
            Triple(c.getString(0) ?: "video.mp4", c.getString(1) ?: "Movies/", c.getString(2) ?: "video/mp4")
        }
        val size = sizeOf(video.uri)
        check(size > 0) { "Unknown size" }
        dir.mkdirs()
        check(dir.usableSpace > size + 50L * 1024 * 1024) { "Not enough space" }
        val extension = name.substringAfterLast('.', "mp4")
        val target = File(dir, "${video.id}_${System.currentTimeMillis()}.$extension")
        val partial = File(dir, "${target.name}.part")
        try {
            val copied = partial.outputStream().use { out ->
                val done = resolver.openInputStream(video.uri)!!.use { Transfers.pipe(it, out, size, progress) }
                out.flush()
                out.fd.sync()
                done
            }
            check(copied == size && partial.length() == size) { "The copy is not complete" }
            check(partial.renameTo(target)) { "Could not keep the copy" }
        } finally {
            partial.delete()
        }
        return VaultEntry(
            video.id, video.title, name, folder, mime, video.durationMs, size, video.dateAddedSec,
            target.name, video.uri.toString(),
        )
    }

    /** True when the original is still there and whole. */
    fun originalExists(entry: VaultEntry): Boolean =
        runCatching { sizeOf(Uri.parse(entry.original)) == entry.sizeBytes }.getOrDefault(false)

    /** True only when Android says there is no such file any more. */
    fun originalIsGone(entry: VaultEntry): Boolean = try {
        context.contentResolver.openFileDescriptor(Uri.parse(entry.original), "r")?.close()
        false
    } catch (_: java.io.FileNotFoundException) {
        true
    } catch (_: Exception) {
        false
    }

    /** Puts the file back among your videos and returns the id it has there. */
    suspend fun copyOut(entry: VaultEntry, progress: (Int) -> Unit): Long {
        val resolver = context.contentResolver
        val source = fileOf(entry)
        check(source.length() == entry.sizeBytes) { "The vault copy is damaged" }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        fun insert(folder: String): Uri? = runCatching {
            resolver.insert(
                collection,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, entry.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, entry.mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                },
            )
        }.getOrNull()

        // Some folders (Downloads, for one) only take files from other kinds of apps.
        val uri = checkNotNull(insert(entry.folder) ?: insert(Environment.DIRECTORY_MOVIES + "/Veyra"))
        var finished = false
        try {
            val copied = resolver.openOutputStream(uri)!!.use { out ->
                source.inputStream().use { Transfers.pipe(it, out, entry.sizeBytes, progress) }
            }
            check(copied == entry.sizeBytes) { "The copy is not complete" }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            finished = true
            return ContentUris.parseId(uri)
        } finally {
            if (!finished) resolver.delete(uri, null, null)
        }
    }

    private fun sizeOf(uri: Uri): Long =
        context.contentResolver.openFileDescriptor(uri, "r")!!.use { it.statSize }

    private fun load(): List<VaultEntry> = runCatching {
        val array = JSONArray(prefs.getString("entries", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            VaultEntry(
                o.getLong("id"), o.getString("title"), o.getString("name"), o.getString("folder"),
                o.getString("mime"), o.getLong("duration"), o.getLong("size"), o.getLong("date"),
                o.getString("file"), o.getString("original"), o.getBoolean("moved"),
            )
        }
    }.getOrDefault(emptyList())

    private fun store(next: List<VaultEntry>) {
        entries = next
        val array = JSONArray()
        next.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id).put("title", it.title).put("name", it.name).put("folder", it.folder)
                    .put("mime", it.mime).put("duration", it.durationMs).put("size", it.sizeBytes)
                    .put("date", it.dateAddedSec).put("file", it.file).put("original", it.original)
                    .put("moved", it.moved),
            )
        }
        // Written straight away: losing this list would orphan the files.
        prefs.edit().putString("entries", array.toString()).commit()
    }
}

/** Everything Veyra remembers about a video, carried over when it gets a new id. */
fun moveVideoData(context: Context, from: Long, to: Long) {
    val files = mapOf(
        "veyra_progress" to listOf("pos_", "dur_", "last_"),
        "veyra_details" to listOf("title_", "date_", "tags_", "private_"),
        "veyra_notes" to listOf("desc_", "comments_"),
        "veyra_subs" to listOf("uri_", "delay_"),
        "veyra_heat" to listOf("h_"),
    )
    files.forEach { (file, prefixes) ->
        val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        val all = prefs.all
        prefixes.forEach { prefix ->
            when (val value = all["$prefix$from"]) {
                is String -> edit.putString("$prefix$to", value)
                is Long -> edit.putLong("$prefix$to", value)
                is Boolean -> edit.putBoolean("$prefix$to", value)
                else -> Unit
            }
            edit.remove("$prefix$from")
        }
        edit.apply()
    }
}
