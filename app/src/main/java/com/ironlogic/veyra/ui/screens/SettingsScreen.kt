package com.ironlogic.veyra.ui.screens

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.data.SearchStyle
import com.ironlogic.veyra.data.FolderAnim
import com.ironlogic.veyra.data.FolderLayout
import com.ironlogic.veyra.data.GlassEffect
import com.ironlogic.veyra.data.LiquidPalette
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.data.SortKey
import com.ironlogic.veyra.data.PlayerOrientation
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import com.ironlogic.veyra.ui.components.VeyraLogo
import com.ironlogic.veyra.data.CrashLog
import androidx.compose.ui.platform.LocalContext
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.BackgroundStyle
import com.ironlogic.veyra.data.MotionStyle
import com.ironlogic.veyra.data.PageTransition
import com.ironlogic.veyra.data.SplashStyle
import com.ironlogic.veyra.data.SwipeAction
import com.ironlogic.veyra.data.TouchEffect
import com.ironlogic.veyra.data.ViewType
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.nav.SettingsCategory
import com.ironlogic.veyra.ui.theme.ColorMoods
import com.ironlogic.veyra.ui.theme.VeyraColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Settings. Tablet ([twoColumns]): categories on the left, options on the right.
 * Phone: a list of categories, each opening its own page.
 */
@Composable
fun SettingsScreen(
    vm: VeyraViewModel,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    twoColumns: Boolean = false,
) {
    if (twoColumns) {
        Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSurface(Modifier.width(260.dp).fillMaxHeight(), RoundedCornerShape(22.dp)) {
                CategoryList(
                    selected = vm.settingsCategory,
                    onPick = { vm.settingsCategory = it },
                    contentPadding = PaddingValues(10.dp),
                )
            }
            CategoryPage(vm, vm.settingsCategory, bottomPadding, Modifier.weight(1f))
        }
    } else {
        Column(modifier.fillMaxSize()) {
            PageTitle("Settings")
            CategoryList(
                selected = null,
                onPick = { vm.push(Route.Settings(it)) },
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
            )
        }
    }
}

/** Phone: one category as its own page (reached from the list, left by back or swipe). */
@Composable
fun SettingsCategoryScreen(vm: VeyraViewModel, category: SettingsCategory, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
            Box(
                Modifier
                    .size(48.dp)
                    .veyraTouch(CircleShape, onClick = { vm.pop() }),
                contentAlignment = Alignment.Center,
            ) {
                VIconImage(VIcon.Back, Modifier.size(24.dp))
            }
            PageTitle(category.label)
        }
        CategoryPage(vm, category, 32.dp, Modifier.weight(1f).padding(horizontal = 16.dp))
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text = text,
        color = VeyraColors.TextPrimary,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun CategoryList(
    selected: SettingsCategory?,
    onPick: (SettingsCategory) -> Unit,
    contentPadding: PaddingValues,
) {
    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SettingsCategory.entries.size) { i ->
            val category = SettingsCategory.entries[i]
            val active = category == selected
            val shape = RoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .veyraTouch(shape, onClick = { onPick(category) })
                    .background(
                        if (active) VeyraColors.Violet.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f),
                        shape,
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VIconImage(
                    category.icon,
                    Modifier.size(22.dp),
                    if (active) VeyraColors.Violet else VeyraColors.TextSecondary,
                )
                Column(Modifier.weight(1f)) {
                    Text(category.label, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(category.summary, color = VeyraColors.TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CategoryPage(
    vm: VeyraViewModel,
    category: SettingsCategory,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = category.name) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (category) {
                    SettingsCategory.Appearance -> AppearancePage(vm)
                    SettingsCategory.Motion -> MotionPage(vm)
                    SettingsCategory.Library -> LibraryPage(vm)
                    SettingsCategory.Playback -> PlaybackPage(vm)
                    SettingsCategory.Gestures -> GesturesPage(vm)
                    SettingsCategory.About -> AboutPage(vm)
                }
            }
        }
    }
}

// ---- pages --------------------------------------------------------------------------------------

