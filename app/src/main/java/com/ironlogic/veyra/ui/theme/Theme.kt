package com.ironlogic.veyra.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

@Composable
fun VeyraTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = VeyraColors.Violet,
        onPrimary = VeyraColors.OnAccent,
        secondary = VeyraColors.Pink,
        background = VeyraColors.Bg,
        onBackground = VeyraColors.TextPrimary,
        surface = VeyraColors.Surface,
        onSurface = VeyraColors.TextPrimary,
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        content = content,
    )
}
