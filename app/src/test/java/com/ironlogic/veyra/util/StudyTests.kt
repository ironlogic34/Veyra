package com.ironlogic.veyra.util

import com.ironlogic.veyra.data.Lecture
import com.ironlogic.veyra.data.Pin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTests {
    private fun pin(id: Long, video: Long, label: String = "", resolved: Boolean = false, due: Long = 100L, misses: Int = 0) =
        Pin(id, video, "Video $video", id * 1000, "p$id", label = label, resolved = resolved, dueDay = due, misses = misses)

    private fun lecture(video: Long, subject: String, chapter: String) =
        Lecture(video, "Video $video", subject, 0L, chapter = chapter)

    @Test
    fun remoteIdsAreStableNegativeAndDistinct() {
        val a = StudyLogic.remoteId("abc", 12L)
        assertEquals(a, StudyLogic.remoteId("abc", 12L))
        assertTrue(a < 0)
        assertTrue(a != StudyLogic.remoteId("abc", 13L))
        assertTrue(a != StudyLogic.remoteId("abd", 12L))
    }

    @Test
    fun mergeKeepsTheNewerRecordAndTiesStayLocal() {
        val local = listOf("a" to 5L, "b" to 5L, "c" to 5L)
        val remote = listOf("a" to 9L, "b" to 1L, "d" to 2L)
        val merged = StudyLogic.merge(local, remote, { it.first }, { it.second }).toMap()
        assertEquals(mapOf("a" to 9L, "b" to 5L, "c" to 5L, "d" to 2L), merged)
    }

    @Test
    fun streakCountsBackFromTodayOrYesterday() {
        assertEquals(3, StudyLogic.streak(setOf(8L, 9L, 10L), 10L))
        assertEquals(2, StudyLogic.streak(setOf(8L, 9L), 10L))
        assertEquals(0, StudyLogic.streak(setOf(7L), 10L))
        assertEquals(0, StudyLogic.streak(emptySet(), 10L))
    }

    @Test
    fun chaptersSortByNumber() {
        assertTrue(StudyLogic.natural("Chapter 2", "Chapter 10") < 0)
        assertTrue(StudyLogic.natural("10. Optics", "9. Waves") > 0)
        assertEquals(0, StudyLogic.natural("Cells", "cells"))
    }

    @Test
    fun pinsAreOrganisedBySubjectThenChapterWithOthersLast() {
        val lectures = listOf(lecture(1, "Physics", "10. Optics"), lecture(2, "Physics", "2. Motion"), lecture(3, "Biology", ""))
        val places = StudyLogic.organise(listOf(pin(1, 1), pin(2, 2), pin(3, 3), pin(4, 99)), lectures).map { it.first }
        assertEquals(
            listOf(
                "Biology" to StudyLogic.NO_CHAPTER,
                "Physics" to "2. Motion",
                "Physics" to "10. Optics",
                StudyLogic.NO_SUBJECT to StudyLogic.NO_CHAPTER,
            ),
            places,
        )
    }

    @Test
    fun weakChaptersWeighOpenDoubtsMissesAndOverdue() {
        val lectures = listOf(lecture(1, "Physics", "A"), lecture(2, "Physics", "B"), lecture(3, "Physics", "C"))
        val pins = listOf(
            pin(1, 1, label = "doubt", due = 200),
            pin(2, 1, label = "doubt", resolved = true, due = 200),
            pin(3, 2, misses = 3, due = 50),
            pin(4, 3, due = 200),
        )
        val weak = StudyLogic.weakChapters(lectures, pins, 100L)
        assertEquals(listOf("B", "A"), weak.map { it.chapter })
        assertEquals(1, weak[1].openDoubts)
        assertEquals(4, weak[0].score)
    }
}
