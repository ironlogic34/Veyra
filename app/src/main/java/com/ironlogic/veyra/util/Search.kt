package com.ironlogic.veyra.util

/** Matching for the live search (pure, so it can be unit-tested). */
object Search {
    /**
     * How well a file matches what was typed; 0 = not at all. Every typed word must appear in the
     * name, a tag, the folder or the description; names count for more than the rest.
     */
    fun score(query: String, title: String, folder: String, tags: List<String>, description: String): Int {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return 0
        val name = title.lowercase()
        val path = folder.lowercase()
        val notes = description.lowercase()
        var total = 0
        for (word in words) {
            val best = when {
                name.startsWith(word) -> 10
                name.contains(word) -> 7
                tags.any { it.lowercase().contains(word.removePrefix("#")) } -> 6
                path.contains(word) -> 3
                notes.contains(word) -> 2
                else -> return 0
            }
            total += best
        }
        return total
    }

    /** "#anime, Night trip ,anime" -> [anime, Night trip] */
    fun parseTags(text: String): List<String> =
        text.split(',', '\n')
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
}
