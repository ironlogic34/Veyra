package com.ironlogic.veyra.data.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoRelatedItemsTest {
    private val current = video(
        id = "current",
        name = "Current.mp4",
        path = "Movies/Action/",
        mimeType = "video/mp4",
        modified = 100L,
    )
    private val sameFolderAndMime = video(
        id = "one",
        name = "A.mp4",
        path = "movies/action",
        mimeType = "VIDEO/MP4",
        modified = 10L,
    )
    private val sameFolder = video(
        id = "two",
        name = "B.mkv",
        path = "Movies/Action/",
        mimeType = "video/x-matroska",
        modified = 20L,
    )
    private val sameMime = video(
        id = "three",
        name = "C.mp4",
        path = "Clips/",
        mimeType = "video/mp4; codecs=avc1",
        modified = 30L,
    )
    private val fallback = video(
        id = "four",
        name = "D.webm",
        path = null,
        mimeType = "video/webm",
        modified = 40L,
    )

    private fun select(
        candidates: List<VideoItem> = listOf(fallback, sameMime, sameFolder, sameFolderAndMime),
        limit: Int = VideoRelatedItems.DEFAULT_LIMIT,
    ) = VideoRelatedItems.select(current, candidates, limit)

    @Test
    fun `ranks same folder and MIME before single matches and fallback`() {
        assertEquals(
            listOf(sameFolderAndMime, sameFolder, sameMime, fallback),
            select(),
        )
    }

    @Test
    fun `excludes current video and deduplicates repeated media identities`() {
        assertEquals(
            listOf(sameFolderAndMime),
            select(
                candidates = listOf(
                    current,
                    sameFolderAndMime,
                    sameFolderAndMime.copy(displayName = "Duplicate entry"),
                ),
            ),
        )
    }

    @Test
    fun `uses newest then name and URI as deterministic tie breakers`() {
        val older = sameMime.copy(
            id = "older",
            contentUri = "content://video/older",
            displayName = "Zebra.mp4",
            modifiedEpochSeconds = 10L,
        )
        val newerZ = sameMime.copy(
            id = "newer-z",
            contentUri = "content://video/newer-z",
            displayName = "zebra.mp4",
            modifiedEpochSeconds = 30L,
        )
        val newerA = sameMime.copy(
            id = "newer-a",
            contentUri = "content://video/newer-a",
            displayName = "Alpha.mp4",
            modifiedEpochSeconds = 30L,
        )

        assertEquals(
            listOf(newerA, newerZ, older),
            select(candidates = listOf(older, newerZ, newerA)),
        )
    }

    @Test
    fun `normalizes folder separators case and MIME parameters`() {
        val normalized = sameFolderAndMime.copy(
            relativePath = "  MOVIES\\\\Action//  ",
            mimeType = " video/mp4 ; codecs=avc1 ",
        )

        assertEquals(
            listOf(normalized),
            select(candidates = listOf(normalized)),
        )
    }

    @Test
    fun `uses newest first when no relevance metadata is available`() {
        val older = video("older", "Older.mp4", null, null, 10L)
        val newer = video("newer", "Newer.mp4", null, null, 20L)

        assertEquals(
            listOf(newer, older),
            select(candidates = listOf(older, newer)),
        )
    }

    @Test
    fun `respects result limit and allows zero results`() {
        assertEquals(listOf(sameFolderAndMime), select(limit = 1))
        assertEquals(emptyList<VideoItem>(), select(limit = 0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects blank current media identity`() {
        VideoRelatedItems.select(current.copy(contentUri = " "), emptyList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects negative result limit`() {
        select(limit = -1)
    }

    private fun video(
        id: String,
        name: String,
        path: String?,
        mimeType: String?,
        modified: Long,
    ) = VideoItem(
        id = "content://video/$id",
        contentUri = "content://video/$id",
        displayName = name,
        durationMs = 60_000L,
        sizeBytes = 1_024L,
        addedEpochSeconds = modified,
        modifiedEpochSeconds = modified,
        relativePath = path,
        mimeType = mimeType,
    )
}
