package com.ironlogic.veyra.data.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoDisplayFormattersTest {
    @Test
    fun `video durations show unknown metadata and switch to hours when needed`() {
        assertEquals("Unknown", VideoDisplayFormatters.duration(0L))
        assertEquals("Unknown", VideoDisplayFormatters.duration(-1L))
        assertEquals("1:05", VideoDisplayFormatters.duration(65_000L))
        assertEquals("1:02:03", VideoDisplayFormatters.duration(3_723_000L))
    }

    @Test
    fun `elapsed positions retain hours and clamp negative values`() {
        assertEquals("0:00", VideoDisplayFormatters.elapsedTime(-1L))
        assertEquals("1:23:45", VideoDisplayFormatters.elapsedTime(5_025_000L))
        assertEquals("2:23:45", VideoDisplayFormatters.elapsedTime(5_025_000L + 3_600_000L))
    }

    @Test
    fun `progress fractions clamp positions and omit unknown durations`() {
        assertEquals(0.5f, VideoDisplayFormatters.progressFraction(50L, 100L)!!, 0.0001f)
        assertEquals(0f, VideoDisplayFormatters.progressFraction(-10L, 100L)!!, 0.0001f)
        assertEquals(1f, VideoDisplayFormatters.progressFraction(150L, 100L)!!, 0.0001f)
        assertNull(VideoDisplayFormatters.progressFraction(50L, 0L))
        assertNull(VideoDisplayFormatters.progressFraction(50L, -1L))
    }

    @Test
    fun `progress percentages clamp and omit unknown durations`() {
        assertEquals(50, VideoDisplayFormatters.progressPercent(50L, 100L))
        assertEquals(0, VideoDisplayFormatters.progressPercent(-10L, 100L))
        assertEquals(100, VideoDisplayFormatters.progressPercent(150L, 100L))
        assertNull(VideoDisplayFormatters.progressPercent(50L, 0L))
    }

    @Test
    fun `watched labels include the percentage and omit unknown durations`() {
        assertEquals("50% watched", VideoDisplayFormatters.watchedLabel(50L, 100L))
        assertEquals("0% watched", VideoDisplayFormatters.watchedLabel(-10L, 100L))
        assertEquals("100% watched", VideoDisplayFormatters.watchedLabel(150L, 100L))
        assertNull(VideoDisplayFormatters.watchedLabel(50L, 0L))
    }

    @Test
    fun `file sizes use readable binary units`() {
        assertEquals("512 B", VideoDisplayFormatters.fileSize(512L))
        assertEquals("1.0 KB", VideoDisplayFormatters.fileSize(1_024L))
        assertEquals("1.5 KB", VideoDisplayFormatters.fileSize(1_536L))
        assertEquals("1.0 MB", VideoDisplayFormatters.fileSize(1_048_576L))
    }

    @Test
    fun `non positive file sizes are omitted`() {
        assertNull(VideoDisplayFormatters.fileSize(0L))
        assertNull(VideoDisplayFormatters.fileSize(-1L))
    }

    @Test
    fun `folder paths normalize separators and empty values`() {
        assertEquals("Movies/Action/Season 1", VideoDisplayFormatters.folderPath("Movies\\Action\\Season 1\\"))
        assertEquals("Movies/Action", VideoDisplayFormatters.folderPath("/Movies//Action/"))
        assertNull(VideoDisplayFormatters.folderPath(null))
        assertNull(VideoDisplayFormatters.folderPath(" / \\ "))
    }
}
