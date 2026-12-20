package com.ironlogic.veyra.data.video

/** Orders and validates persisted progress records independently of Android storage. */
object VideoPlaybackProgressPolicy {
    /** Returns only records stored under the key derived from their own media URI. */
    fun matchingStorageEntries(
        entries: Iterable<Pair<String, VideoProgress>>,
        keyForContentUri: (String) -> String,
    ): List<VideoProgress> = entries.mapNotNull { (storageKey, progress) ->
        progress.takeIf { storageKey == keyForContentUri(it.contentUri) }
    }

    /** Returns all unfinished entries newest first, with a stable URI tie-breaker. */
    fun recentUnfinished(progresses: Iterable<VideoProgress>): List<VideoProgress> =
        progresses.asSequence()
            .filter { progress ->
                progress.contentUri.isNotBlank() &&
                    progress.lastUpdatedEpochMs >= 0L &&
                    VideoResumePolicy.shouldResume(progress.positionMs, progress.durationMs)
            }
            .sortedWith(
                compareByDescending<VideoProgress> { it.lastUpdatedEpochMs }
                    .thenByDescending { it.contentUri },
            )
            .toList()

    /** Picks the newest unfinished progress entry, with the same stable tie-breaker. */
    fun mostRecent(progresses: Iterable<VideoProgress>): VideoProgress? =
        recentUnfinished(progresses).firstOrNull()
}