@Composable
private fun AppearancePage(vm: VeyraViewModel) {
    val s = vm.settings

    Card("Theme colour", "Drag the bars to match your mood. The whole app changes live.") {
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(VeyraColors.accentHorizontal(), RoundedCornerShape(18.dp)),
        )
        Label("Colour")
        ColorBar(
            value = s.accentHue / 360f,
            colors = (0..12).map { Color.hsv((it * 30f) % 360f, 0.6f, 1f) },
            onChange = { s.accentHue = it * 360f },
        )
        Label("Strength")
        ColorBar(
            value = s.accentVibrance,
            colors = listOf(Color.hsv(s.accentHue % 360f, 0.15f, 1f), Color.hsv(s.accentHue % 360f, 0.85f, 1f)),
            onChange = { s.accentVibrance = it },
        )
        Label("Gradient mix")
        ColorBar(
            value = s.accentSpread / 180f,
            colors = (0..6).map { Color.hsv((s.accentHue + it * 30f) % 360f, 0.6f, 1f) },
            onChange = { s.accentSpread = it * 180f },
        )
        Label("Moods")
        Chips {
            ColorMoods.forEach { mood ->
                val selected = abs(s.accentHue - mood.hue) < 1f &&
                    abs(s.accentVibrance - mood.vibrance) < 0.01f &&
                    abs(s.accentSpread - mood.spread) < 1f
                VeyraChip(mood.name, {
                    s.accentHue = mood.hue
                    s.accentVibrance = mood.vibrance
                    s.accentSpread = mood.spread
                }, selected = selected)
            }
        }
    }

    Card("Background", "Liquid is the slow, thick colour flow.") {
        Chips {
            BackgroundStyle.entries.forEach {
                VeyraChip(it.label, { s.backgroundStyle = it }, selected = s.backgroundStyle == it)
            }
        }
        if (s.backgroundStyle == BackgroundStyle.Liquid) {
            Label("Liquid colours")
            Chips {
                LiquidPalette.entries.forEach {
                    VeyraChip(it.label, { s.liquidPalette = it }, selected = s.liquidPalette == it)
                }
            }
            Label("Flow speed (all the way left holds it still)")
            // The bar covers still to 3x.
            ValueBar(s.liquidSpeed / 3f, if (s.liquidSpeed < 0.05f) "Still" else "${(s.liquidSpeed * 10).roundToInt() / 10f}x") {
                s.liquidSpeed = if (it < 0.02f) 0f else it * 3f
            }
        }
    }

    Card("Glass effect", "Full bends the liquid at the panel edges (Android 13+). Light or Off save battery.") {
        Chips {
            GlassEffect.entries.forEach {
                VeyraChip(it.label, { s.glassEffect = it }, selected = s.glassEffect == it)
            }
        }
    }

    Card("Glass density", "How solid the frosted panels look.") {
        ValueBar(s.glassIntensity, "${(s.glassIntensity * 100).roundToInt()}%") { s.glassIntensity = it }
    }

    Card("Button corners", "From square to fully round.") {
        ValueBar(s.buttonRadius / 50f, "${s.buttonRadius * 2}%") { s.buttonRadius = (it * 50f).roundToInt() }
        Chips { VeyraChip("Preview button", {}, selected = true) }
    }

    SwitchRow("Ambient player", "A glow that follows the colours of the video", s.ambientGlow) { s.ambientGlow = it }
    if (s.ambientGlow) {
        ValueBar(s.ambientStrength, "Glow") { s.ambientStrength = it }
        ValueBar(s.ambientSpread, "Reach") { s.ambientSpread = it }
        Text(
            "Liquid colour spreads behind the picture without shrinking it or adding a frame.",
            color = VeyraColors.TextMuted,
            fontSize = 11.sp,
        )
    }

    var editingProfile by remember { mutableStateOf(false) }
    Card("Your profile", "Picture, name, username and device ID.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(vm, 44.dp)
            Spacer(Modifier.width(12.dp))
            VeyraChip("Edit profile", { editingProfile = true })
        }
    }
    if (editingProfile) ProfileEditor(vm) { editingProfile = false }
}

