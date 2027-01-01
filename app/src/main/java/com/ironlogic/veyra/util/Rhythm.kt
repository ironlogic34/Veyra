package com.ironlogic.veyra.util

/** The secret knock for the vault: tap tap, pause, tap tap. */
object Rhythm {
    private const val QUICK = 400L
    private val PAUSE = 600L..1800L

    /** [taps] are the times of the latest taps in milliseconds, oldest first. */
    fun matches(taps: List<Long>): Boolean {
        // The documented knock is five taps: quick, quick, pause, quick, quick.
        if (taps.size < 5) return false
        val (a, b, c, d, e) = taps.takeLast(5)
        return b - a in 1..QUICK &&
            c - b in 1..QUICK &&
            d - c in PAUSE &&
            e - d in 1..QUICK
    }
}
