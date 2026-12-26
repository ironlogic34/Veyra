package com.ironlogic.veyra.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf

/**
 * Corner roundness of every Veyra button, as a percentage of the button's shorter side:
 * 0 = square corners, 50 = full pill / circle. Changed live from Settings.
 */
val LocalButtonRadius = compositionLocalOf { 50 }

fun buttonShape(percent: Int) = RoundedCornerShape(percent = percent.coerceIn(0, 50))
