package com.ironlogic.veyra.util

import com.ironlogic.veyra.data.DOUBT_LABEL
import com.ironlogic.veyra.data.Lecture
import com.ironlogic.veyra.data.Pin

/** How a chapter is doing: the more doubts, forgotten and overdue pins, the weaker. */
data class ChapterScore(
    val subject: String,
    val chapter: String,
    val openDoubts: Int,
    val misses: Int,
    val overdue: Int,
) {
    val score: Int get() = openDoubts * 2 + misses + overdue
}

/** Pure study rules (kept free of Android classes so they are unit-testable). */
object StudyLogic {
    const val NO_CHAPTER = "No chapter"
    const val NO_SUBJECT = "Other videos"

    /**
     * The id a file of another device has here. Always negative, so it never collides with the ids
     * Android gives local files.
     */
    fun remoteId(owner: String, mediaId: Long): Long {
        var hash = -3750763034362895579L // FNV-1a 64 bit
        for (ch in "$owner/$mediaId") {
            hash = hash xor ch.code.toLong()
            hash *= 1099511628211L
        }
        return hash or Long.MIN_VALUE
    }

    /** Both lists together; for the same key the newer record wins, and a tie keeps [local]. */
    fun <T> merge(local: List<T>, remote: List<T>, key: (T) -> Any, stamp: (T) -> Long): List<T> {
        val all = LinkedHashMap<Any, T>()
        local.forEach { all[key(it)] = it }
        remote.forEach {
            val mine = all[key(it)]
            if (mine == null || stamp(it) > stamp(mine)) all[key(it)] = it
        }
        return all.values.toList()
    }

    /** Days studied in a row, ending today. A day not studied *yet* does not break the run. */
    fun streak(days: Set<Long>, today: Long): Int {
        var day = if (today in days) today else today - 1
        var count = 0
        while (day in days) {
            count++
            day--
        }
        return count
    }

    /** Pins under their lecture's subject and chapter, in reading order. */
    fun organise(pins: List<Pin>, lectures: List<Lecture>): List<Pair<Pair<String, String>, List<Pin>>> {
        val byVideo = lectures.associateBy { it.videoId }
        return pins
            .groupBy { pin ->
                val lecture = byVideo[pin.videoId]
                (lecture?.subject ?: NO_SUBJECT) to (lecture?.chapter?.ifEmpty { NO_CHAPTER } ?: NO_CHAPTER)
            }
            .toList()
            .sortedWith(
                compareBy<Pair<Pair<String, String>, List<Pin>>> { it.first.first == NO_SUBJECT }
                    .thenBy { it.first.first.lowercase() }
                    .thenBy { it.first.second == NO_CHAPTER }
                    .thenComparator { a, b -> natural(a.first.second, b.first.second) },
            )
            .map { (place, list) ->
                place to list.sortedWith(compareBy<Pin> { it.videoTitle.lowercase() }.thenBy { it.positionMs })
            }
    }

    /** "Chapter 2" before "Chapter 10". */
    fun natural(a: String, b: String): Int {
        val digits = Regex("\\d+|\\D+")
        val left = digits.findAll(a.lowercase()).map { it.value }.toList()
        val right = digits.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            val result = if (x[0].isDigit() && y[0].isDigit()) {
                compareValues(x.toBigInteger(), y.toBigInteger())
            } else {
                x.compareTo(y)
            }
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }

    /** Chapters that need work, weakest first. */
    fun weakChapters(lectures: List<Lecture>, pins: List<Pin>, today: Long): List<ChapterScore> =
        organise(pins, lectures)
            .filter { it.first.first != NO_SUBJECT }
            .map { (place, list) ->
                ChapterScore(
                    place.first,
                    place.second,
                    openDoubts = list.count { it.label == DOUBT_LABEL && !it.resolved },
                    misses = list.sumOf { it.misses },
                    overdue = list.count { it.dueDay < today },
                )
            }
            .filter { it.score > 0 }
            .sortedByDescending { it.score }
}
