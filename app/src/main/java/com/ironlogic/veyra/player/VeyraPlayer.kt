package com.ironlogic.veyra.player

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.ironlogic.veyra.data.ProgressStore
import com.ironlogic.veyra.data.TrackOption
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.data.WatchStats
import com.ironlogic.veyra.util.ResumeLogic
import java.util.Locale

/**
 * Wraps ExoPlayer and exposes Compose-observable state.
 * Call [tick] regularly (the ViewModel does, every 250 ms) to refresh position and stats.
 * All calls must be made on the main thread.
 */
class VeyraPlayer(
    context: Context,
    private val progress: ProgressStore,
    private val stats: WatchStats,
) {
    val exo: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    var current by mutableStateOf<VideoItem?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** The current playback queue (normally the folder the video was started from). */
    var queue by mutableStateOf<List<VideoItem>>(emptyList())
        private set

    /** Playback speed chosen in the menu (1.0 = normal). */
    var speed by mutableFloatStateOf(1f)
        private set

    /** True while the long-press 2x boost is active (the menu speed is restored afterwards). */
    var boosting by mutableStateOf(false)
        private set

    var audioTracks by mutableStateOf<List<TrackOption>>(emptyList())
        private set
    var subtitleTracks by mutableStateOf<List<TrackOption>>(emptyList())
        private set

    /** Repeat the current video forever (the spec's "Repeat" switch). */
    var repeatOne by mutableStateOf(false)
        private set

    /** A-B loop: when both are set, playback jumps back to A every time it reaches B. */
    var loopA by mutableStateOf<Long?>(null)
        private set
    var loopB by mutableStateOf<Long?>(null)
        private set

    /** Size of the picture being shown, in pixels (0 until the first frame is known). */
    var videoWidth by mutableIntStateOf(0)
        private set
    var videoHeight by mutableIntStateOf(0)
        private set

    var autoResume: Boolean = true

    private var boostDb = 0
    private var enhancer: LoudnessEnhancer? = null
    private var lastTickAt = SystemClock.elapsedRealtime()
    private var lastSaveAt = 0L

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                this@VeyraPlayer.isPlaying = isPlaying
                if (!isPlaying) saveProgress()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && exo.duration > 0) {
                    durationMs = exo.duration
                }
                if (playbackState == Player.STATE_ENDED) saveProgress()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                // Moving to another video: remember where we left the previous one.
                if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
                    val oldId = oldPosition.mediaItem?.mediaId?.toLongOrNull()
                    val old = queue.firstOrNull { it.id == oldId }
                    if (old != null) progress.save(old.id, oldPosition.positionMs, old.durationMs)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val item = queue.firstOrNull { it.id.toString() == mediaItem?.mediaId } ?: return
                current = item
                durationMs = if (exo.duration > 0) exo.duration else item.durationMs
                // A fresh playlist already starts at the right position; Next/Previous/auto-advance
                // need to jump to the saved position themselves.
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && autoResume) {
                    val resume = ResumeLogic.resumePosition(progress.position(item.id), item.durationMs)
                    if (resume > 0L) exo.seekTo(resume)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTracks(tracks)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                // Account for non-square pixels so "Original" shows the right shape.
                videoWidth = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                videoHeight = videoSize.height
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                enhancer?.release()
                enhancer = null
                applyBoost()
            }

            override fun onPlayerError(e: PlaybackException) {
                error = e.localizedMessage ?: "This video could not be played"
            }
        })
    }

    private fun mediaItemOf(v: VideoItem): MediaItem =
        MediaItem.Builder().setUri(v.uri).setMediaId(v.id.toString()).build()

    /** Start [item], with [list] as the queue so Next/Previous move through the folder. */
    fun play(item: VideoItem, list: List<VideoItem>) {
        saveProgress()
        error = null
        queue = list.ifEmpty { listOf(item) }
        val index = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val start = if (autoResume) {
            ResumeLogic.resumePosition(progress.position(item.id), item.durationMs)
        } else {
            0L
        }
        exo.setMediaItems(queue.map { mediaItemOf(it) }, index, start)
        exo.prepare()
        exo.playWhenReady = true
        current = queue[index]
        durationMs = item.durationMs
        positionMs = start
        loopA = null
        loopB = null
    }

    /** Jump to the [index]th video of the queue (the Queue panel). */
    fun playQueueIndex(index: Int) {
        if (index !in queue.indices) return
        exo.seekToDefaultPosition(index)
        exo.play()
    }

    /** Put [item] right after the video that is playing now. Starts it if nothing is playing. */
    fun playNext(item: VideoItem) {
        if (current == null) {
            play(item, listOf(item))
            return
        }
        val existing = queue.indexOfFirst { it.id == item.id }
        if (existing == exo.currentMediaItemIndex) return // already playing
        if (existing >= 0) {
            exo.removeMediaItem(existing)
            queue = queue.toMutableList().also { it.removeAt(existing) }
        }
        val at = (exo.currentMediaItemIndex + 1).coerceIn(0, queue.size)
        exo.addMediaItem(at, mediaItemOf(item))
        queue = queue.toMutableList().also { it.add(at, item) }
    }

    fun togglePlay() {
        if (current == null) return
        when {
            exo.playbackState == Player.STATE_ENDED -> {
                exo.seekTo(0)
                exo.play()
            }
            exo.isPlaying -> exo.pause()
            else -> exo.play()
        }
    }

    fun pause() {
        exo.pause()
        saveProgress()
    }

    fun seekTo(ms: Long) {
        exo.seekTo(ms.coerceAtLeast(0L))
        positionMs = ms.coerceAtLeast(0L)
    }

    fun seekBy(deltaMs: Long) {
        val limit = if (durationMs > 0) durationMs else Long.MAX_VALUE
        seekTo((exo.currentPosition + deltaMs).coerceIn(0L, limit))
    }

    fun next() {
        if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
    }

    fun previous() {
        // Like most players: if we're past the first seconds, restart; otherwise go back.
        if (exo.currentPosition > 3_000L || !exo.hasPreviousMediaItem()) {
            seekTo(0L)
        } else {
            exo.seekToPreviousMediaItem()
        }
    }

    val hasNext: Boolean get() = exo.hasNextMediaItem()
    val hasPrevious: Boolean get() = exo.hasPreviousMediaItem()

    // ---- speed ------------------------------------------------------------------------------

    fun changeSpeed(value: Float) {
        speed = value
        if (!boosting) exo.setPlaybackSpeed(value)
    }

    /** Long-press boost: 2x while held, then back to the chosen speed. */
    fun setBoost(on: Boolean) {
        if (boosting == on) return
        boosting = on
        exo.setPlaybackSpeed(if (on) 2f else speed)
    }

    // ---- repeat, A-B loop, volume boost -----------------------------------------------------

    fun setRepeat(on: Boolean) {
        repeatOne = on
        exo.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    /** Each press moves on: set A, then set B (starts the loop), then clear the loop. */
    fun cycleLoop() {
        val now = exo.currentPosition
        val a = loopA
        val b = loopB
        when {
            a == null -> loopA = now
            b == null -> if (now > a + 500L) loopB = now // B must be after A
            else -> {
                loopA = null
                loopB = null
            }
        }
    }

    /** Extra loudness in dB using the system loudness effect (0 turns it off). */
    fun setVolumeBoost(db: Int) {
        boostDb = db.coerceIn(0, 15)
        applyBoost()
    }

    private fun applyBoost() {
        try {
            val sessionId = exo.audioSessionId
            if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
            val effect = enhancer ?: LoudnessEnhancer(sessionId).also { enhancer = it }
            effect.setTargetGain(boostDb * 100) // millibels
            effect.enabled = boostDb > 0
        } catch (_: Exception) {
            // Some devices refuse audio effects; playback simply stays at normal loudness.
        }
    }

    // ---- audio / subtitle tracks ------------------------------------------------------------

    private fun refreshTracks(tracks: Tracks) {
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            val isAudio = group.type == C.TRACK_TYPE_AUDIO
            val isText = group.type == C.TRACK_TYPE_TEXT
            if (!isAudio && !isText) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                val target = if (isAudio) audio else text
                val language = format.language
                    ?.takeIf { it != "und" }
                    ?.let { Locale.forLanguageTag(it).displayLanguage }
                    ?.takeIf { it.isNotBlank() }
                val label = format.label ?: language
                    ?: (if (isAudio) "Audio " else "Subtitle ") + (target.size + 1)
                target += TrackOption(
                    isAudio = isAudio,
                    groupIndex = groupIndex,
                    trackIndex = trackIndex,
                    label = label,
                    selected = group.isTrackSelected(trackIndex),
                )
            }
        }
        audioTracks = audio
        subtitleTracks = text
    }

    fun selectTrack(option: TrackOption) {
        val group = exo.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val type = if (option.isAudio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun turnSubtitlesOff() {
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    // ---- housekeeping -----------------------------------------------------------------------

    fun tick() {
        val now = SystemClock.elapsedRealtime()
        positionMs = exo.currentPosition
        bufferedMs = exo.bufferedPosition
        if (exo.duration > 0) durationMs = exo.duration
        if (exo.isPlaying) {
            stats.add((now - lastTickAt).coerceIn(0L, 1_000L))
            if (now - lastSaveAt > 5_000L) saveProgress()
            val a = loopA
            val b = loopB
            if (a != null && b != null && exo.currentPosition >= b) seekTo(a)
        }
        lastTickAt = now
    }

    fun saveProgress() {
        val item = current
        if (item != null && exo.currentMediaItem != null) {
            val dur = if (exo.duration > 0) exo.duration else item.durationMs
            progress.save(item.id, exo.currentPosition, dur)
        }
        stats.flush()
        lastSaveAt = SystemClock.elapsedRealtime()
    }

    fun release() {
        saveProgress()
        enhancer?.release()
        enhancer = null
        exo.release()
    }
}
