package com.ironlogic.veyra.util

/** One subtitle or lyric line shown from [startMs] to [endMs]. */
data class TimedLine(val startMs: Long, val endMs: Long, val text: String)

/** Readers for .srt / .vtt subtitles and .lrc lyrics. Pure Kotlin so they can be unit tested. */
object TimedText {

    private val cueTime = Regex(
        """(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""",
    )
    private val tags = Regex("""<[^>]*>|\{\\[^}]*\}""")
    private val lrcStamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val lrcOffset = Regex("""\[offset:\s*([+-]?\d+)\]""", RegexOption.IGNORE_CASE)

    /** Decodes as UTF-8, or as Latin-1 when the file clearly is not UTF-8. */
    fun decode(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        val broken = utf8.count { it == '\uFFFD' }
        val text = if (broken > 2) String(bytes, Charsets.ISO_8859_1) else utf8
        return text.removePrefix("\uFEFF")
    }

    /** SRT and WebVTT share the "start --> end" line followed by text until a blank line. */
    fun parseSubtitles(content: String): List<TimedLine> {
        val lines = content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val result = ArrayList<TimedLine>()
        var i = 0
        while (i < lines.size) {
            val match = cueTime.find(lines[i])
            i++
            if (match == null) continue
            val g = match.groupValues
            val start = millis(g[1], g[2], g[3], g[4])
            val end = millis(g[5], g[6], g[7], g[8])
            val text = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (text.isNotEmpty()) text.append('\n')
                text.append(lines[i].replace(tags, "").trim())
                i++
            }
            if (end > start && text.isNotBlank()) result.add(TimedLine(start, end, text.toString()))
        }
        return result.sortedBy { it.startMs }
    }

    /** Synced lyrics. Returns an empty list when the file has no time stamps. */
    fun parseLrc(content: String): List<TimedLine> {
        // In LRC a positive offset makes the lyrics appear sooner.
        val offset = lrcOffset.find(content)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val stamped = ArrayList<Pair<Long, String>>()
        content.split('\n').forEach { raw ->
            val stamps = lrcStamp.findAll(raw).toList()
            if (stamps.isEmpty()) return@forEach
            val text = raw.substring(stamps.last().range.last + 1).trim()
            stamps.forEach { m ->
                val (min, sec, frac) = m.destructured
                val ms = min.toLong() * 60_000 + sec.toLong() * 1000 + fraction(frac)
                stamped.add((ms - offset).coerceAtLeast(0L) to text)
            }
        }
        stamped.sortBy { it.first }
        return stamped.mapIndexed { i, (start, text) ->
            TimedLine(start, stamped.getOrNull(i + 1)?.first ?: Long.MAX_VALUE, text)
        }
    }

    /** Index of the line showing at [timeMs], or -1. Later lines win when two overlap. */
    fun indexAt(lines: List<TimedLine>, timeMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (lines[mid].startMs <= timeMs) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (found >= 0 && timeMs < lines[found].endMs) found else -1
    }

    private fun millis(h: String, m: String, s: String, f: String): Long =
        (h.toLongOrNull() ?: 0L) * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1000 + fraction(f)

    /** "5" = 500 ms, "05" = 50 ms, "005" = 5 ms. */
    private fun fraction(f: String): Long = if (f.isEmpty()) 0L else f.padEnd(3, '0').take(3).toLong()
}
