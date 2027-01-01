package com.ironlogic.veyra.util

/** How often each hundredth of a video has been played. */
object Heat {
    const val BUCKETS = 100

    fun bucket(positionMs: Long, durationMs: Long): Int =
        if (durationMs <= 0L) -1 else (positionMs * BUCKETS / durationMs).toInt().coerceIn(0, BUCKETS - 1)

    fun encode(counts: IntArray): String = counts.joinToString(",")

    fun decode(text: String?): IntArray {
        val out = IntArray(BUCKETS)
        text?.split(',')?.forEachIndexed { i, v -> if (i < BUCKETS) out[i] = v.toIntOrNull() ?: 0 }
        return out
    }

    /**
     * 0 for parts played once or never, up to 1 for the most replayed part. Playing something
     * once is just watching it, so only repeats glow.
     */
    fun strengths(counts: IntArray): FloatArray {
        val top = counts.maxOrNull() ?: 0
        return FloatArray(counts.size) { i ->
            if (top < 2 || counts[i] < 2) 0f else (counts[i] - 1f) / (top - 1f)
        }
    }
}
