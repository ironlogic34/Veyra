package com.ironlogic.veyra.util

/** Decides where a video should resume from. Pure logic, covered by unit tests. */
object ResumeLogic {
    /** Ignore positions in the first few seconds: starting over is more natural. */
    const val MIN_RESUME_MS = 5_000L

    /** Treat the last 5% (or last 5 seconds, whichever is larger) as "finished". */
    private fun nearEnd(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val tail = maxOf(5_000L, durationMs / 20)
        return positionMs >= durationMs - tail
    }

    fun isResumable(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= MIN_RESUME_MS && !nearEnd(positionMs, durationMs)

    /** Position to start playing from: the saved one, or 0 when not worth resuming. */
    fun resumePosition(savedMs: Long, durationMs: Long): Long =
        if (isResumable(savedMs, durationMs)) savedMs else 0L

    /** Watched fraction 0..1 for progress bars on cards. */
    fun fraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}
