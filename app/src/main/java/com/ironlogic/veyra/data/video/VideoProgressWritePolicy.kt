package com.ironlogic.veyra.data.video

object VideoProgressWritePolicy {
    const val MINIMUM_POSITION_DELTA_MS = 5_000L

    fun shouldPersist(currentPositionMs: Long, lastSavedPositionMs: Long): Boolean {
        if (currentPositionMs < 0L || lastSavedPositionMs < 0L) return false
        val positionDelta = if (currentPositionMs >= lastSavedPositionMs) {
            currentPositionMs - lastSavedPositionMs
        } else {
            lastSavedPositionMs - currentPositionMs
        }
        return positionDelta >= MINIMUM_POSITION_DELTA_MS
    }

    /** Keeps an existing resume point until playback has moved beyond the start threshold. */
    fun shouldSaveResumePosition(positionMs: Long): Boolean =
        positionMs >= VideoResumePolicy.MINIMUM_RESUME_POSITION_MS
}
