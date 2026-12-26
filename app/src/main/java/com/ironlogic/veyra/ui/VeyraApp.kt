package com.ironlogic.veyra.ui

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

    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openUri(uri)
    }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(permission)
    }
    LaunchedEffect(granted) {
        if (granted) vm.loadLibrary()
    }

    val actions = LibraryActions(
        granted = granted,
        requestPermission = { permissionLauncher.launch(permission) },
        openFile = { openLauncher.launch(arrayOf("video/*")) },
    )

    // Fullscreen (tablet), the phone's player page and picture-in-picture all hide the system bars.
    val onPlayerPage = vm.stack.last() == Route.Player
    val immersive = vm.fullscreen || onPlayerPage || vm.inPip
    FullscreenEffect(immersive = immersive, rotateToLandscape = immersive && !bigScreen && !vm.inPip)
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

    var splashDone by rememberSaveable { mutableStateOf(Motion.splash == SplashStyle.Off) }

    val background = when (vm.settings.backgroundStyle) {
        BackgroundStyle.Aurora -> Modifier.background(
            Brush.verticalGradient(listOf(VeyraColors.Bg, VeyraColors.Deep)),
        )
        BackgroundStyle.Plain, BackgroundStyle.Amoled -> Modifier.background(VeyraColors.Bg)
    }

    CompositionLocalProvider(LocalButtonRadius provides vm.settings.buttonRadius) {
        Box(Modifier.fillMaxSize().then(background)) {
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
                    pageBackground = background,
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

            DetailsDialog(vm)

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

            if (!splashDone) SplashOverlay { splashDone = true }
        }
    }
}

/** Hides the system bars when [immersive]; on phones the player also turns to landscape. */
@Composable
private fun FullscreenEffect(immersive: Boolean, rotateToLandscape: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(immersive, rotateToLandscape) {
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
        activity?.requestedOrientation = if (rotateToLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { }
    }
}
