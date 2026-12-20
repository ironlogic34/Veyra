package com.ironlogic.veyra.data.video

import java.util.Locale

/**
 * Selects deterministic local-library recommendations for the current video.
 *
 * Same-folder items rank first, then exact MIME-type matches. Remaining videos
 * are a newest-first fallback; the current item and duplicate media identities
 * are never returned.
 */
internal object VideoRelatedItems {
    const val DEFAULT_LIMIT = 10

    fun select(
        currentVideo: VideoItem,
        candidates: List<VideoItem>,
        limit: Int = DEFAULT_LIMIT,
    ): List<VideoItem> {
        require(currentVideo.contentUri.isNotBlank()) { "current video identity must not be blank." }
        require(limit >= 0) { "limit must not be negative." }
        if (limit == 0) return emptyList()

        val currentFolder = normalizeFolder(currentVideo.relativePath)
        val currentMimeType = normalizeMimeType(currentVideo.mimeType)

        return candidates.asSequence()
            .filter { it.contentUri != currentVideo.contentUri }
            .distinctBy(VideoItem::contentUri)
            .sortedWith(
                compareByDescending<VideoItem> { candidate ->
                    relevanceScore(
                        currentFolder = currentFolder,
                        currentMimeType = currentMimeType,
                        candidateFolder = normalizeFolder(candidate.relativePath),
                        candidateMimeType = normalizeMimeType(candidate.mimeType),
                    )
                }
                    .thenByDescending(VideoItem::modifiedEpochSeconds)
                    .thenBy { it.displayName.lowercase(Locale.ROOT) }
                    .thenBy(VideoItem::contentUri),
            )
            .take(limit)
            .toList()
    }

    private fun relevanceScore(
        currentFolder: String?,
        currentMimeType: String?,
        candidateFolder: String?,
        candidateMimeType: String?,
    ): Int {
        val sameFolder = currentFolder != null && currentFolder == candidateFolder
        val sameMimeType = currentMimeType != null && currentMimeType == candidateMimeType

        return (if (sameFolder) SAME_FOLDER_SCORE else 0) +
            (if (sameMimeType) SAME_MIME_TYPE_SCORE else 0)
    }

    private fun normalizeFolder(path: String?): String? =
        path
            ?.replace('\\', '/')
            ?.split('/')
            ?.map(String::trim)
            ?.filter(String::isNotBlank)
            ?.joinToString("/")
            ?.lowercase(Locale.ROOT)
            ?.takeIf(String::isNotBlank)

    private fun normalizeMimeType(mimeType: String?): String? =
        mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf(String::isNotBlank)

    private const val SAME_FOLDER_SCORE = 2
    private const val SAME_MIME_TYPE_SCORE = 1
}
