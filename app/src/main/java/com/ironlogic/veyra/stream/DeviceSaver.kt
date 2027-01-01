package com.ironlogic.veyra.stream

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.data.Trace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Copies a file from a paired device into this one. One at a time, while the app stays alive. */
object DeviceSaver {
    /** The key of the item being copied, and how far it is. */
    var saving by mutableStateOf<String?>(null)
        private set
    var percent by mutableStateOf(0)
        private set
    private val scope = MainScope()
    private var job: Job? = null

    fun save(context: Context, peer: Peer, item: RemoteItem, notify: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return notify("Saving needs Android 10 or newer")
        if (saving != null) return notify("One file is already being saved")
        val app = context.applicationContext
        saving = item.key
        percent = 0
        notify("Saving ${item.title}")
        job = scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { copy(app, peer, item) { percent = it } }
            }
            saving = null
            val text = result.fold(
                { "Saved to $it" },
                { "Could not save ${item.title}" },
            )
            Trace.add(text + (result.exceptionOrNull()?.let { " (${it.message})" } ?: ""))
            notify(text)
        }
    }

    fun cancel() {
        job?.cancel()
        saving = null
    }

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
                    var done = 0L
                    resolver.openOutputStream(uri)!!.use { out ->
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(128 * 1024)
                            var shown = -1
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                done += n
                                val now = if (size > 0) (done * 100 / size).toInt() else 0
                                if (now != shown) {
                                    shown = now
                                    progress(now)
                                }
                            }
                        }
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
