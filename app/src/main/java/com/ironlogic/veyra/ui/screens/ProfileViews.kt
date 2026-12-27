package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format

/** The profile picture, or the person mark on the accent gradient. */
@Composable
fun ProfileAvatar(vm: VeyraViewModel, size: Dp, modifier: Modifier = Modifier) {
    val photo = vm.photo
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(VeyraColors.accentDiagonal()),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            val image = remember(photo) { photo.asImageBitmap() }
            Image(image, "Profile picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            VIconImage(VIcon.Person, Modifier.size(size * 0.52f), VeyraColors.OnAccent)
        }
    }
}

/** Picture, name, username and the hidden device id. */
@Composable
fun ProfileEditor(vm: VeyraViewModel, onClose: () -> Unit) {
    var showId by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.setPhoto(uri)
    }
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(28.dp))
                .border(1.dp, VeyraColors.GlassBorder, RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(vm, 84.dp)
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraChip("Choose photo", {
                        vm.pickingFile = true
                        picker.launch("image/*")
                    }, selected = true)
                    if (vm.photo != null) VeyraChip("Remove photo", { vm.setPhoto(null) })
                }
            }
            Field("Name", vm.profileName, { vm.updateProfileName(it.take(24)) })
            Field("Username (letters, numbers, . and _)", vm.settings.username, vm::updateUsername)
            FieldLabel("Unique ID")
            Text(
                "Tells this device apart when you pair it for streaming.",
                color = VeyraColors.TextMuted,
                fontSize = 11.sp,
            )
            if (showId) {
                SelectionContainer {
                    Text(vm.settings.uid, color = VeyraColors.TextPrimary, fontSize = 13.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip(if (showId) "Hide ID" else "Show ID", { showId = !showId })
                VeyraChip("Done", onClose, selected = true)
            }
        }
    }
}

/**
 * How far the portrait profile card has shrunk into its island. Scrolling the list up folds it,
 * pulling down at the top of the list opens it again.
 */
class IslandState {
    var foldedPx by mutableFloatStateOf(0f)
        private set
    var rangePx = 1f

    /** 0 = the full card, 1 = the small island. */
    val progress: Float get() = (foldedPx / rangePx).coerceIn(0f, 1f)

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0f) return Offset.Zero
            val used = minOf(-available.y, rangePx - foldedPx)
            foldedPx += used
            return Offset(0f, -used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f) return Offset.Zero
            val used = minOf(available.y, foldedPx)
            foldedPx -= used
            return Offset(0f, used)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (progress > 0f && progress < 1f) settle(if (progress > 0.5f) rangePx else 0f)
            return Velocity.Zero
        }
    }

    suspend fun expand() = settle(0f)

    private suspend fun settle(target: Float) {
        animate(foldedPx, target, animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) { value, _ ->
            foldedPx = value.coerceIn(0f, rangePx)
        }
    }
}

private val CardHeight = 124.dp
private val IslandHeight = 52.dp

/** The profile card that pours itself into a small dark island at the top of the portrait screen. */
@Composable
fun ProfileIsland(
    vm: VeyraViewModel,
    state: IslandState,
    greeting: String,
    onOpenProfile: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    state.rangePx = with(LocalDensity.current) { (CardHeight - IslandHeight).toPx() }
    val p = state.progress
    val folded by remember(state) { derivedStateOf { state.progress > 0.5f } }
    val username = vm.settings.username
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val width = lerp(maxWidth, minOf(maxWidth, 236.dp), p)
        val height = lerp(CardHeight, IslandHeight, p)
        val shape = RoundedCornerShape(lerp(30.dp, 26.dp, p))
        Box(
            Modifier
                .width(width)
                .height(height)
                .veyraTouch(shape, onClick = { if (folded) onExpand() else onOpenProfile() })
                .background(lerp(VeyraColors.BgRaised.copy(alpha = 0.72f), Color.Black, p), shape)
                .border(1.dp, VeyraColors.GlassBorder, shape),
        ) {
            if (!folded) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (1f - state.progress * 2f).coerceIn(0f, 1f) }
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileAvatar(vm, 68.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(greeting, color = VeyraColors.TextMuted, fontSize = 12.sp)
                        Text(
                            vm.profileName,
                            color = VeyraColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (username.isNotEmpty()) {
                            Text("@$username", color = VeyraColors.Violet, fontSize = 12.sp, maxLines = 1)
                        }
                        Text(
                            "${vm.videos.size} videos · ${Format.duration(vm.week.sumOf { it.watchedMs })} this week",
                            color = VeyraColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ((state.progress - 0.5f) * 2f).coerceIn(0f, 1f) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProfileAvatar(vm, 36.dp)
                    Text(
                        vm.profileName,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Format.duration(vm.week.sumOf { it.watchedMs }),
                        color = VeyraColors.Violet,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
            }
        }
    }
}
