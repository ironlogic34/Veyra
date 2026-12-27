package com.ironlogic.veyra.util

/** The "Range: bytes=..." header used when a player seeks inside a streamed file. */
object HttpRange {
    /**
     * The bytes to send for [header] on a file of [size] bytes: the whole file when there is no
     * usable header, or null when the request starts past the end.
     */
    fun resolve(header: String?, size: Long): LongRange? {
        val whole = 0L..(size - 1)
        val spec = header?.trim()?.removePrefix("bytes=")?.substringBefore(',') ?: return whole
        if ('-' !in spec) return whole
        val from = spec.substringBefore('-').trim()
        val to = spec.substringAfter('-').trim()
        if (from.isEmpty()) {
            val last = to.toLongOrNull() ?: return whole // "-500" means the last 500 bytes
            return if (last <= 0L) null else (size - last).coerceAtLeast(0L)..(size - 1)
        }
        val start = from.toLongOrNull() ?: return whole
        if (start >= size) return null
        val end = (to.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
        return if (end < start) whole else start..end
    }
}
