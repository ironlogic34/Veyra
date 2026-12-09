package com.ironlogic.veyra.data.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSeekPolicyTest {
    @Test
    fun `seeking requires a known positive duration`() {
        assertTrue(VideoSeekPolicy.canSeek(1L))
        assertFalse(VideoSeekPolicy.canSeek(0L))
        assertFalse(VideoSeekPolicy.canSeek(-1L))
        assertNull(VideoSeekPolicy.boundedPosition(5L, 0L))
    }

    @Test
    fun `absolute positions are clamped to media boundaries`() {
        assertEquals(0L, VideoSeekPolicy.boundedPosition(-5L, 100L))
        assertEquals(45L, VideoSeekPolicy.boundedPosition(45L, 100L))
        assertEquals(100L, VideoSeekPolicy.boundedPosition(150L, 100L))
    }

    @Test
    fun `positive and negative offsets remain within duration`() {
        assertEquals(80L, VideoSeekPolicy.targetPosition(70L, 100L, 10L))
        assertEquals(60L, VideoSeekPolicy.targetPosition(70L, 100L, -10L))
        assertEquals(100L, VideoSeekPolicy.targetPosition(95L, 100L, 10L))
        assertEquals(0L, VideoSeekPolicy.targetPosition(5L, 100L, -10L))
    }

    @Test
    fun `extreme offsets do not overflow`() {
        assertEquals(100L, VideoSeekPolicy.targetPosition(50L, 100L, Long.MAX_VALUE))
        assertEquals(0L, VideoSeekPolicy.targetPosition(50L, 100L, Long.MIN_VALUE))
    }

    @Test
    fun `offset seeking is unavailable without duration`() {
        assertNull(VideoSeekPolicy.targetPosition(50L, -1L, 10L))
    }
}
