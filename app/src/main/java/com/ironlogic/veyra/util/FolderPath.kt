package com.ironlogic.veyra.util

/** Pure helpers for folder paths (kept free of Android classes so they are unit-testable). */
object FolderPath {
    const val ROOT = "Root"

    /** "Movies/Anime/" -> "Movies/Anime"; null, blank or "/" -> "Root". */
    fun normalize(raw: String?): String {
        val trimmed = raw.orEmpty().trim().trim('/')
        return if (trimmed.isEmpty()) ROOT else trimmed
    }

    /** First path segment: "Movies/Anime/Op" -> "Movies". */
    fun top(path: String): String = path.substringBefore('/')

    /** Everything after the first segment: "Movies/Anime/Op" -> "Anime/Op"; "Movies" -> "". */
    fun sub(path: String): String = if ('/' in path) path.substringAfter('/') else ""

    /** Pre-Android-10 fallback: turn a file's absolute path into a relative folder path. */
    fun fromAbsoluteFilePath(absolutePath: String?): String {
        if (absolutePath.isNullOrBlank()) return ROOT
        val withoutPrefix = absolutePath
            .removePrefix("/storage/emulated/0/")
            .removePrefix("/sdcard/")
        return normalize(withoutPrefix.substringBeforeLast('/', ""))
    }
}
