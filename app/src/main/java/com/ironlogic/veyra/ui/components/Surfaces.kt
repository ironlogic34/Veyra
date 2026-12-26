package com.ironlogic.veyra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.ui.theme.LocalButtonRadius
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.ui.theme.buttonShape

/** Frosted-glass panel: translucent fill, soft top-lit gradient and a hairline border. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color = Color.White,
    borderColor: Color = VeyraColors.GlassBorder,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            // Glass intensity comes from Settings > Appearance (0 = see-through, 1 = dense).
            .background(VeyraColors.BgRaised.copy(alpha = 0.25f + 0.65f * VeyraColors.glass))
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.12f), tint.copy(alpha = 0.03f)),
                ),
            )
            .border(1.dp, borderColor, shape),
        content = content,
    )
}

/**
 * Neumorphic raised shadow (light top-left, dark bottom-right) drawn behind the element.
 * Uses Paint.setShadowLayer, which only renders on Android 9+ (older versions just show no shadow).
 */
fun Modifier.neuShadow(cornerRadius: Dp, elevation: Dp = 8.dp): Modifier = drawWithCache {
    val r = cornerRadius.toPx()
    val e = elevation.toPx()
    val face = VeyraColors.Surface.toArgb()
    val light = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = face
        setShadowLayer(e * 1.5f, -e / 2f, -e / 2f, VeyraColors.NeuLight.toArgb())
    }
    val dark = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = face
        setShadowLayer(e * 1.5f, e / 2f, e / 2f, VeyraColors.NeuDark.toArgb())
    }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, light)
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, dark)
        }
    }
}

/** Round neumorphic icon button with the Veyra touch reaction. */
@Composable
fun NeuButton(
    icon: VIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    enabled: Boolean = true,
    accent: Boolean = false,
) {
    val face = if (accent) {
        VeyraColors.accentDiagonal()
    } else {
        Brush.linearGradient(listOf(VeyraColors.NeuLight, VeyraColors.Surface))
    }
    val percent = LocalButtonRadius.current
    val shape = buttonShape(percent)
    Box(
        modifier = modifier
            .size(size)
            .neuShadow(size * (percent / 100f), 6.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .veyraTouch(shape, enabled = enabled, onClick = onClick)
            .background(face, shape),
        contentAlignment = Alignment.Center,
    ) {
        VIconImage(
            icon = icon,
            modifier = Modifier.size(size * 0.46f),
            tint = if (accent) VeyraColors.OnAccent else VeyraColors.TextPrimary,
        )
    }
}

/** Small pill used for options, filters and settings choices. */
@Composable
fun VeyraChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: VIcon? = null,
    enabled: Boolean = true,
) {
    val shape = buttonShape(LocalButtonRadius.current)
    val textColor = if (selected) VeyraColors.OnAccent else VeyraColors.TextPrimary
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .veyraTouch(shape, enabled = enabled, onClick = onClick)
            .then(
                if (selected) {
                    Modifier.background(VeyraColors.accentHorizontal(), shape)
                } else {
                    Modifier
                        .background(Color.White.copy(alpha = 0.08f), shape)
                        .border(1.dp, VeyraColors.GlassBorder, shape)
                },
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            VIconImage(icon, Modifier.size(16.dp), textColor)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
