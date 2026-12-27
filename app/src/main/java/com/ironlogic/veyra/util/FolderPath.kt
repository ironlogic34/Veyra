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

    /** The folder one level up; "" is the top of the library. */
    fun parent(path: String): String = if ('/' in path) path.substringBeforeLast('/') else ""

    /** True when [folder] is [path] or lies somewhere inside it. "" contains everything. */
    fun isUnder(folder: String, path: String): Boolean =
        path.isEmpty() || folder == path || folder.startsWith("$path/")

    /**
     * The folders directly inside [path], each with the number of files anywhere inside it.
     * [folders] holds one entry per file.
     */
    fun children(folders: List<String>, path: String): List<Pair<String, Int>> {
        val counts = LinkedHashMap<String, Int>()
        for (folder in folders) {
            if (!isUnder(folder, path) || folder == path) continue
            val rest = if (path.isEmpty()) folder else folder.substring(path.length + 1)
            val child = if (path.isEmpty()) rest.substringBefore('/') else "$path/${rest.substringBefore('/')}"
            counts[child] = (counts[child] ?: 0) + 1
        }
        return counts.map { it.key to it.value }
    }
}
