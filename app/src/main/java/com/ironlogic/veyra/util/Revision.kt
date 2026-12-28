package com.ironlogic.veyra.util

/**
 * When a pin comes back for revision: the next day, then after 3, 7, 14 and 30 days as long as it
 * is remembered. Forgetting it starts over. Days are epoch days; kept pure so it can be tested.
 */
object Revision {
    val gaps = listOf(1, 3, 7, 14, 30)

    fun firstDue(today: Long): Long = today + gaps.first()

    fun isDue(dueDay: Long, today: Long): Boolean = dueDay <= today

    /** The new stage and due day after looking at a pin. */
    fun review(stage: Int, remembered: Boolean, today: Long): Pair<Int, Long> {
        val next = if (remembered) (stage + 1).coerceIn(0, gaps.lastIndex) else 0
        return next to today + gaps[next]
    }
}
