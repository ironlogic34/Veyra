package com.ironlogic.veyra.data.video

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Extracts thumbnails locally and avoids decoding the same video repeatedly. */
class VideoThumbnailRepository(
    private val contentResolver: ContentResolver,
    cacheDirectory: File,
) {
    private val diskCache = VideoThumbnailDiskCache(cacheDirectory)
    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    suspend fun load(video: VideoItem): Bitmap? {
        currentCoroutineContext().ensureActive()
        val cacheKey = VideoThumbnailCacheKey.forVideo(video)
        memoryCache.get(cacheKey)?.let { return it }

        val bitmap = withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val cachedBytes = diskCache.read(cacheKey)
            if (cachedBytes != null) {
                currentCoroutineContext().ensureActive()
                val cachedBitmap = VideoThumbnailLoadPolicy.runCatchingWithoutCancellation {
                    BitmapFactory.decodeByteArray(cachedBytes, 0, cachedBytes.size)
                }.getOrNull()
                val cachedThumbnail = cachedBitmap?.let(::normalizeBitmap)
                if (cachedThumbnail != null) return@withContext cachedThumbnail
                diskCache.remove(cacheKey)
            }

            currentCoroutineContext().ensureActive()
            val uri = Uri.parse(video.contentUri)
            val extracted = VideoThumbnailLoadPolicy.runCatchingWithoutCancellation {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentResolver.loadThumbnail(uri, Size(MAX_THUMBNAIL_WIDTH, MAX_THUMBNAIL_HEIGHT), null)
                } else {
                    extractWithRetriever(uri)
                }
            }.getOrNull() ?: return@withContext null

            currentCoroutineContext().ensureActive()
            val thumbnail = normalizeBitmap(extracted) ?: return@withContext null

            currentCoroutineContext().ensureActive()
            val encoded = VideoThumbnailLoadPolicy.runCatchingWithoutCancellation {
                ByteArrayOutputStream().use { output ->
                    if (thumbnail.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                        output.toByteArray()
                    } else {
                        null
                    }
                }
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (encoded != null) diskCache.write(cacheKey, encoded)
            thumbnail
        }

        currentCoroutineContext().ensureActive()
        if (bitmap != null) memoryCache.put(cacheKey, bitmap)
        return bitmap
    }

    fun clear() {
        memoryCache.evictAll()
        diskCache.clear()
    }

    private fun normalizeBitmap(source: Bitmap): Bitmap? =
        VideoThumbnailLoadPolicy.runCatchingWithoutCancellation {
            val target = VideoThumbnailSizingPolicy.fit(
                source.width,
                source.height,
                MAX_THUMBNAIL_WIDTH,
                MAX_THUMBNAIL_HEIGHT,
            )
            if (target.width == source.width && target.height == source.height) {
                source
            } else {
                Bitmap.createScaledBitmap(source, target.width, target.height, false)
                    .also { scaled -> if (scaled !== source) source.recycle() }
            }
        }.getOrNull()

    private fun extractWithRetriever(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                retriever.setDataSource(descriptor.fileDescriptor)
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val MAX_MEMORY_CACHE_BYTES = 16 * 1024 * 1024
        const val MAX_THUMBNAIL_WIDTH = 320
        const val MAX_THUMBNAIL_HEIGHT = 180
        const val JPEG_QUALITY = 86
    }
}


internal data class VideoThumbnailDimensions(val width: Int, val height: Int)

internal object VideoThumbnailSizingPolicy {
    fun fit(
        sourceWidth: Int,
        sourceHeight: Int,
        maxWidth: Int,
        maxHeight: Int,
    ): VideoThumbnailDimensions {
        require(sourceWidth > 0 && sourceHeight > 0) { "Source dimensions must be positive" }
        require(maxWidth > 0 && maxHeight > 0) { "Maximum dimensions must be positive" }

        val scale = minOf(
            1.0,
            maxWidth.toDouble() / sourceWidth,
            maxHeight.toDouble() / sourceHeight,
        )
        return VideoThumbnailDimensions(
            width = (sourceWidth * scale).toInt().coerceAtLeast(1),
            height = (sourceHeight * scale).toInt().coerceAtLeast(1),
        )
    }
}
