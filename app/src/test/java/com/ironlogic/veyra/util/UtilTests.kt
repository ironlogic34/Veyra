package com.ironlogic.veyra.util

import com.ironlogic.veyra.player.AspectMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPathTest {
    @Test fun normalizeTrimsSlashes() {
        assertEquals("Movies/Anime", FolderPath.normalize("Movies/Anime/"))
        assertEquals("Movies", FolderPath.normalize("/Movies/"))
    }

    @Test fun normalizeEmptyBecomesRoot() {
        assertEquals("Root", FolderPath.normalize(null))
        assertEquals("Root", FolderPath.normalize(""))
        assertEquals("Root", FolderPath.normalize("/"))
    }

    @Test fun topAndSub() {
        assertEquals("Movies", FolderPath.top("Movies/Anime/Op"))
        assertEquals("Anime/Op", FolderPath.sub("Movies/Anime/Op"))
        assertEquals("Movies", FolderPath.top("Movies"))
        assertEquals("", FolderPath.sub("Movies"))
    }

    @Test fun absolutePathFallback() {
        assertEquals("Movies/Anime", FolderPath.fromAbsoluteFilePath("/storage/emulated/0/Movies/Anime/ep1.mp4"))
        assertEquals("Root", FolderPath.fromAbsoluteFilePath("/storage/emulated/0/ep1.mp4"))
        assertEquals("Root", FolderPath.fromAbsoluteFilePath(null))
    }
}

class ResumeLogicTest {
    private val minute = 60_000L

    @Test fun shortPositionsStartOver() {
        assertEquals(0L, ResumeLogic.resumePosition(3_000L, 10 * minute))
    }

    @Test fun middlePositionIsResumed() {
        assertEquals(4 * minute, ResumeLogic.resumePosition(4 * minute, 10 * minute))
    }

    @Test fun nearTheEndStartsOver() {
        // 10 min video: the last 5% (30 s) counts as finished.
        assertEquals(0L, ResumeLogic.resumePosition(9 * minute + 40_000L, 10 * minute))
        assertEquals(0L, ResumeLogic.resumePosition(10 * minute, 10 * minute))
    }

    @Test fun unknownDurationStillResumes() {
        assertTrue(ResumeLogic.isResumable(30_000L, 0L))
        assertFalse(ResumeLogic.isResumable(1_000L, 0L))
    }

    @Test fun fractionIsClamped() {
        assertEquals(0f, ResumeLogic.fraction(5_000L, 0L), 0.0001f)
        assertEquals(0.5f, ResumeLogic.fraction(5_000L, 10_000L), 0.0001f)
        assertEquals(1f, ResumeLogic.fraction(20_000L, 10_000L), 0.0001f)
    }
}

class FormatTest {
    @Test fun timeFormatting() {
        assertEquals("0:00", Format.time(0))
        assertEquals("1:05", Format.time(65_000))
        assertEquals("1:02:05", Format.time(3_725_000))
        assertEquals("0:00", Format.time(-5))
    }

    @Test fun sizeFormatting() {
        assertEquals("512 B", Format.size(512))
        assertEquals("1.5 MB", Format.size(1_572_864))
        assertEquals("2.0 GB", Format.size(2L * 1024 * 1024 * 1024))
    }

    @Test fun durationFormatting() {
        assertEquals("0m", Format.duration(0))
        assertEquals("5m", Format.duration(300_000))
        assertEquals("1h 30m", Format.duration(5_400_000))
    }
}

class DateGroupTest {
    private val today = java.time.LocalDate.of(2026, 12, 21)

    @Test fun recentDays() {
        assertEquals("Today", DateGroup.label(today, today))
        assertEquals("Yesterday", DateGroup.label(today.minusDays(1), today))
        assertEquals("This week", DateGroup.label(today.minusDays(3), today))
    }

    @Test fun olderDates() {
        assertEquals("Today", DateGroup.label(today.plusDays(2), today)) // clock skew
        assertEquals("This month", DateGroup.label(java.time.LocalDate.of(2026, 12, 5), today))
        assertEquals("October", DateGroup.label(java.time.LocalDate.of(2026, 10, 20), today))
        assertEquals("March 2025", DateGroup.label(java.time.LocalDate.of(2025, 3, 2), today))
    }
}

class AspectModeTest {
    @Test fun cyclesThroughAllModes() {
        assertEquals(AspectMode.Fill, AspectMode.Fit.next())
        assertEquals(AspectMode.Stretch, AspectMode.Fill.next())
        assertEquals(AspectMode.Original, AspectMode.Stretch.next())
        assertEquals(AspectMode.Fit, AspectMode.Original.next())
    }

    @Test fun mapsToMedia3ResizeModes() {
        assertEquals(0, AspectMode.Fit.resizeMode)      // RESIZE_MODE_FIT
        assertEquals(4, AspectMode.Fill.resizeMode)     // RESIZE_MODE_ZOOM (crop)
        assertEquals(3, AspectMode.Stretch.resizeMode)  // RESIZE_MODE_FILL (distorts)
        assertEquals(0, AspectMode.Original.resizeMode) // sized to native pixels by the screen
    }
}

class SearchTest {
    private fun score(query: String) =
        Search.score(query, "Night trip part 2", "Movies/Anime", listOf("Goa", "friends"), "Filmed on the way home")

    @Test fun everyWordMustMatchSomething() {
        assertTrue(score("night goa") > 0)
        assertEquals(0, score("night paris"))
        assertEquals(0, score("   "))
    }

    @Test fun namesCountMoreThanTagsAndFolders() {
        assertTrue(score("night") > score("goa"))
        assertTrue(score("goa") > score("anime"))
        assertTrue(score("#friends") > 0)
        assertTrue(score("filmed") > 0)
    }

    @Test fun tagsAreCleanedUp() {
        assertEquals(listOf("anime", "Night trip"), Search.parseTags("#anime, Night trip ,Anime,,"))
    }
}

class FolderTreeTest {
    private val folders = listOf("Movies", "Movies/Anime", "Movies/Anime/Op", "Movies/Drama", "Download", "Download")

    @Test fun childrenOfTheTopCountEverythingInside() {
        assertEquals(listOf("Movies" to 4, "Download" to 2), FolderPath.children(folders, ""))
    }

    @Test fun childrenOneLevelDown() {
        assertEquals(listOf("Movies/Anime" to 2, "Movies/Drama" to 1), FolderPath.children(folders, "Movies"))
        assertTrue(FolderPath.children(folders, "Download").isEmpty())
    }

    @Test fun parentAndContainment() {
        assertEquals("Movies", FolderPath.parent("Movies/Anime"))
        assertEquals("", FolderPath.parent("Movies"))
        assertTrue(FolderPath.isUnder("Movies/Anime", "Movies"))
        assertFalse(FolderPath.isUnder("MoviesOld", "Movies"))
    }
}

class RevisionTest {
    @Test
    fun rememberedPinsComeBackLaterAndLater() {
        var stage = 0
        var day = Revision.firstDue(100L)
        assertEquals(101L, day)
        val gaps = (1..5).map {
            val (next, due) = Revision.review(stage, true, day)
            val gap = due - day
            stage = next
            day = due
            gap
        }
        assertEquals(listOf(3L, 7L, 14L, 30L, 30L), gaps)
    }

    @Test
    fun aForgottenPinStartsOver() {
        assertEquals(0 to 201L, Revision.review(3, false, 200L))
        assertTrue(Revision.isDue(201L, 201L))
        assertFalse(Revision.isDue(202L, 201L))
    }
}