@Composable
private fun MotionPage(vm: VeyraViewModel) {
    val s = vm.settings
    Card("Animation style", "Smooth is the soft, springy default. Minimal is best on slower phones.") {
        Chips {
            MotionStyle.entries.forEach {
                VeyraChip(it.label, { s.motionStyle = it }, selected = s.motionStyle == it)
            }
        }
    }
    Card("Touch effect", "What happens under your finger. Try it on any button.") {
        Chips {
            TouchEffect.entries.forEach {
                VeyraChip(it.label, { s.touchEffect = it }, selected = s.touchEffect == it)
            }
        }
    }
    Card("Page transition", "How a new page enters.") {
        Chips {
            PageTransition.entries.forEach {
                VeyraChip(it.label, { s.pageTransition = it }, selected = s.pageTransition == it)
            }
        }
    }
    Card("Opening animation", "Seen the next time Veyra starts.") {
        Chips {
            SplashStyle.entries.forEach {
                VeyraChip(it.label, { s.splashStyle = it }, selected = s.splashStyle == it)
            }
        }
    }
    SwitchRow("Haptic feedback", "A light tick when you press a button", s.haptics) { s.haptics = it }
}

@Composable
private fun LibraryPage(vm: VeyraViewModel) {
    val s = vm.settings
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri)
    }
    Card("Your folders", "Added folders are scanned for videos, songs, subtitles and lyrics.") {
        s.extraFolders.forEach { tree ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Uri.decode(tree).substringAfterLast(':').ifBlank { "Storage root" },
                    color = VeyraColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                IconTap(VIcon.Close, { vm.removeFolder(tree) }, size = 36.dp)
            }
        }
        Chips {
            VeyraChip("Add folder", {
                vm.pickingFile = true
                picker.launch(null)
            }, icon = VIcon.Add)
            VeyraChip("Refresh now", { vm.refreshLibraries() }, icon = VIcon.Refresh)
        }
    }
    Card("Sort videos by") {
        Chips {
            SortKey.entries.forEach {
                VeyraChip(it.label, { s.videoSort = it }, selected = s.videoSort == it)
            }
            VeyraChip(if (s.videoSortAscending) "Ascending" else "Descending", {
                s.videoSortAscending = !s.videoSortAscending
            })
        }
    }
    Card("Tablet panels", "Which side the folders sit on.") {
        Chips {
            FolderLayout.entries.forEach {
                VeyraChip(it.label, { s.folderLayout = it }, selected = s.folderLayout == it)
            }
        }
    }
    Card("Opening a folder", "How its contents arrive.") {
        Chips {
            FolderAnim.entries.forEach {
                VeyraChip(it.label, { s.folderAnim = it }, selected = s.folderAnim == it)
            }
        }
    }
    Card("Search window", "Opened with the search button above Settings.") {
        Chips {
            SearchStyle.entries.forEach {
                VeyraChip(it.label, { s.searchStyle = it }, selected = s.searchStyle == it)
            }
        }
    }
    SwitchRow("Show all audio", "Include recordings and ringtones in Music", s.musicAllAudio) {
        s.musicAllAudio = it
        vm.loadMusic()
    }
    Card("View") {
        Chips {
            ViewType.entries.forEach {
                VeyraChip(it.label, { s.viewType = it }, selected = s.viewType == it)
            }
        }
    }
    Card("Swipe right on a video") {
        Chips {
            SwipeAction.entries.forEach {
                VeyraChip(it.label, { s.swipeRight = it }, selected = s.swipeRight == it)
            }
        }
    }
    Card("Swipe left on a video") {
        Chips {
            SwipeAction.entries.forEach {
                VeyraChip(it.label, { s.swipeLeft = it }, selected = s.swipeLeft == it)
            }
        }
    }
}

