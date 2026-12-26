package com.ironlogic.veyra.util

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.format.TextStyle
import java.util.Locale

/** Section headings for the "By date" library view. Pure logic, unit-tested. */
object DateGroup {
    fun label(date: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(date, today)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            days < 7L -> "This week"
            date.year == today.year && date.month == today.month -> "This month"
            date.year == today.year -> date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else -> date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + date.year
        }
    }
}
