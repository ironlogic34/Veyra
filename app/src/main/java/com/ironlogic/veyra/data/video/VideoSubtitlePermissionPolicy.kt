package com.ironlogic.veyra.data.video

object VideoSubtitlePermissionPolicy {
    fun uriToRelease(
        previousUri: String?,
        nextUri: String?,
        isStillSelected: (String) -> Boolean = { false },
    ): String? = previousUri?.takeIf {
        it.isNotBlank() && it != nextUri && !isStillSelected(it)
    }
}
