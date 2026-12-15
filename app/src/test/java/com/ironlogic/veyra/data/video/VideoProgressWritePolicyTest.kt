package com.ironlogic.veyra.data.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoProgressWritePolicyTest {
    @Test
    fun `small forward movement does not trigger a write`() {
        assertFalse(VideoProgressWritePolicy.shouldPersist(4_999L, 0L))
    }

    @Test
    fun `threshold forward movement triggers a write`() {
        assertTrue(VideoProgressWritePolicy.shouldPersist(5_000L, 0L))
    }

    @Test
    fun `backward seek triggers a write`() {
        assertTrue(VideoProgressWritePolicy.shouldPersist(30_000L, 40_000L))
    }

    @Test
    fun `unchanged and invalid positions do not trigger a write`() {
        assertFalse(VideoProgressWritePolicy.shouldPersist(10_000L, 10_000L))
        assertFalse(VideoProgressWritePolicy.shouldPersist(-1L, 10_000L))
    }

    @Test
    fun `large valid positions do not overflow the movement calculation`() {
        assertTrue(VideoProgressWritePolicy.shouldPersist(Long.MAX_VALUE, 0L))
        assertTrue(VideoProgressWritePolicy.shouldPersist(0L, Long.MAX_VALUE))
        assertFalse(VideoProgressWritePolicy.shouldPersist(Long.MAX_VALUE, Long.MAX_VALUE - 4_999L))
        assertTrue(VideoProgressWritePolicy.shouldPersist(Long.MAX_VALUE, Long.MAX_VALUE - 5_000L))
    }

    @Test
    fun `keeps a known duration when it contains the current position`() {
        assertEquals(60_000L, VideoProgressWritePolicy.durationForPosition(45_000L, 60_000L))
    }

    @Test
    fun `treats unavailable or stale durations as unknown`() {
        assertEquals(0L, VideoProgressWritePolicy.durationForPosition(45_000L, 0L))
        assertEquals(0L, VideoProgressWritePolicy.durationForPosition(75_000L, 60_000L))
        assertEquals(0L, VideoProgressWritePolicy.durationForPosition(-1L, 60_000L))
    }

    @Test
    fun `resume position is preserved until meaningful playback progress exists`() {
        assertFalse(VideoProgressWritePolicy.shouldSaveResumePosition(-1L))
        assertFalse(VideoProgressWritePolicy.shouldSaveResumePosition(0L))
        assertFalse(VideoProgressWritePolicy.shouldSaveResumePosition(999L))
        assertTrue(VideoProgressWritePolicy.shouldSaveResumePosition(1_000L))
    }
}
