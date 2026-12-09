package com.ironlogic.veyra.data.video

import java.util.Locale

/** Human-readable labels for metadata already available in the local video index. */
object VideoDisplayFormatters {
    private val SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB", "PB")

    /** Shows a clock-style duration, using an explicit unknown label when metadata is absent. */
    fun duration(durationMs: Long): String =
        if (durationMs <= 0L) "Unknown" else elapsedTime(durationMs)

    /** Formats a non-negative playback position, including an hours field for long videos. */
    fun elapsedTime(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3_600L

        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, seconds)
        }
    }

    /** Returns saved playback progress as a clamped fraction, or null when duration is unknown. */
    fun progressFraction(positionMs: Long, durationMs: Long): Float? {
        if (durationMs <= 0L) return null
        return (positionMs.toDouble() / durationMs.toDouble())
            .coerceIn(0.0, 1.0)
            .toFloat()
    }

    /** Returns a whole-number watched percentage, or null when duration is unknown. */
    fun progressPercent(positionMs: Long, durationMs: Long): Int? =
        progressFraction(positionMs, durationMs)?.let { (it * 100f).toInt() }

    /** Returns a ready-to-display watched label, or null when duration is unknown. */
    fun watchedLabel(positionMs: Long, durationMs: Long): String? =
        progressPercent(positionMs, durationMs)?.let { "$it% watched" }

    fun fileSize(bytes: Long): String? {
        if (bytes <= 0L) return null

        var size = bytes.toDouble()
        var unitIndex = 0
        while (size >= 1_024.0 && unitIndex < SIZE_UNITS.lastIndex) {
            size /= 1_024.0
            unitIndex += 1
        }

        return if (unitIndex == 0) {
            "$bytes B"
        } else {
            String.format(Locale.ROOT, "%.1f %s", size, SIZE_UNITS[unitIndex])
        }
    }

    fun folderPath(relativePath: String?): String? {
        val normalized = relativePath
            ?.replace('\\', '/')
            ?.split('/')
            ?.filter(String::isNotBlank)
            ?.joinToString("/")
        return normalized?.takeIf(String::isNotBlank)
    }
}
