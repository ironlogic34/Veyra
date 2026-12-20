package com.ironlogic.veyra.data.video

import java.io.ByteArrayInputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoThumbnailDiskCacheTest {
    @Test
    fun `writes and reads thumbnail bytes by key`() = withCache { cache, _ ->
        val bytes = byteArrayOf(1, 2, 3, 4)

        cache.write("content://video/1", bytes)

        assertArrayEquals(bytes, cache.read("content://video/1"))
    }

    @Test
    fun `evicts least recently used files when the cache exceeds its limit`() = withCache(maxBytes = 6L) { cache, directory ->
        cache.write("older", byteArrayOf(1, 2, 3, 4))
        directory.listFiles()!!.single().setLastModified(1L)

        val newest = byteArrayOf(5, 6, 7, 8)
        cache.write("newer", newest)

        assertNull(cache.read("older"))
        assertArrayEquals(newest, cache.read("newer"))
        assertEquals(4L, directory.listFiles()!!.sumOf { it.length() })
    }

    @Test
    fun `ignores an entry larger than the configured cache limit`() = withCache(maxBytes = 4L) { cache, directory ->
        cache.write("too-large", byteArrayOf(1, 2, 3, 4, 5))

        assertNull(cache.read("too-large"))
        assertTrue(directory.listFiles().isNullOrEmpty())
    }

    @Test
    fun `clear removes cached thumbnails`() = withCache { cache, directory ->
        cache.write("content://video/1", byteArrayOf(1, 2, 3))

        cache.clear()

        assertNull(cache.read("content://video/1"))
        assertTrue(directory.listFiles().isNullOrEmpty())
    }

    @Test
    fun `read removes an empty cached entry`() = withCache { cache, directory ->
        cache.write("empty", byteArrayOf(1))
        val entry = directory.listFiles()!!.single()
        entry.writeBytes(byteArrayOf())

        assertNull(cache.read("empty"))
        assertTrue(!entry.exists())
    }

    @Test
    fun `read removes an entry larger than the configured cache limit`() = withCache(maxBytes = 4L) { cache, directory ->
        cache.write("bounded", byteArrayOf(1, 2, 3, 4))
        val entry = directory.listFiles()!!.single()
        entry.writeBytes(byteArrayOf(1, 2, 3, 4, 5))

        assertNull(cache.read("bounded"))
        assertTrue(!entry.exists())
    }

    @Test
    fun `bounded read accepts data exactly at the configured limit`() {
        val expected = byteArrayOf(1, 2, 3, 4)

        val actual = VideoThumbnailDiskCache.readBounded(
            ByteArrayInputStream(expected),
            maxBytes = expected.size.toLong(),
        )

        assertArrayEquals(expected, actual)
    }

    @Test
    fun `bounded read rejects a stream that grows beyond the configured limit`() {
        val actual = VideoThumbnailDiskCache.readBounded(
            ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5)),
            maxBytes = 4L,
        )

        assertNull(actual)
    }


    @Test
    fun `write is a no-op when the cache path is not a directory`() {
        val file = Files.createTempFile("veyra-cache-file", ".tmp").toFile()
        try {
            VideoThumbnailDiskCache(file).write("key", byteArrayOf(1, 2, 3))
            assertTrue(file.isFile)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `thumbnail sizing fits landscape frames without distortion`() {
        assertEquals(
            VideoThumbnailDimensions(320, 180),
            VideoThumbnailSizingPolicy.fit(1920, 1080, 320, 180),
        )
    }

    @Test
    fun `thumbnail sizing fits portrait frames inside the same bounds`() {
        assertEquals(
            VideoThumbnailDimensions(101, 180),
            VideoThumbnailSizingPolicy.fit(1080, 1920, 320, 180),
        )
    }

    @Test
    fun `thumbnail sizing does not upscale small frames`() {
        assertEquals(
            VideoThumbnailDimensions(160, 90),
            VideoThumbnailSizingPolicy.fit(160, 90, 320, 180),
        )
    }

    @Test
    fun `thumbnail sizing rejects invalid dimensions`() {
        assertThrows(IllegalArgumentException::class.java) {
            VideoThumbnailSizingPolicy.fit(0, 1080, 320, 180)
        }
    }

    private fun withCache(
        maxBytes: Long = VideoThumbnailDiskCache.DEFAULT_MAX_BYTES,
        block: (VideoThumbnailDiskCache, java.io.File) -> Unit,
    ) {
        val directory = Files.createTempDirectory("veyra-thumbnail-cache").toFile()
        try {
            block(VideoThumbnailDiskCache(directory, maxBytes), directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}
