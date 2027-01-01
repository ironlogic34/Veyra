package com.ironlogic.veyra.player

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.ironlogic.veyra.data.HeatStore
import com.ironlogic.veyra.data.ProgressStore
import com.ironlogic.veyra.util.Heat
import com.ironlogic.veyra.data.SubtitleStore
import com.ironlogic.veyra.data.TrackOption
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.data.WatchStats
import com.ironlogic.veyra.util.ResumeLogic
import com.ironlogic.veyra.util.TimedLine
import com.ironlogic.veyra.util.TimedText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val app = context.applicationContext
    private val subs = SubtitleStore(app)
    private val heatStore = HeatStore(app)

    /** Ghost mode: what you watch leaves no history, statistics or heat. */
    var ghost by mutableStateOf(false)
        private set
    /** Videos watched (partly) as a ghost; they stay unrecorded until played again normally. */
    private val unrecorded = HashSet<Long>()
    /** Videos that never leave a trace (the vault). */
    var isHidden: (Long) -> Boolean = { false }

    /** How often each part of the current video has been played. */
    var heat by mutableStateOf(IntArray(Heat.BUCKETS))
        private set
    private var heatId: Long? = null
    private var heatBucket = -1
    private var heatDirty = false

    fun records(id: Long): Boolean = !ghost && id !in unrecorded && !isHidden(id)

    fun switchGhost(on: Boolean) {
        if (on) {
            saveProgress() // what was watched before still counts
            current?.let { unrecorded.add(it.id) }
        }
        ghost = on
    }

    private fun began(id: Long) {
        if (ghost) unrecorded.add(id) else unrecorded.remove(id)
    }

    private fun loadHeat(id: Long) {
        if (heatId == id) return
        saveHeat()
        heatId = id
        heatBucket = -1
        heat = heatStore.load(id)
    }

    private fun saveHeat() {
        val id = heatId ?: return
        if (heatDirty) heatStore.save(id, heat)
        heatDirty = false
    }

    private fun countHeat(id: Long) {
        loadHeat(id)
        val bucket = Heat.bucket(exo.currentPosition, exo.duration)
        if (bucket < 0 || bucket == heatBucket) return
        heatBucket = bucket
        heat = heat.copyOf().also { it[bucket]++ }
        heatDirty = true
    }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val exo: ExoPlayer = ExoPlayer.Builder(app).build().apply {
        // Audio focus pauses us for calls and other apps; "noisy" means headphones were unplugged.
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        setHandleAudioBecomingNoisy(true)
        setWakeMode(C.WAKE_MODE_NETWORK)
    }

    /** Lines of a subtitle file the user loaded; empty = none. Delay only applies to these. */
    var externalSubtitles by mutableStateOf<List<TimedLine>>(emptyList())
        private set
    var subtitleDelayMs by mutableLongStateOf(0L)
        private set
    /** True while a streamed video is trying to get its connection back. */
    var reconnecting by mutableStateOf(false)
        private set
    private var lastRetryAt = 0L
    /** Built-in subtitles were switched off only because a file is showing. */
    private var textOffForFile = false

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

    /**
     * Whether the video on screen is taller than wide; null until the first one is known. It is
     * decided once per video, so repeating or buffering can never turn the screen back and forth.
     */
    var tallVideo by mutableStateOf<Boolean?>(null)
        private set
    private var shapedId: Long? = null

    var autoResume: Boolean = true

    /** The user turned the picture off and only listens. */
    var audioOnly by mutableStateOf(false)
        private set
    /** The picture is off just because nobody can see it (app hidden or screen off). */
    private var pictureHidden = false

    var muted by mutableStateOf(false)
        private set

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
                if (playbackState == Player.STATE_READY) {
                    if (exo.duration > 0) durationMs = exo.duration
                    error = null
                    reconnecting = false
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
                    if (old != null && records(old.id)) progress.save(old.id, oldPosition.positionMs, old.durationMs)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val item = queue.firstOrNull { it.id.toString() == mediaItem?.mediaId } ?: return
                if (current?.id != item.id) {
                    loadSubtitles(item)
                    began(item.id)
                    loadHeat(item.id)
                }
                current = item
                durationMs = if (exo.duration > 0) exo.duration else item.durationMs
                // A fresh playlist already starts at the right position; Next/Previous/auto-advance
                // need to jump to the saved position themselves.
                // Repeating must start from the beginning, not from the saved position.
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                    reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && autoResume
                ) {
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

            override fun onRenderedFirstFrame() {
                val id = current?.id ?: return
                val size = exo.videoSize
                if (id == shapedId || size.width <= 0 || size.height <= 0) return
                tallVideo = size.height > size.width * size.pixelWidthHeightRatio
                shapedId = id
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                enhancer?.release()
                enhancer = null
                applyBoost()
            }

            override fun onPlayerError(e: PlaybackException) {
                if (current?.uri?.scheme == "http") {
                    reconnecting = true
                    error = "Connection lost. Reconnecting..."
                } else {
                    error = e.localizedMessage ?: "This video could not be played"
                }
            }
        })
    }

    private fun mediaItemOf(v: VideoItem): MediaItem =
        MediaItem.Builder()
            .setUri(v.uri)
            .setMediaId(v.id.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(v.title).build())
            .build()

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
        reconnecting = false
        exo.setMediaItems(queue.map { mediaItemOf(it) }, index, start)
        exo.prepare()
        exo.playWhenReady = true
        current = queue[index]
        began(queue[index].id)
        loadHeat(queue[index].id)
        heatBucket = -1
        loadSubtitles(queue[index])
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

    /** Stop: back to the start and stay there. */
    fun stop() {
        exo.pause()
        seekTo(0L)
        saveProgress()
    }

    /** When off, playback stops at the end of each video instead of moving to the next. */
    fun setAutoNext(on: Boolean) {
        exo.pauseAtEndOfMediaItems = !on
    }

    fun seekTo(ms: Long) {
        // Going back counts as playing that part again.
        if (ms < exo.currentPosition) heatBucket = -1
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

    // ---- picture and sound ----------------------------------------------------------------------

    fun switchAudioOnly(on: Boolean) {
        audioOnly = on
        applyPicture()
    }

    fun setPictureHidden(hidden: Boolean) {
        if (pictureHidden == hidden) return
        pictureHidden = hidden
        applyPicture()
    }

    /** With the video track switched off the picture is not decoded at all, which saves battery. */
    private fun applyPicture() {
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly || pictureHidden)
            .build()
    }

    fun toggleMute() {
        muted = !muted
        exo.volume = if (muted) 0f else 1f
    }

    /** The name, date or tags of a video were edited: keep the queue and the screen in step. */
    fun updateItem(item: VideoItem) {
        val index = queue.indexOfFirst { it.id == item.id }
        if (index >= 0) {
            val renamed = queue[index].title != item.title
            queue = queue.toMutableList().also { it[index] = item }
            // Only the name is part of what the player holds; other edits must not disturb it.
            if (renamed && index < exo.mediaItemCount) exo.replaceMediaItem(index, mediaItemOf(item))
        }
        if (current?.id == item.id) current = item
    }

    /** A file was deleted: take it out of the queue, or stop if it is the one on screen. */
    fun forget(id: Long) {
        val index = queue.indexOfFirst { it.id == id }
        if (current?.id == id) {
            current = null
            queue = emptyList()
            exo.stop()
            exo.clearMediaItems()
            externalSubtitles = emptyList()
            positionMs = 0L
            durationMs = 0L
            error = null
        } else if (index >= 0) {
            if (index < exo.mediaItemCount) exo.removeMediaItem(index)
            queue = queue.filter { it.id != id }
        }
    }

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

    // ---- subtitle files and delay ------------------------------------------------------------

    /** Loads a .srt or .vtt file for the current video and remembers it. */
    fun loadSubtitleFile(uri: Uri, onResult: (Boolean) -> Unit) {
        val item = current ?: return
        io.launch {
            val lines = readSubtitles(uri)
            if (current?.id != item.id) return@launch
            if (lines.isEmpty()) {
                onResult(false)
            } else {
                subs.setUri(item.id, uri.toString())
                showExternal(lines)
                onResult(true)
            }
        }
    }

    fun removeSubtitleFile() {
        val item = current ?: return
        subs.setUri(item.id, "")
        externalSubtitles = emptyList()
        restoreBuiltInSubtitles()
    }

    fun setSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms.coerceIn(-60_000L, 60_000L)
        current?.let { subs.setDelayMs(it.id, subtitleDelayMs) }
    }

    /** The loaded subtitle text for this moment, or null. */
    fun subtitleAt(position: Long): String? {
        val index = TimedText.indexAt(externalSubtitles, position - subtitleDelayMs)
        return externalSubtitles.getOrNull(index)?.text
    }

    private fun loadSubtitles(item: VideoItem) {
        externalSubtitles = emptyList()
        restoreBuiltInSubtitles()
        subtitleDelayMs = subs.delayMs(item.id)
        val saved = subs.uri(item.id)
        val uri = when {
            saved == null -> item.subtitleUri // never chosen: use the file found next to it
            saved.isEmpty() -> null // the user removed it
            else -> Uri.parse(saved)
        } ?: return
        io.launch {
            val lines = readSubtitles(uri)
            if (current?.id == item.id && lines.isNotEmpty()) showExternal(lines)
        }
    }

    private fun showExternal(lines: List<TimedLine>) {
        externalSubtitles = lines
        turnSubtitlesOff() // avoid two sets of subtitles on top of each other
        textOffForFile = true
    }

    private fun restoreBuiltInSubtitles() {
        if (!textOffForFile) return
        textOffForFile = false
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    private suspend fun readSubtitles(uri: Uri): List<TimedLine> = withContext(Dispatchers.IO) {
        try {
            app.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > 4_000_000) emptyList()
                else TimedText.parseSubtitles(TimedText.decode(bytes))
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---- housekeeping -----------------------------------------------------------------------

    fun tick() {
        val now = SystemClock.elapsedRealtime()
        positionMs = exo.currentPosition
        bufferedMs = exo.bufferedPosition
        if (exo.duration > 0) durationMs = exo.duration
        if (exo.isPlaying) {
            val passed = (now - lastTickAt).coerceIn(0L, 1_000L)
            val item = current
            if (item != null && records(item.id)) {
                if (audioOnly) stats.addListening(passed) else stats.add(passed)
                countHeat(item.id)
            }
            if (now - lastSaveAt > 5_000L) saveProgress()
            val a = loopA
            val b = loopB
            if (a != null && b != null && exo.currentPosition >= b) seekTo(a)
        }
        lastTickAt = now
        if (reconnecting && now - lastRetryAt > 3_000L && exo.playbackState == Player.STATE_IDLE) {
            lastRetryAt = now
            exo.prepare() // keeps the position it had when the connection dropped
        }
    }

    fun saveProgress() {
        val item = current
        if (item != null && exo.currentMediaItem != null && records(item.id)) {
            val dur = if (exo.duration > 0) exo.duration else item.durationMs
            progress.save(item.id, exo.currentPosition, dur)
        }
        stats.flush()
        saveHeat()
        lastSaveAt = SystemClock.elapsedRealtime()
    }

    fun release() {
        saveProgress()
        enhancer?.release()
        enhancer = null
        exo.release()
    }
}
