package com.ironlogic.veyra.data.video

/** Shared seek availability and boundary rules for the phone and tablet player controls. */
object VideoSeekPolicy {
    fun canSeek(durationMs: Long): Boolean = durationMs > 0L

    /** Returns a bounded target position, or null when the media duration is unknown. */
    fun targetPosition(currentPositionMs: Long, durationMs: Long, offsetMs: Long): Long? {
        if (!canSeek(durationMs)) return null

        val current = currentPositionMs.coerceIn(0L, durationMs)
        if (offsetMs > 0L && current > durationMs - offsetMs.coerceAtMost(durationMs)) {
            return durationMs
        }
        if (offsetMs < 0L && (offsetMs == Long.MIN_VALUE || current < -offsetMs)) {
            return 0L
        }
        return (current + offsetMs).coerceIn(0L, durationMs)
    }
}
