package com.ironlogic.veyra

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.ironlogic.veyra.ui.VeyraApp
import com.ironlogic.veyra.ui.screens.enterPip
import com.ironlogic.veyra.ui.theme.VeyraTheme

class MainActivity : ComponentActivity() {

    private val vm: VeyraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Only handle the launch intent on a fresh start, not after rotation / process restore.
        if (savedInstanceState == null) handleIntent(intent)
        // Create the ViewModel before the first frame: it hands the theme its saved colours.
        val model = vm
        setContent {
            VeyraTheme {
                VeyraApp(model)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Home button while a video plays: shrink to a small window if the user asked for that. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.settings.autoPip && vm.player.isPlaying && !vm.pickingFile && !vm.vaultOpen) enterPip(this, vm.player)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        vm.inPip = isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        vm.pickingFile = false
    }

    override fun onStart() {
        super.onStart()
        vm.onAppStarted()
    }

    override fun onStop() {
        super.onStop()
        vm.onAppStopped()
    }

    /** "Open with Veyra" from a file manager or another app. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { vm.openUri(it) }
        }
    }
}
