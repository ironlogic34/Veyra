package com.ironlogic.veyra.ui

import com.ironlogic.veyra.ui.screens.PinEditor
import com.ironlogic.veyra.ui.screens.QuickPin
import com.ironlogic.veyra.ui.screens.PlaceDialog
import com.ironlogic.veyra.ui.screens.LabelsDialog
import com.ironlogic.veyra.ui.screens.TagsDialog
import com.ironlogic.veyra.ui.screens.DeleteDialog
import com.ironlogic.veyra.ui.screens.AddLectureDialog
import com.ironlogic.veyra.ui.screens.SearchOverlay
import com.ironlogic.veyra.ui.components.resolveGlass
import com.ironlogic.veyra.ui.components.LocalGlass
import com.ironlogic.veyra.ui.components.LiquidBackground
import com.ironlogic.veyra.ui.components.LiquidState
import com.ironlogic.veyra.data.GlassEffect
import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.animateDpAsState
import androidx.activity.result.IntentSenderRequest
import android.app.Activity
import android.app.KeyguardManager
import com.ironlogic.veyra.ui.screens.VaultScreen
import com.ironlogic.veyra.ui.screens.GodConsole
import com.ironlogic.veyra.ui.screens.NowPlaying
import com.ironlogic.veyra.ui.screens.MusicDialogs
import com.ironlogic.veyra.ui.screens.CastDialog
import com.ironlogic.veyra.ui.screens.CastBar
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.data.PlayerOrientation
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.BackgroundStyle
import com.ironlogic.veyra.data.SplashStyle
import com.ironlogic.veyra.ui.components.SplashOverlay
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.nav.SwipeBackHost
import com.ironlogic.veyra.ui.screens.DetailsDialog
import com.ironlogic.veyra.ui.screens.LibraryActions
import com.ironlogic.veyra.ui.screens.PhoneScreen
import com.ironlogic.veyra.ui.screens.SettingsCategoryScreen
import com.ironlogic.veyra.ui.screens.TabletScreen
import com.ironlogic.veyra.ui.screens.VideoPlayerBox
import com.ironlogic.veyra.ui.theme.LocalButtonRadius
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.SystemControls
import com.ironlogic.veyra.util.findActivity