@Composable
private fun PlaybackPage(vm: VeyraViewModel) {
    val s = vm.settings
    SwitchRow("Resume automatically", "Continue each video from where you stopped", vm.autoResume, vm::updateAutoResume)
    SwitchRow("Play in background", "Keep a video's sound going when you leave Veyra", s.backgroundPlay) {
        s.backgroundPlay = it
    }
    SwitchRow(
        "Sound only when the screen is off",
        "Stops decoding the picture while nobody can see it",
        s.videoOffInBackground,
    ) { s.videoOffInBackground = it }
    Card("Custom options", "Buttons on the tablet strip under the player. The number is the order.") {
        CustomButtonPicker(vm)
    }
    SwitchRow("Night filter", "A warmer, softer picture", s.nightFilter) { s.nightFilter = it }
    SwitchRow("Pause when the mic is used", "Calls and headphone unplugging always pause", s.pauseOnMic) {
        s.pauseOnMic = it
    }
    SwitchRow("Play the next video", "Turn off to stop at the end of each video", s.autoNext, vm::updateAutoNext)
    Card("Full-screen direction", "How the phone player turns.") {
        Chips {
            PlayerOrientation.entries.forEach {
                VeyraChip(it.label, { s.orientation = it }, selected = s.orientation == it)
            }
        }
    }
    Card("Default speed") {
        Chips {
            SpeedSteps.forEach {
                VeyraChip(speedLabel(it), { s.defaultSpeed = it }, selected = abs(s.defaultSpeed - it) < 0.001f)
            }
        }
    }
    Card("Aspect ratio", "Original shows the real pixel size.") {
        Chips {
            AspectMode.entries.forEach {
                VeyraChip(it.label, { vm.updateAspect(it) }, selected = vm.aspectMode == it)
            }
        }
    }
    Card("Skip step", "Used by the skip buttons and double-tap.") {
        Chips {
            listOf(5, 10, 15, 30).forEach {
                VeyraChip("$it s", { s.skipStepSec = it }, selected = s.skipStepSec == it)
            }
        }
    }
    Card("Hide player controls after") {
        Chips {
            listOf(2f, 3.5f, 5f, 8f, 0f).forEach {
                val label = when (it) {
                    0f -> "Never"
                    3.5f -> "3.5 s"
                    else -> "${it.toInt()} s"
                }
                VeyraChip(label, { s.controlsHideSec = it }, selected = s.controlsHideSec == it)
            }
        }
    }
    Card("Subtitles") {
        Chips {
            listOf("Small", "Medium", "Large").forEachIndexed { i, name ->
                VeyraChip(name, { s.subtitleSize = i }, selected = s.subtitleSize == i)
            }
            VeyraChip("Dark background", { s.subtitleBackground = !s.subtitleBackground }, selected = s.subtitleBackground)
        }
    }
    Card("Volume boost", "Extra loudness for quiet videos. High values can distort.") {
        Chips {
            listOf(0, 3, 6, 9, 12).forEach {
                VeyraChip(if (it == 0) "Off" else "+$it dB", { vm.updateVolumeBoost(it) }, selected = s.volumeBoostDb == it)
            }
        }
    }
    SwitchRow("Auto picture-in-picture", "Keep playing in a small window when you go home", s.autoPip) { s.autoPip = it }
    SwitchRow("Invert video colours", "Flips the colours of the picture", vm.invertColors, vm::updateInvert)
}

@Composable
private fun GesturesPage(vm: VeyraViewModel) {
    Card("Spells and heat") {
        SwitchRow("Gesture spells", "Three fingers, or the wand button, then draw a shape", vm.settings.spells) {
            vm.settings.spells = it
        }
        SwitchRow("Rewatch heatmap", "The timeline glows where you keep rewinding", vm.settings.heatmap) {
            vm.settings.heatmap = it
        }
    }
    val s = vm.settings
    SwitchRow("Brightness swipe", "Drag up or down on the left half", s.gestureBrightness) { s.gestureBrightness = it }
    SwitchRow("Volume swipe", "Drag up or down on the right half", s.gestureVolume) { s.gestureVolume = it }
    SwitchRow("Seek swipe", "Drag left or right", s.gestureSeek) { s.gestureSeek = it }
    SwitchRow("Hold for 2x", "Long-press the video", s.gestureLongPress) { s.gestureLongPress = it }
    SwitchRow("Double-tap to skip", "Left half goes back, right half forward", s.gestureDoubleTap) {
        s.gestureDoubleTap = it
    }
    Card("Swipe sensitivity") {
        // The bar covers 0.5x to 2x.
        ValueBar(
            value = (s.gestureSensitivity - 0.5f) / 1.5f,
            label = "${(s.gestureSensitivity * 100).roundToInt()}%",
        ) { s.gestureSensitivity = 0.5f + it * 1.5f }
    }
}

