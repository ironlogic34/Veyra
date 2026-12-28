package com.ironlogic.veyra.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ironlogic.veyra.data.AppSettings
import com.ironlogic.veyra.data.MusicStore
import com.ironlogic.veyra.data.Track

/** A song in the queue. [uid] is unique even when the same song is queued twice. */
data class QueueEntry(val uid: Long, val track: Track)

/** One equalizer band as the device reports it. */
data class EqBand(val hz: Int, val level: Int)

/** The music side: its own queue, repeat, shuffle, speed, pitch and sound effects. */
class MusicPlayer(
    context: Context,
    private val settings: AppSettings,
    private val store: MusicStore,
) {
    val exo: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        setHandleAudioBecomingNoisy(true)
        setWakeMode(C.WAKE_MODE_NETWORK)
    }

    var queue by mutableStateOf<List<QueueEntry>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var current by mutableStateOf<Track?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var eqBands by mutableStateOf<List<EqBand>>(emptyList())
        private set
    var eqRange by mutableStateOf(-1500 to 1500)
        private set
    var eqPresets by mutableStateOf<List<String>>(emptyList())
        private set

    private var nextUid = 1L
    private var unshuffled: List<QueueEntry> = emptyList()
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null
    private var lastSaveAt = 0L

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                this@MusicPlayer.isPlaying = isPlaying
                if (!isPlaying) save()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                sync()
                val track = current ?: return
                if (exo.playWhenReady) store.recordPlay(track.id)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    error = null
                    sync()
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                releaseEffects()
                applyEffects()
            }

            override fun onPlayerError(e: PlaybackException) {
                error = e.localizedMessage ?: "This song could not be played"
                if (exo.hasNextMediaItem()) {
                    exo.seekToNextMediaItem()
                    exo.prepare()
                }
            }
        })
        applyRepeat()
        applySpeed()
        applySkipSilence()
    }

    // ---- starting playback -------------------------------------------------------------------

    fun play(list: List<Track>, start: Int) {
        if (list.isEmpty()) return
        val entries = list.map { entry(it) }
        unshuffled = entries
        var at = start.coerceIn(0, entries.lastIndex)
        var order = entries
        if (settings.musicShuffle) {
            val first = entries[at]
            order = listOf(first) + (entries - first).shuffled()
            at = 0
        }
        load(order, at, 0L)
        exo.playWhenReady = true
        applyEffects()
        current?.let { store.recordPlay(it.id) }
    }

    fun shufflePlay(list: List<Track>) {
        if (list.isEmpty()) return
        settings.musicShuffle = true
        play(list, list.indices.random())
    }

    /** Puts the last queue back, paused, after the app was closed. */
    fun restore(library: List<Track>) {
        if (queue.isNotEmpty()) return
        val byId = library.associateBy { it.id }
        val ids = store.sessionIds()
        val tracks = ids.mapNotNull { byId[it] }
        if (tracks.isEmpty()) return
        val wanted = ids.getOrNull(store.sessionIndex())
        val at = tracks.indexOfFirst { it.id == wanted }
        val entries = tracks.map { entry(it) }
        unshuffled = entries
        load(entries, at.coerceAtLeast(0), if (at >= 0) store.sessionPosition() else 0L)
    }

    private fun load(entries: List<QueueEntry>, at: Int, startMs: Long) {
        error = null
        queue = entries
        exo.setMediaItems(entries.map { mediaItemOf(it) }, at, startMs)
        exo.prepare()
        positionMs = startMs
        sync()
    }

    fun togglePlay() {
        if (current == null) return
        when {
            exo.playbackState == Player.STATE_ENDED -> {
                exo.seekTo(0, 0L)
                exo.play()
            }
            exo.isPlaying -> exo.pause()
            else -> {
                if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
                exo.play()
                applyEffects()
            }
        }
    }

    fun pause() {
        if (exo.playWhenReady) exo.pause()
    }

    fun seekTo(ms: Long) {
        exo.seekTo(ms.coerceAtLeast(0L))
        positionMs = ms.coerceAtLeast(0L)
    }

    fun next() {
        if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
    }

    fun previous() {
        if (exo.currentPosition > 3_000L || !exo.hasPreviousMediaItem()) seekTo(0L)
        else exo.seekToPreviousMediaItem()
    }

    fun jumpTo(position: Int) {
        if (position !in queue.indices) return
        exo.seekToDefaultPosition(position)
        exo.play()
    }

    /** Swiping the mini player away: stop and hide, but remember the queue for next time. */
    fun close() {
        save()
        exo.stop()
        exo.clearMediaItems()
        queue = emptyList()
        current = null
        positionMs = 0L
    }

    // ---- editing the queue --------------------------------------------------------------------

    fun playNext(track: Track) = insert(track, exo.currentMediaItemIndex + 1)

    fun addToQueue(track: Track) = insert(track, queue.size)

    private fun insert(track: Track, at: Int) {
        if (queue.isEmpty()) {
            play(listOf(track), 0)
            return
        }
        val e = entry(track)
        val position = at.coerceIn(0, queue.size)
        queue = queue.toMutableList().also { it.add(position, e) }
        unshuffled = unshuffled + e
        exo.addMediaItem(position, mediaItemOf(e))
        sync()
    }

    fun removeAt(position: Int) {
        val removed = queue.getOrNull(position) ?: return
        queue = queue.toMutableList().also { it.removeAt(position) }
        unshuffled = unshuffled - removed
        exo.removeMediaItem(position)
        sync()
        save()
    }

    /** A song file was deleted: drop every copy of it from the queue. */
    fun forget(trackId: Long) {
        while (true) {
            val at = queue.indexOfFirst { it.track.id == trackId }
            if (at < 0) return
            if (queue.size == 1) {
                close()
                save()
                return
            }
            removeAt(at)
        }
    }

    fun move(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        queue = queue.toMutableList().also { it.add(to, it.removeAt(from)) }
        exo.moveMediaItem(from, to)
        sync()
    }

    /** Shuffle reorders the visible queue around the song that is playing. */
    fun setShuffle(on: Boolean) {
        settings.musicShuffle = on
        val playing = queue.getOrNull(exo.currentMediaItemIndex) ?: return
        val order = if (on) {
            listOf(playing) + (queue - playing).shuffled()
        } else {
            unshuffled.filter { it in queue }
        }
        val at = order.indexOfFirst { it.uid == playing.uid }
        if (at < 0) return
        val here = exo.currentMediaItemIndex
        // Replace everything around the current song so it keeps playing without a gap.
        exo.removeMediaItems(here + 1, exo.mediaItemCount)
        exo.removeMediaItems(0, here)
        exo.addMediaItems(0, order.take(at).map { mediaItemOf(it) })
        exo.addMediaItems(order.drop(at + 1).map { mediaItemOf(it) })
        queue = order
        sync()
    }

    fun cycleRepeat() {
        settings.musicRepeat = (settings.musicRepeat + 1) % 3
        applyRepeat()
    }

    fun applyRepeat() {
        exo.repeatMode = when (settings.musicRepeat) {
            1 -> Player.REPEAT_MODE_ALL
            2 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // ---- sound ---------------------------------------------------------------------------------

    fun applySpeed() {
        exo.playbackParameters = PlaybackParameters(settings.musicSpeed, settings.musicPitch)
    }

    fun applySkipSilence() {
        exo.skipSilenceEnabled = settings.skipSilence
    }

    /** Creates the system equalizer and bass boost for this player and applies the saved levels. */
    fun applyEffects() {
        val session = exo.audioSessionId
        if (session == C.AUDIO_SESSION_ID_UNSET) return
        try {
            val eq = equalizer ?: Equalizer(0, session).also { equalizer = it }
            val saved = settings.eqBands.split(',').mapNotNull { it.toIntOrNull() }
            val count = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            eqRange = range[0].toInt() to range[1].toInt()
            eqPresets = (0 until eq.numberOfPresets.toInt()).map { eq.getPresetName(it.toShort()) }
            if (saved.size == count) {
                saved.forEachIndexed { i, level -> eq.setBandLevel(i.toShort(), level.toShort()) }
            }
            eqBands = (0 until count).map {
                EqBand(eq.getCenterFreq(it.toShort()) / 1000, eq.getBandLevel(it.toShort()).toInt())
            }
            eq.enabled = settings.eqEnabled
        } catch (_: Exception) {
            // Some phones do not offer an equalizer to apps.
        }
        try {
            val boost = bass ?: BassBoost(0, session).also { bass = it }
            boost.setStrength(settings.bassBoost.toShort())
            boost.enabled = settings.bassBoost > 0
        } catch (_: Exception) {
            // Bass boost is optional.
        }
    }

    fun setEqBand(band: Int, level: Int) {
        val levels = eqBands.map { it.level }.toMutableList()
        if (band !in levels.indices) return
        levels[band] = level
        settings.eqBands = levels.joinToString(",")
        applyEffects()
    }

    fun useEqPreset(preset: Int) {
        val eq = equalizer ?: return
        try {
            eq.usePreset(preset.toShort())
            settings.eqBands = (0 until eq.numberOfBands.toInt())
                .joinToString(",") { eq.getBandLevel(it.toShort()).toString() }
        } catch (_: Exception) {
            return
        }
        applyEffects()
    }

    private fun releaseEffects() {
        equalizer?.release()
        equalizer = null
        bass?.release()
        bass = null
    }

    // ---- housekeeping ----------------------------------------------------------------------------

    fun tick() {
        if (queue.isEmpty()) return
        positionMs = exo.currentPosition
        if (exo.duration > 0) durationMs = exo.duration

        val fade = settings.fadeSec * 1000f
        exo.volume = if (fade > 0f && durationMs > fade * 2) {
            minOf(1f, positionMs / fade, (durationMs - positionMs) / fade).coerceIn(0f, 1f)
        } else {
            1f
        }

        if (isPlaying && SystemClock.elapsedRealtime() - lastSaveAt > 5_000L) save()
    }

    fun save() {
        if (queue.isEmpty()) return
        lastSaveAt = SystemClock.elapsedRealtime()
        store.saveSession(queue.map { it.track.id }, exo.currentMediaItemIndex, exo.currentPosition)
    }

    /** Shows a new title/artist at once after the user edits them. */
    fun updateTrack(track: Track) {
        queue = queue.map { if (it.track.id == track.id) it.copy(track = track) else it }
        unshuffled = unshuffled.map { if (it.track.id == track.id) it.copy(track = track) else it }
        sync()
    }

    private fun sync() {
        val uid = exo.currentMediaItem?.mediaId?.toLongOrNull()
        val entry = queue.firstOrNull { it.uid == uid }
        index = exo.currentMediaItemIndex
        if (entry?.track != current) {
            current = entry?.track
            positionMs = exo.currentPosition
        }
        durationMs = if (exo.duration > 0) exo.duration else current?.durationMs ?: 0L
    }

    private fun entry(track: Track) = QueueEntry(nextUid++, track)

    private fun mediaItemOf(e: QueueEntry): MediaItem =
        MediaItem.Builder()
            .setUri(e.track.uri)
            .setMediaId(e.uid.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(e.track.title)
                    .setArtist(e.track.artist)
                    .setAlbumTitle(e.track.album)
                    .build(),
            )
            .build()
}