@Composable
fun VeyraApp(vm: VeyraViewModel) {
    val context = LocalContext.current
    val config = LocalConfiguration.current

    // Phone and tablet are separate designs. The tablet design is landscape-only; a tablet held in
    // portrait falls back to the phone layout.
    val bigScreen = config.smallestScreenWidthDp >= 600
    val useTabletLayout = bigScreen && config.screenWidthDp > config.screenHeightDp

    val videoPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    fun has(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(has(videoPermission)) }
    var audioGranted by remember { mutableStateOf(has(audioPermission)) }
    val wanted = remember { arrayOf(videoPermission, audioPermission).distinct().toTypedArray() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = has(videoPermission)
        audioGranted = has(audioPermission)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openUri(uri)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri)
    }
    LaunchedEffect(Unit) {
        if (!granted || !audioGranted) permissionLauncher.launch(wanted)
    }
    LaunchedEffect(granted, audioGranted) {
        vm.onPermissions(granted, audioGranted)
    }
    // Permission can also be granted from the system settings while we are away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = has(videoPermission)
        audioGranted = has(audioPermission)
    }

    val actions = LibraryActions(
        granted = granted,
        audioGranted = audioGranted,
        requestPermission = { permissionLauncher.launch(wanted) },
        openFile = {
            vm.pickingFile = true
            openLauncher.launch(arrayOf("video/*"))
        },
        addFolder = {
            vm.pickingFile = true
            folderLauncher.launch(null)
        },
    )

    // Fullscreen (tablet), the phone's player page and picture-in-picture all hide the system bars.
    val onPlayerPage = vm.stack.last() == Route.Player
    val immersive = vm.fullscreen || onPlayerPage || vm.inPip
    val turned = vm.turnOverride
    val orientation = when {
        !immersive || bigScreen || vm.inPip -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        turned == true -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        turned == false -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        vm.settings.orientation == PlayerOrientation.Follow -> ActivityInfo.SCREEN_ORIENTATION_USER
        vm.settings.orientation == PlayerOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        vm.settings.orientation == PlayerOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        vm.player.tallVideo == null -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        vm.player.tallVideo == true -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    FullscreenEffect(immersive = immersive, orientation = orientation)
    BackHandler(enabled = vm.fullscreen) {
        vm.player.pause()
        vm.fullscreen = false
    }

    // Brightness changed by the swipe gesture only applies while a video fills the screen.
    LaunchedEffect(immersive) {
        if (!immersive) SystemControls(context).resetBrightness()
    }
    LaunchedEffect(vm.pendingOpen) {
        if (vm.pendingOpen) {
            if (!useTabletLayout) vm.push(Route.Player)
            vm.pendingOpen = false
        }
    }

    // A video that arrived from another device (cast or streamed) opens the player.
    var seenArrivals by rememberSaveable { mutableIntStateOf(vm.stream.arrivals) }
    LaunchedEffect(vm.stream.arrivals) {
        if (vm.stream.arrivals > seenArrivals) {
            vm.playerLocked = false
            vm.nowPlayingOpen = false
            // The tablet's Stream page has its own player, so it stays there.
            if (!useTabletLayout) vm.push(Route.Player)
            else if (vm.destination != Destination.Stream) vm.destination = Destination.Video
        }
        seenArrivals = vm.stream.arrivals
    }

    // Renaming a real file needs the user's yes; Android shows its own question for that.
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onWriteResult(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(vm.writeRequest) {
        val request = vm.writeRequest ?: return@LaunchedEffect
        vm.writeRequestShown()
        vm.pickingFile = true
        writeLauncher.launch(IntentSenderRequest.Builder(request).build())
    }

    // The vault asks for the same fingerprint or PIN that unlocks the phone.
    val vaultLock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) vm.openVault() else vm.vaultAsked = false
    }
    LaunchedEffect(vm.vaultAsked) {
        if (!vm.vaultAsked) return@LaunchedEffect
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val ask = keyguard?.createConfirmDeviceCredentialIntent("Veyra vault", "Confirm it is you")
        if (ask == null) {
            vm.openVault()
            vm.showMessage("No screen lock is set, so only the knock protects the vault")
        } else {
            vm.pickingFile = true
            vaultLock.launch(ask)
        }
    }

    var splashDone by rememberSaveable { mutableStateOf(Motion.splash == SplashStyle.Off) }

    val liquid = vm.settings.backgroundStyle == BackgroundStyle.Liquid
    val playerVisible = vm.fullscreen || onPlayerPage ||
        (useTabletLayout && (vm.destination == Destination.Video || vm.destination == Destination.Stream)) ||
        vm.destination == Destination.Study
    val videoAmbient = vm.settings.ambientGlow && vm.player.current != null && !vm.player.audioOnly &&
        !vm.inPip && playerVisible
    val unifiedBackground = liquid || videoAmbient
    LaunchedEffect(videoAmbient) {
        if (!videoAmbient) LiquidState.offerAmbient(emptyList())
    }
    val background = when (vm.settings.backgroundStyle) {
        BackgroundStyle.Aurora -> Modifier.background(
            Brush.verticalGradient(listOf(VeyraColors.Bg, VeyraColors.Deep)),
        )
        BackgroundStyle.Liquid, BackgroundStyle.Plain, BackgroundStyle.Amoled -> Modifier.background(VeyraColors.Bg)
    }
    // Panels can only bend the liquid when the liquid is what lies behind them.
    val glass = resolveGlass(context, vm.settings.glassEffect).let {
        if (!unifiedBackground && it == GlassEffect.Full) GlassEffect.Light else it
    }
    // Search floats over the app, which goes out of focus behind it (Android 12 and newer).
    val blur by animateDpAsState(if (vm.searchOpen) 18.dp else 0.dp, label = "searchBlur")

    CompositionLocalProvider(LocalButtonRadius provides vm.settings.buttonRadius, LocalGlass provides glass) {
        Box(Modifier.fillMaxSize().then(background)) {
            Box(Modifier.fillMaxSize().then(if (blur > 0.dp) Modifier.blur(blur) else Modifier)) {
            // Full screen covers the background completely unless the video's colours are showing.
            if (unifiedBackground && !vm.inPip && (!vm.fullscreen || videoAmbient)) {
                LiquidBackground(
                    vm.settings.liquidPalette,
                    vm.settings.liquidSpeed,
                    Modifier.fillMaxSize(),
                    vm.settings.ambientStrength,
                    vm.settings.ambientSpread,
                )
            }
            if (vm.fullscreen || vm.inPip) {
                VideoPlayerBox(
                    vm = vm,
                    fullscreen = true,
                    onToggleFullscreen = { vm.fullscreen = false },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val safe = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                SwipeBackHost(
                    stack = vm.stack,
                    onBack = { vm.pop() },
                    gestureEnabled = !vm.playerLocked,
                    pageBackground = { route, moving ->
                        // A see-through player page would show the home page through it mid-swipe.
                        val clear = route == Route.Home || (route == Route.Player && !moving)
                        if (unifiedBackground && clear) Modifier else background
                    },
                    modifier = Modifier.fillMaxSize(),
                ) { route ->
                    when (route) {
                        Route.Home ->
                            if (useTabletLayout) {
                                TabletScreen(
                                    vm,
                                    actions,
                                    onToggleFullscreen = { vm.fullscreen = true },
                                    modifier = safe,
                                )
                            } else {
                                PhoneScreen(vm, actions, modifier = safe)
                            }
                        Route.Player -> VideoPlayerBox(
                            vm = vm,
                            fullscreen = false,
                            onToggleFullscreen = {},
                            modifier = Modifier.fillMaxSize(),
                            onBack = { vm.pop() },
                        )
                        is Route.Settings -> SettingsCategoryScreen(vm, route.category, safe)
                    }
                }
            }
            }

            if (!vm.inPip && !vm.fullscreen) {
                SearchOverlay(vm) { item, queue ->
                    vm.playVideo(item, queue)
                    vm.destination = Destination.Video
                    if (!useTabletLayout && vm.stack.last() != Route.Player) vm.push(Route.Player)
                }
            }

            // The full music player slides up over everything.
            AnimatedVisibility(
                visible = vm.nowPlayingOpen && !vm.inPip,
                enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 480f)) { it },
                exit = slideOutVertically(spring(dampingRatio = 0.94f, stiffness = 460f)) { it },
            ) {
                NowPlaying(vm)
            }

            if (!vm.inPip) {
                CastBar(
                    vm,
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .widthIn(max = 520.dp)
                        .padding(10.dp),
                )
            }

            if (!vm.inPip) {
                QuickPin(vm)
                PinEditor(vm)
            }

            DetailsDialog(vm)
            TagsDialog(vm)
            DeleteDialog(vm)
            AddLectureDialog(vm)
            PlaceDialog(vm)
            LabelsDialog(vm)
            MusicDialogs(vm)
            CastDialog(vm)

            // Short message pill, e.g. "Screenshot saved".
            AnimatedVisibility(
                visible = vm.message != null,
                enter = fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { it / 2 },
                exit = fadeOut(Motion.effects()),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 110.dp, start = 24.dp, end = 24.dp),
            ) {
                Text(
                    text = vm.message.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }

            VaultScreen(vm) { item, queue ->
                vm.playVideo(item, queue)
                if (useTabletLayout) vm.fullscreen = true
                else if (vm.stack.last() != Route.Player) vm.push(Route.Player)
            }
            GodConsole(vm)

            if (!splashDone) SplashOverlay { splashDone = true }
        }
    }
}

/** Hides the system bars when [immersive] and turns a phone the way the player wants. */
@Composable
private fun FullscreenEffect(immersive: Boolean, orientation: Int) {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(immersive, orientation) {
        val activity = context.findActivity()
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (immersive) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        activity?.requestedOrientation = orientation
        onDispose { }
    }
}