@Composable
private fun AboutPage(vm: VeyraViewModel) {
    val context = LocalContext.current
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }
    var crash by remember { mutableStateOf(CrashLog.read(context)) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.backUp(uri)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }

    Card("Veyra : Player") {
        VeyraLogo(
            Modifier
                .size(64.dp)
                .veyraTouch(CircleShape, onClick = vm::knock),
        )
        Text(
            "Version 0.8.0",
            color = VeyraColors.TextPrimary,
            fontSize = 13.sp,
            modifier = Modifier.veyraTouch(RoundedCornerShape(8.dp), onClick = vm::versionTapped).padding(6.dp),
        )
        Text(
            "Your own player: no ads, no accounts, and your files stay on your devices.",
            color = VeyraColors.TextSecondary,
            fontSize = 13.sp,
        )
        Chips {
            // Without a screen lock this button would open the vault for anyone, so only the knock does.
            val secure = LocalContext.current.getSystemService(android.app.KeyguardManager::class.java)
                ?.isDeviceSecure == true
            if (secure) {
                VeyraChip("Open vault", { vm.vaultAsked = true }, icon = VIcon.Lock, selected = true)
            }
            if (vm.settings.godMode) VeyraChip("God mode", { vm.godOpen = true }, icon = VIcon.Wand)
        }
    }
    Card("Backup", "Settings, progress, tags, comments, pins and drawings in one file. Not the videos or songs.") {
        Chips {
            VeyraChip("Back up", {
                vm.pickingFile = true
                save.launch("veyra-backup-${LocalDate.now()}.zip")
            })
            VeyraChip("Restore", {
                vm.pickingFile = true
                pick.launch(arrayOf("application/zip", "application/octet-stream"))
            })
        }
        if (restoreFrom != null) {
            Text(
                "This replaces what is in the app now, then restarts it. Use it for this device; " +
                    "two devices restored from one backup would look like the same device to each other.",
                color = VeyraColors.Pink,
                fontSize = 12.sp,
            )
            Chips {
                VeyraChip("Replace and restart", { restoreFrom?.let(vm::restoreBackup); restoreFrom = null }, selected = true)
                VeyraChip("Cancel", { restoreFrom = null })
            }
        }
    }
    Card("Crash log", if (crash == null) "No crash recorded." else "The last crash is saved on this device.") {
        crash?.let { report ->
            Text(report.take(400), color = VeyraColors.TextMuted, fontSize = 10.sp)
            Chips {
                VeyraChip("Share", { CrashLog.share(context) }, selected = true)
                VeyraChip("Clear", {
                    CrashLog.clear(context)
                    crash = null
                })
            }
        }
    }
}

// ---- building blocks ----------------------------------------------------------------------------

@Composable
private fun Card(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(title, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                if (subtitle != null) Text(subtitle, color = VeyraColors.TextMuted, fontSize = 12.sp)
            }
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = VeyraColors.TextSecondary, fontSize = 12.sp)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** A gradient bar with a round handle; [value] and the reported position are 0..1. */
@Composable
private fun ColorBar(value: Float, colors: List<Color>, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                detectTapGestures { latest((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    latest((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val barH = 18.dp.toPx()
        val handle = 13.dp.toPx()
        drawRoundRect(
            brush = Brush.horizontalGradient(colors),
            topLeft = Offset(0f, (size.height - barH) / 2f),
            size = androidx.compose.ui.geometry.Size(size.width, barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f),
        )
        val x = handle + (size.width - 2 * handle) * value.coerceIn(0f, 1f)
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = handle + 2.dp.toPx(), center = Offset(x, size.height / 2f))
        drawCircle(Color.White, radius = handle, center = Offset(x, size.height / 2f))
    }
}

@Composable
private fun ValueBar(value: Float, label: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            ColorBar(value, listOf(Color.White.copy(alpha = 0.15f), VeyraColors.Violet), onChange)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = VeyraColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    GlassSurface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = VeyraColors.TextMuted, fontSize = 12.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VeyraColors.Violet,
                    uncheckedThumbColor = VeyraColors.TextSecondary,
                    uncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                    uncheckedBorderColor = VeyraColors.GlassBorder,
                ),
            )
        }
    }
}
