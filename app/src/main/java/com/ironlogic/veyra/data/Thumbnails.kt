package com.ironlogic.veyra.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Video frames and song covers, cached in memory and on disk. The cache key includes the file
 * size and date, so a replaced file gets a new picture.
 */
object Thumbnails {
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 10).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val failed = HashSet<String>()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decoder = Dispatchers.IO.limitedParallelism(3)

    fun cached(key: String): Bitmap? = memory.get(key)

    suspend fun load(context: Context, uri: Uri, key: String, video: Boolean, edge: Int = 320): Bitmap? {
        memory.get(key)?.let { return it }
        return withContext(decoder) {
            if (synchronized(failed) { key in failed }) return@withContext null
            val file = File(File(context.cacheDir, "thumbs"), "$key.jpg")
            val bitmap = readDisk(file) ?: extract(context, uri, video, edge)?.also { writeDisk(file, it) }
            if (bitmap != null) memory.put(key, bitmap) else synchronized(failed) { failed.add(key) }
            bitmap
        }
    }

    private fun readDisk(file: File): Bitmap? =
        if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    private fun writeDisk(file: File, bitmap: Bitmap) {
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        }
    }

    private fun extract(context: Context, uri: Uri, video: Boolean, edge: Int): Bitmap? {
        if (uri.scheme == "http") return null
        if (Build.VERSION.SDK_INT >= 29 && uri.scheme == "content") {
            try {
                return context.contentResolver.loadThumbnail(uri, Size(edge, edge), null)
            } catch (_: Exception) {
                // Fall through to reading the file ourselves.
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val raw = if (video) {
                retriever.getFrameAtTime(3_000_000L) ?: retriever.frameAtTime
            } else {
                retriever.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            raw?.let { shrink(it, edge) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun shrink(source: Bitmap, edge: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= edge) return source
        val scale = edge.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}

/** The picture for a file, or null while loading / when it has none. */
@Composable
fun rememberThumbnail(uri: Uri, key: String, video: Boolean, edge: Int = 320): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val image by produceState<ImageBitmap?>(Thumbnails.cached(key)?.asImageBitmap(), key) {
        value = Thumbnails.load(context, uri, key, video, edge)?.asImageBitmap()
    }
    return image
}

fun VideoItem.thumbKey(): String = "v_${id}_${sizeBytes}_$dateAddedSec"
