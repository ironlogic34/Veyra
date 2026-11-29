package com.ironlogic.veyra.data.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoDisplayFormattersTest {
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
