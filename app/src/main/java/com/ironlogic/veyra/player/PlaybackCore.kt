package com.ironlogic.veyra.player

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ironlogic.veyra.data.AppSettings
import com.ironlogic.veyra.data.MusicStore
import com.ironlogic.veyra.data.NotesStore
import com.ironlogic.veyra.data.ProgressStore
import com.ironlogic.veyra.data.StudyStore
import com.ironlogic.veyra.data.WatchStats
import com.ironlogic.veyra.stream.StreamHub
import com.ironlogic.veyra.stream.StudySync
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The parts that must live as long as the process, not the screen: both players, the sleep timer
 * and the rules for pausing. This is what lets playback continue in the background.
 */
class PlaybackCore private constructor(context: Context) {
    val settings = AppSettings(context)
    val progress = ProgressStore(context)
    val stats = WatchStats(context)
    val notes = NotesStore(context)
    val musicStore = MusicStore(context)
    val study = StudyStore(context, settings.uid)

    val video = VeyraPlayer(context, progress, stats)
    val music = MusicPlayer(context, settings, musicStore)
    val stream = StreamHub(context, this)
    val studySync = StudySync(context, this)

    /** The player the notification and headset buttons control: whichever started last. */
    var active: ExoPlayer = video.exo
        private set
    var onActiveChanged: ((ExoPlayer) -> Unit)? = null

    /** A one-line notice for the screen, set by background events. */
    var notice by mutableStateOf<String?>(null)

    var sleepAtUptimeMs by mutableStateOf<Long?>(null)
        private set
    var sleepAfterCurrent by mutableStateOf(false)
        private set

    init {
        video.autoResume = settings.autoResume
        video.isHidden = { it.toString() in settings.vaultIds }
        video.setVolumeBoost(settings.volumeBoostDb)
        video.setAutoNext(settings.autoNext)

        watch(video.exo) { music.pause() }
        watch(music.exo) { video.pause() }
        watchMicrophone(context)

        MainScope().launch {
            var lastAt = SystemClock.elapsedRealtime()
            var lastFlushAt = lastAt
            while (true) {
                val busy = video.isPlaying || music.isPlaying
                // Loaded subtitles and song fades need finer steps than the normal clock.
                val fine = (video.isPlaying && video.externalSubtitles.isNotEmpty()) ||
                    (music.isPlaying && settings.fadeSec > 0)
                delay(if (fine) 100L else if (busy) 250L else 500L)
                video.tick()
                music.tick()
                val now = SystemClock.elapsedRealtime()
                if (music.isPlaying) stats.addListening((now - lastAt).coerceIn(0L, 1_000L))
                if (video.isPlaying) {
                    video.current?.takeIf { video.records(it.id) }?.let { playing -> study.lectureOf(playing.id) }
                        ?.let { stats.addStudy(it.subject, (now - lastAt).coerceIn(0L, 1_000L)) }
                }
                lastAt = now
                if (now - lastFlushAt > 10_000L) {
                    stats.flush()
                    lastFlushAt = now
                }
                checkSleep()
            }
        }
    }

    private fun watch(exo: ExoPlayer, pauseOther: () -> Unit) {
        exo.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) return
                pauseOther()
                if (active !== exo) {
                    active = exo
                    onActiveChanged?.invoke(exo)
                }
            }
        })
    }

    /** Pause while any app is recording: voice notes, voice search, games with voice chat. */
    private fun watchMicrophone(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        audio.registerAudioRecordingCallback(
            object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    if (!settings.pauseOnMic || configs.isNullOrEmpty()) return
                    if (video.isPlaying) video.pause()
                    if (music.isPlaying) music.pause()
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    fun startSleepTimer(minutes: Int) {
        sleepAfterCurrent = false
        sleepAtUptimeMs = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    fun sleepWhenCurrentEnds() {
        sleepAtUptimeMs = null
        sleepAfterCurrent = true
    }

    fun cancelSleep() {
        sleepAtUptimeMs = null
        sleepAfterCurrent = false
    }

    private fun checkSleep() {
        val at = sleepAtUptimeMs
        val timeUp = at != null && SystemClock.elapsedRealtime() >= at
        val exo = active
        val ended = sleepAfterCurrent && exo.duration > 0 && exo.currentPosition >= exo.duration - 700L
        if (timeUp || ended) {
            video.pause()
            music.pause()
            cancelSleep()
            notice = "Sleep timer: paused"
        }
    }

    companion object {
        @Volatile
        private var instance: PlaybackCore? = null

        fun get(context: Context): PlaybackCore =
            instance ?: synchronized(this) {
                instance ?: PlaybackCore(context.applicationContext).also { instance = it }
            }
    }
}
