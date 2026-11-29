package com.ironlogic.veyra.data.video

import java.util.Locale

/** Human-readable labels for metadata already available in the local video index. */
object VideoDisplayFormatters {
    private val SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB", "PB")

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
