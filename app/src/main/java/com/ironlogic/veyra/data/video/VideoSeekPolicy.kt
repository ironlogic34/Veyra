package com.ironlogic.veyra.data.video

/** Shared seek availability and boundary rules for the phone and tablet player controls. */
object VideoSeekPolicy {
    fun canSeek(durationMs: Long): Boolean = durationMs > 0L

    /** Returns a bounded absolute position, or null when the media duration is unknown. */
    fun boundedPosition(positionMs: Long, durationMs: Long): Long? {
        if (!canSeek(durationMs)) return null
        return positionMs.coerceIn(0L, durationMs)
    }

    /** Returns a bounded target position, or null when the media duration is unknown. */
    fun targetPosition(currentPositionMs: Long, durationMs: Long, offsetMs: Long): Long? {
        val current = boundedPosition(currentPositionMs, durationMs) ?: return null
        return when {
            offsetMs >= 0L && offsetMs >= durationMs - current -> durationMs
            offsetMs == Long.MIN_VALUE -> 0L
            offsetMs < 0L && -offsetMs >= current -> 0L
            else -> current + offsetMs
        }
    }
}
