package com.ironlogic.veyra.stream

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Copies a file from a paired device into this one, also while you use other apps. */
object DeviceSaver {
    private fun key(item: RemoteItem) = "save:${item.key}"

    /** How far this item is: null = not being saved, -1 = waiting its turn. */
    fun stateOf(item: RemoteItem): Int? = when {
        !Transfers.has(key(item)) -> null
        Transfers.current == key(item) -> Transfers.percent
        else -> -1
    }

    fun save(context: Context, peer: Peer, item: RemoteItem, notify: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return notify("Saving needs Android 10 or newer")
        val app = context.applicationContext
        val started = Transfers.start(app, key(item), item.title, { progress -> copy(app, peer, item, progress) }) {
            result ->
            notify(result.fold({ "Saved to $it" }, { "Could not save ${item.title}" }))
        }
        if (started) notify("Saving ${item.title}. You can leave the app")
    }

    fun cancel(item: RemoteItem) = Transfers.cancel(key(item))

    private suspend fun copy(context: Context, peer: Peer, item: RemoteItem, progress: (Int) -> Unit): String =
        withContext(Dispatchers.IO) {
            val connection = URL("http://${peer.address}/media/${item.key}?t=${peer.token}")
                .openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5_000
                connection.readTimeout = 20_000
                check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
                val size = connection.contentLengthLong
                val kind = if (item.isAudio) "audio" else "video"
                val mime = connection.contentType?.takeIf { it.startsWith("$kind/") }
                    ?: if (item.isAudio) "audio/mpeg" else "video/mp4"
                val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?: if (item.isAudio) "mp3" else "mp4"
                val clean = item.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(120).ifEmpty { "Veyra file" }
                val name = if (clean.endsWith(".$extension", true)) clean else "$clean.$extension"
                val folder = (if (item.isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/Veyra"
                val collection = if (item.isAudio) {
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(collection, values))
                var finished = false
                try {
                    val done = resolver.openOutputStream(uri)!!.use { out ->
                        connection.inputStream.use { input -> Transfers.pipe(input, out, size, progress) }
                    }
                    check(size <= 0 || done == size) { "Connection dropped" }
                    resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                    finished = true
                    folder
                } finally {
                    if (!finished) resolver.delete(uri, null, null)
                }
            } finally {
                connection.disconnect()
            }
        }
}
