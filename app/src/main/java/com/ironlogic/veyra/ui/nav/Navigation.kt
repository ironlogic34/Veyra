package com.ironlogic.veyra.ui.nav

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.geometry.Offset
import com.ironlogic.veyra.ui.components.IconTap
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.data.PageTransition
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.LocalButtonRadius
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.ui.theme.buttonShape
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/** Top-level places in the app. */
enum class Destination(val label: String, val icon: VIcon) {
    Video("Video", VIcon.VideoLib),
    Music("Music", VIcon.Music),
    Stream("Stream", VIcon.Stream),
    Study("Study", VIcon.Book),
    Galaxy("Galaxy", VIcon.Galaxy),
    Settings("Settings", VIcon.Settings),
}

/** Phone navigation: floating glass dock. The selected item grows and shows its label. */
@Composable
fun FloatingDock(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    onSearch: () -> Unit,
    onSearchPlaced: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Five places and search have to fit across a small phone.
    val tight = LocalConfiguration.current.screenWidthDp < 420
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(36.dp), lens = true) {
        Row(
            modifier = Modifier.padding(if (tight) 4.dp else 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (tight) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Destination.entries.forEach { dest ->
                if (dest == Destination.Settings) {
                    IconTap(
                        VIcon.Search,
                        onSearch,
                        Modifier.onGloballyPositioned {
                            onSearchPlaced(it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f))
                        },
                        size = if (tight) 40.dp else 44.dp,
                    )
                }
                DockItem(dest, dest == selected, tight) { onSelect(dest) }
            }
        }
    }
}

