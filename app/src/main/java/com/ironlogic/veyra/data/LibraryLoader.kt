package com.ironlogic.veyra.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.ironlogic.veyra.util.FolderPath

/** One file found inside a folder the user added with the system picker. */
data class TreeFile(
    val uri: Uri,
    val name: String,
    val mime: String,
    val folder: String,
    val sizeBytes: Long,
    val modifiedSec: Long,
    /** A .srt/.vtt/.lrc file with the same name, if there is one. */
    val sidecar: Uri?,
)

/** Scans the device's videos with MediaStore, plus any folders the user added. */
object LibraryLoader {

    fun load(context: Context, extraFolders: Set<String> = emptySet()): List<VideoItem> {
        val media = loadMediaStore(context)
        if (extraFolders.isEmpty()) return media
        val known = media.mapTo(HashSet()) { it.title to it.sizeBytes }
        val extra = extraFolders.flatMap { walkTree(context, Uri.parse(it)) }
            .filter { it.mime.startsWith("video/") }
            .map {
                VideoItem(
                    id = it.uri.toString().hashCode().toLong(),
                    uri = it.uri,
                    title = it.name.substringBeforeLast('.'),
                    folder = it.folder,
                    durationMs = 0L,
                    sizeBytes = it.sizeBytes,
                    dateAddedSec = it.modifiedSec,
                    subtitleUri = it.sidecar,
                )
            }
        // A file that MediaStore already lists is not shown twice, but keeps its subtitle file.
        val subtitles = extra.filter { it.subtitleUri != null }
            .associate { (it.title to it.sizeBytes) to it.subtitleUri }
        return media.map { v -> subtitles[v.title to v.sizeBytes]?.let { v.copy(subtitleUri = it) } ?: v } +
            extra.filter { (it.title to it.sizeBytes) !in known }.distinctBy { it.id }
    }

    /** Lists the files under a folder picked with the system folder picker. */
    fun walkTree(context: Context, tree: Uri): List<TreeFile> {
        val out = ArrayList<TreeFile>()
        try {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootName = rootId.substringAfterLast(':').trim('/').ifBlank { "Added folder" }
            walk(context, tree, rootId, FolderPath.normalize(rootName), 0, out)
        } catch (_: Exception) {
            // Access was removed or the storage is gone.
        }
        return out
    }

    private fun walk(
        context: Context,
        tree: Uri,
        documentId: String,
        folder: String,
        depth: Int,
        out: MutableList<TreeFile>,
    ) {
        if (depth > 6 || out.size > 5_000) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val files = ArrayList<TreeFile>()
        val sidecars = HashMap<String, Uri>()
        val folders = ArrayList<Pair<String, String>>()
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    folders.add(id to name)
                    continue
                }
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension == "srt" || extension == "vtt" || extension == "lrc") {
                    sidecars[name.substringBeforeLast('.').lowercase() + "." + extension] = uri
                } else {
                    files.add(TreeFile(uri, name, mime, folder, c.getLong(3), c.getLong(4) / 1000, null))
                }
            }
        }
        files.forEach { f ->
            val base = f.name.substringBeforeLast('.').lowercase()
            val wanted = if (f.mime.startsWith("audio/")) listOf("lrc") else listOf("srt", "vtt")
            out.add(f.copy(sidecar = wanted.firstNotNullOfOrNull { sidecars["$base.$it"] }))
        }
        folders.forEach { (id, name) ->
            val path = if (folder == "Root") name else "$folder/$name"
            walk(context, tree, id, path, depth + 1, out)
        }
    }

    private fun loadMediaStore(context: Context): List<VideoItem> {
        val collection: Uri = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val pathColumn = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Video.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Video.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            pathColumn,
        )

        val result = ArrayList<VideoItem>()
        try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val pathCol = c.getColumnIndexOrThrow(pathColumn)

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val rawPath = c.getString(pathCol)
                    val folder = if (Build.VERSION.SDK_INT >= 29) {
                        FolderPath.normalize(rawPath)
                    } else {
                        FolderPath.fromAbsoluteFilePath(rawPath)
                    }
                    result += VideoItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        title = (c.getString(nameCol) ?: "Video $id").substringBeforeLast('.'),
                        folder = folder,
                        durationMs = c.getLong(durCol),
                        sizeBytes = c.getLong(sizeCol),
                        dateAddedSec = c.getLong(dateCol),
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission missing or revoked: return what we have (nothing).
        }
        return result
    }

    /** Builds a VideoItem for a file chosen with the picker or opened from another app. */
    fun fromUri(context: Context, uri: Uri): VideoItem {
        var name = uri.lastPathSegment ?: "Video"
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) c.getString(n)?.let { name = it }
                    if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                }
            }
        } catch (_: Exception) {
            // Keep the fallbacks above.
        }
        return VideoItem(
            id = uri.toString().hashCode().toLong(),
            uri = uri,
            title = name.substringBeforeLast('.'),
            folder = "Opened files",
            durationMs = 0L,
            sizeBytes = size,
            dateAddedSec = System.currentTimeMillis() / 1000,
        )
    }
}
