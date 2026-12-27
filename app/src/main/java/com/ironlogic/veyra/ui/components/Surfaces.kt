package com.ironlogic.veyra.ui.components

import com.ironlogic.veyra.data.GlassEffect
import com.ironlogic.veyra.data.SortKey
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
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
    /** The main panels bend the liquid behind them like real glass (when that is switched on). */
    lens: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlass.current
    val live = lens && glass == GlassEffect.Full
    // Glass density comes from Settings > Appearance (0 = see-through, 1 = dense).
    val fill = when {
        glass == GlassEffect.Off -> 1f
        live -> 0.08f + 0.5f * VeyraColors.glass
        else -> 0.25f + 0.65f * VeyraColors.glass
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(if (live) Modifier.liquidLens(shape) else Modifier)
            .background(VeyraColors.BgRaised.copy(alpha = fill))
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

/** Rounded search box used by the video, music and remote libraries. */
@Composable
fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val shape = buttonShape(LocalButtonRadius.current)
    Row(
        modifier = modifier
            .height(44.dp)
            .background(Color.White.copy(alpha = 0.08f), shape)
            .border(1.dp, VeyraColors.GlassBorder, shape)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VIconImage(VIcon.Search, Modifier.size(18.dp), VeyraColors.TextMuted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = VeyraColors.TextMuted, fontSize = 14.sp, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(VeyraColors.Violet),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) IconTap(VIcon.Close, { onChange("") }, size = 34.dp)
    }
}

/** A bare icon button with the touch reaction. */
@Composable
fun IconTap(
    icon: VIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = VeyraColors.TextSecondary,
) {
    Box(
        modifier = modifier
            .size(size)
            .veyraTouch(RoundedCornerShape(50), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        VIconImage(icon, Modifier.size(size * 0.48f), tint)
    }
}

/** Sort button: picks what to sort by; picking the same again flips the direction. */
@Composable
fun SortButton(
    key: SortKey,
    ascending: Boolean,
    onPick: (SortKey, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconTap(VIcon.Sort, { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortKey.entries.forEach { option ->
                val arrow = if (option != key) "" else if (ascending) "  (A to Z / low first)" else "  (Z to A / high first)"
                DropdownMenuItem(
                    text = { Text(option.label + arrow) },
                    onClick = {
                        open = false
                        onPick(option, if (option == key) !ascending else option == SortKey.Name)
                    },
                )
            }
        }
    }
}
