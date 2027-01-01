package com.ironlogic.veyra.util

/** The secret knock for the vault: two quick taps, a pause, then two quick taps. */
object Rhythm {
    private const val QUICK = 400L
    private val PAUSE = 600L..1800L

    /** [taps] are the times of the latest taps in milliseconds, oldest first. */
    fun matches(taps: List<Long>): Boolean {
        // Four taps form two quick pairs separated by a deliberate pause.
        if (taps.size < 4) return false
        val (a, b, c, d) = taps.takeLast(4)
        return b - a in 1..QUICK && c - b in PAUSE && d - c in 1..QUICK
    }
}