@Composable
private fun DockItem(dest: Destination, selected: Boolean, tight: Boolean, onClick: () -> Unit) {
    val shape = buttonShape(LocalButtonRadius.current)
    val tint = if (selected) VeyraColors.OnAccent else VeyraColors.TextPrimary
    Row(
        modifier = Modifier
            .animateContentSize(animationSpec = Motion.spatial())
            .height(52.dp)
            .veyraTouch(shape, onClick = onClick)
            .then(
                if (selected) Modifier.background(VeyraColors.accentHorizontal(), shape) else Modifier,
            )
            .padding(horizontal = if (tight) 7.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        VIconImage(dest.icon, Modifier.size(if (selected) 26.dp else 22.dp), tint)
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            Text(
                text = dest.label,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** Tablet navigation: slim vertical rail. The menu button at the bottom expands it to show labels. */
@Composable
fun SideRail(
    selected: Destination,
    onSelect: (Destination) -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSearch: () -> Unit,
    /** Reports the middle of the search button, so the search window can grow out of it. */
    onSearchPlaced: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val width by animateDpAsState(
        targetValue = if (expanded) 176.dp else 68.dp,
        animationSpec = Motion.spatial(),
        label = "railWidth",
    )
    GlassSurface(
        modifier = modifier.width(width),
        shape = RoundedCornerShape(26.dp),
        lens = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Destination.entries.forEach { dest ->
                if (dest == Destination.Settings) {
                    Box(
                        Modifier.onGloballyPositioned {
                            onSearchPlaced(it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f))
                        },
                    ) {
                        RailItem(
                            icon = VIcon.Search,
                            label = "Search",
                            selected = false,
                            dimmed = false,
                            expanded = expanded,
                            onClick = onSearch,
                        )
                    }
                }
                RailItem(
                    icon = dest.icon,
                    label = dest.label,
                    selected = dest == selected,
                    dimmed = false,
                    expanded = expanded,
                    onClick = { onSelect(dest) },
                )
            }
            Spacer(Modifier.weight(1f))
            RailItem(
                icon = VIcon.Menu,
                label = if (expanded) "Collapse" else "Expand",
                selected = false,
                dimmed = false,
                expanded = expanded,
                onClick = onToggleExpand,
            )
        }
    }
}

@Composable
private fun RailItem(
    icon: VIcon,
    label: String,
    selected: Boolean,
    dimmed: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val shape = buttonShape(LocalButtonRadius.current)
    val tint = if (selected) VeyraColors.OnAccent else VeyraColors.TextPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (dimmed) 0.4f else 1f)
            .veyraTouch(shape, onClick = onClick)
            .then(
                if (selected) {
                    Modifier.background(VeyraColors.accentHorizontal(), shape)
                } else {
                    Modifier.background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f), shape)
                },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VIconImage(icon, Modifier.size(24.dp), tint)
        if (expanded) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                color = tint,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

/**
 * Draws the page stack with push/pop animations and swipe-back with a live preview of the page
 * underneath. Works with the system back gesture (predictive back) and with a drag that starts
 * near the left edge.
 *
 * [pageBackground] is asked per page: pushed pages are opaque so the one underneath does not show
 * through, while the home page may stay see-through over the moving background.
 */
@Composable
fun SwipeBackHost(
    stack: List<Route>,
    onBack: () -> Unit,
    gestureEnabled: Boolean,
    pageBackground: (Route) -> Modifier,
    modifier: Modifier = Modifier,
    content: @Composable (Route) -> Unit,
) {
    var drawn by remember { mutableStateOf(stack) }
    var following by remember { mutableStateOf(false) } // a finger is moving the page
    val away = remember { Animatable(0f) } // 0 = top page fully shown, 1 = gone
    val scope = rememberCoroutineScope()
    val saved = rememberSaveableStateHolder()
    val latestBack by rememberUpdatedState(onBack)
    val canGoBack = stack.size > 1 && gestureEnabled

    LaunchedEffect(stack) {
        val spec = tween<Float>(Motion.pageMillis, easing = FastOutSlowInEasing)
        if (stack.size > drawn.size) {
            away.snapTo(1f)
            drawn = stack
            away.animateTo(0f, spec)
        } else if (stack.size < drawn.size) {
            away.animateTo(1f, spec)
            drawn = stack
            away.snapTo(0f)
        } else {
            drawn = stack
            away.animateTo(0f, spec)
        }
        following = false
    }

    // Registered before the pages, so menus and drawers inside a page get the back press first.
    PredictiveBackHandler(enabled = canGoBack) { events ->
        try {
            events.collect {
                following = true
                away.snapTo(it.progress * 0.9f)
            }
            latestBack()
        } catch (e: CancellationException) {
            scope.launch {
                away.animateTo(0f)
                following = false
            }
            throw e
        }
    }

    Box(
        modifier.pointerInput(canGoBack) {
            if (!canGoBack) return@pointerInput
            val edge = 48.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.position.x > edge) return@awaitEachGesture
                var claimed = false
                var fraction = 0f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (!claimed) {
                        if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > dx) break
                        if (dx > viewConfiguration.touchSlop && dx > abs(dy)) {
                            claimed = true
                            following = true
                        }
                    }
                    if (claimed) {
                        change.consume()
                        fraction = (dx / size.width).coerceIn(0f, 1f)
                        val target = fraction
                        scope.launch { away.snapTo(target) }
                    }
                }
                if (claimed) {
                    if (fraction > 0.35f) {
                        latestBack()
                    } else {
                        scope.launch {
                            away.animateTo(0f)
                            following = false
                        }
                    }
                }
            }
        },
    ) {
        val top = drawn.last()
        val under = drawn.getOrNull(drawn.size - 2)
        // While a finger drags, the page always slides with it; otherwise use the chosen style.
        val style = if (following) PageTransition.Slide else Motion.page
        val visible = if (under != null && away.value > 0.001f) listOf(under, top) else listOf(top)

        visible.forEach { route ->
            key(route) {
                val isTop = route == top
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = away.value
                            when {
                                isTop && style == PageTransition.Slide -> translationX = p * size.width
                                isTop && style == PageTransition.Fade -> alpha = 1f - p
                                isTop -> {
                                    alpha = 1f - p
                                    scaleX = 1f - 0.15f * p
                                    scaleY = 1f - 0.15f * p
                                }
                                style == PageTransition.Slide -> {
                                    translationX = -(1f - p) * 0.22f * size.width
                                    scaleX = 0.95f + 0.05f * p
                                    scaleY = 0.95f + 0.05f * p
                                    alpha = 0.55f + 0.45f * p
                                }
                            }
                        }
                        .then(pageBackground(route)),
                ) {
                    saved.SaveableStateProvider(route.toString()) { content(route) }
                }
            }
        }
    }
}
