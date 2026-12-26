package com.ironlogic.veyra.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.ironlogic.veyra.util.FolderPath

/** Scans the device's videos with MediaStore (SAF folder access is a later step). */
object LibraryLoader {

    fun load(context: Context): List<VideoItem> {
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
