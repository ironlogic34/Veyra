package com.ironlogic.veyra.util

import java.util.Locale

object Format {
    /** 65_000 -> "1:05", 3_725_000 -> "1:02:05". Negative values are treated as 0. */
    fun time(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    /** 1_572_864 -> "1.5 MB". */
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    /** 5_400_000 -> "1h 30m", 300_000 -> "5m", 0 -> "0m". */
    fun duration(ms: Long): String {
        val totalMin = ms.coerceAtLeast(0L) / 60_000
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
}
