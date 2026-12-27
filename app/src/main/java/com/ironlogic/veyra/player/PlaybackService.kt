package com.ironlogic.veyra.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ironlogic.veyra.MainActivity

/** Gives playback a media notification, lock-screen and headset controls, and keeps it alive. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val core = PlaybackCore.get(this)
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, core.active)
            .setSessionActivity(open)
            .build()
        core.onActiveChanged = { player -> session?.player = player }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        PlaybackCore.get(this).onActiveChanged = null
        session?.release()
        session = null
        super.onDestroy()
    }
}
