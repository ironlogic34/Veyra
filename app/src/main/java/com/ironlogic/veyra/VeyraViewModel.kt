package com.ironlogic.veyra

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ironlogic.veyra.data.AppSettings
import com.ironlogic.veyra.data.Comment
import com.ironlogic.veyra.data.DayWatch
import com.ironlogic.veyra.data.LibraryLoader
import com.ironlogic.veyra.data.NotesStore
import com.ironlogic.veyra.data.ProgressStore
import com.ironlogic.veyra.data.SwipeAction
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.data.WatchStats
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.player.VeyraPlayer
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.nav.SettingsCategory
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.FolderPath
import com.ironlogic.veyra.util.ResumeLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Holds everything the screens need. The player lives here so it survives rotation. */
class VeyraViewModel(app: Application) : AndroidViewModel(app) {

    /** Every user setting. Reading one in a composable keeps the UI in sync with it. */
    val settings = AppSettings(app)

    private val progress = ProgressStore(app)
    private val stats = WatchStats(app)
    private val notes = NotesStore(app)

    val player = VeyraPlayer(app, progress, stats)

    // ---- navigation -------------------------------------------------------------------------
    var destination by mutableStateOf(Destination.Video)

    /** Tablet: the embedded player is expanded to the whole screen. */
    var fullscreen by mutableStateOf(false)

    /** Player "lock controls" mode: every touch on the video is ignored except the unlock button. */
    var playerLocked by mutableStateOf(false)

    /** True while the app is shown in the small picture-in-picture window. */
    var inPip by mutableStateOf(false)

    /** Set when a file is opened from outside, so the phone layout can show the player page. */
    var pendingOpen by mutableStateOf(false)

    /** Page stack. Index 0 is always Home. */
    var stack by mutableStateOf<List<Route>>(listOf(Route.Home))
        private set

    /** Tablet: which Settings category is open in the right-hand column. */
    var settingsCategory by mutableStateOf(SettingsCategory.Appearance)

    fun push(route: Route) {
        if (stack.last() != route) stack = stack + route
    }

    /** Back one page. Leaving the player page pauses the video and saves the position. */
    fun pop() {
        if (stack.size <= 1) return
        if (stack.last() == Route.Player) player.pause()
        stack = stack.dropLast(1)
    }

    // ---- small message pill (e.g. "Screenshot saved") ---------------------------------------
    var message by mutableStateOf<String?>(null)
        private set
    private var messageToken = 0

    fun showMessage(text: String) {
        message = text
        val token = ++messageToken
        viewModelScope.launch {
            delay(2200)
            if (token == messageToken) message = null
        }
    }

    // ---- library ----------------------------------------------------------------------------
    var videos by mutableStateOf<List<VideoItem>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set

    /** Tablet: first-level folder selected in the Folder column (null = first one). */
    var selectedTop by mutableStateOf<String?>(null)
    /** Tablet: sub-folder chip selected in the Sub Folder panel (null = all). */
    var selectedSub by mutableStateOf<String?>(null)
    /** Phone: full folder path chip (null = all). */
    var phoneFolder by mutableStateOf<String?>(null)

    var continueList by mutableStateOf<List<VideoItem>>(emptyList())
        private set
    var week by mutableStateOf<List<DayWatch>>(stats.last7())
        private set

    /** The video whose Details dialog is open (null = none). */
    var detailsItem by mutableStateOf<VideoItem?>(null)

    // ---- notes for the current video --------------------------------------------------------
    var description by mutableStateOf("")
        private set
    var comments by mutableStateOf<List<Comment>>(emptyList())
        private set

    // ---- sleep timer ------------------------------------------------------------------------
    /** Uptime (ms) at which playback will pause, or null when no timer is running. */
    var sleepAtUptimeMs by mutableStateOf<Long?>(null)
        private set
    /** Pause when the current video ends. */
    var sleepAfterVideo by mutableStateOf(false)
        private set

    fun startSleepTimer(minutes: Int) {
        sleepAfterVideo = false
        sleepAtUptimeMs = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    fun sleepWhenVideoEnds() {
        sleepAtUptimeMs = null
        sleepAfterVideo = true
    }

    fun cancelSleep() {
        sleepAtUptimeMs = null
        sleepAfterVideo = false
    }

    // ---- setting shortcuts used by several screens -----------------------------------------
    val aspectMode: AspectMode get() = settings.aspectMode
    val invertColors: Boolean get() = settings.invertColors
    val autoResume: Boolean get() = settings.autoResume
    val profileName: String get() = settings.profileName

    init {
        // The colour and motion systems read the settings directly, so they stay live.
        VeyraColors.settings = settings
        Motion.settings = settings

        player.autoResume = settings.autoResume
        player.setVolumeBoost(settings.volumeBoostDb)

        viewModelScope.launch {
            var n = 0
            while (true) {
                delay(250)
                player.tick()
                checkSleep()
                n++
                if (n % 20 == 0) {
                    week = stats.last7()
                    refreshContinue()
                }
            }
        }
    }

    private fun checkSleep() {
        val at = sleepAtUptimeMs
        if (at != null && SystemClock.elapsedRealtime() >= at) {
            player.pause()
            cancelSleep()
            showMessage("Sleep timer: paused")
        }
        if (sleepAfterVideo && player.durationMs > 0 && player.positionMs >= player.durationMs - 600L) {
            player.pause()
            cancelSleep()
            showMessage("Sleep timer: paused")
        }
    }

    fun loadLibrary() {
        viewModelScope.launch {
            loading = true
            val found = withContext(Dispatchers.IO) { LibraryLoader.load(getApplication()) }
            videos = found
            loading = false
            refreshContinue()
        }
    }

    /** A file opened from the picker or from another app ("Open with Veyra"). */
    fun openUri(uri: Uri) {
        val item = LibraryLoader.fromUri(getApplication(), uri)
        playVideo(item, listOf(item))
        pendingOpen = true
    }

    fun playVideo(item: VideoItem, queue: List<VideoItem>) {
        player.play(item, queue)
        player.changeSpeed(settings.defaultSpeed)
        playerLocked = false
        loadNotes()
        refreshContinue()
    }

    fun refreshContinue() {
        val byId = videos.associateBy { it.id }
        continueList = progress.continueWatching().mapNotNull { byId[it] }.take(10)
    }

    fun progressOf(item: VideoItem): Float {
        val dur = progress.duration(item.id).takeIf { it > 0 } ?: item.durationMs
        return ResumeLogic.fraction(progress.position(item.id), dur)
    }

    /** True when the video is (almost) fully watched. */
    fun isWatched(item: VideoItem): Boolean = progressOf(item) >= 0.95f

    /** Videos in the same folder as [item], for the related-videos drawer. */
    fun relatedTo(item: VideoItem?): List<VideoItem> =
        if (item == null) emptyList() else videos.filter { it.folder == item.folder && it.id != item.id }

    /** The videos the tablet's Sub Folder panel should list. */
    fun tabletVideos(): List<VideoItem> {
        val top = selectedTop ?: return emptyList()
        val sub = selectedSub
        return videos.filter {
            FolderPath.top(it.folder) == top && (sub == null || FolderPath.sub(it.folder) == sub)
        }
    }

    fun phoneVideos(): List<VideoItem> =
        phoneFolder?.let { f -> videos.filter { it.folder == f } } ?: videos

    // ---- per-video actions (swipe actions and the 3-dot menu) -------------------------------
    fun runAction(action: SwipeAction, item: VideoItem) {
        when (action) {
            SwipeAction.None -> Unit
            SwipeAction.PlayNext -> {
                player.playNext(item)
                showMessage("Playing next: ${item.title}")
            }
            SwipeAction.ToggleWatched -> toggleWatched(item)
            SwipeAction.Details -> detailsItem = item
        }
    }

    fun toggleWatched(item: VideoItem) {
        val dur = progress.duration(item.id).takeIf { it > 0 } ?: item.durationMs
        if (isWatched(item) || dur <= 0L) {
            progress.save(item.id, 0L, dur)
            showMessage("Marked as not watched")
        } else {
            progress.save(item.id, dur, dur)
            showMessage("Marked as watched")
        }
        refreshContinue()
    }

    fun togglePin(folder: String) {
        val pinned = settings.pinnedFolders
        settings.pinnedFolders = if (folder in pinned) pinned - folder else pinned + folder
    }

    // ---- settings that also need to tell the player ----------------------------------------
    fun updateAspect(mode: AspectMode) {
        settings.aspectMode = mode
    }

    fun updateAutoResume(on: Boolean) {
        settings.autoResume = on
        player.autoResume = on
    }

    fun updateInvert(on: Boolean) {
        settings.invertColors = on
    }

    fun updateProfileName(name: String) {
        settings.profileName = name
    }

    fun updateVolumeBoost(db: Int) {
        settings.volumeBoostDb = db
        player.setVolumeBoost(db)
    }

    // ---- description & comments -------------------------------------------------------------
    fun loadNotes() {
        val id = player.current?.id
        description = id?.let { notes.description(it) }.orEmpty()
        comments = id?.let { notes.comments(it) }.orEmpty()
    }

    fun updateDescription(text: String) {
        val id = player.current?.id ?: return
        description = text
        notes.setDescription(id, text)
    }

    fun addComment(text: String) {
        val id = player.current?.id ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        comments = comments + Comment(player.positionMs, clean, System.currentTimeMillis())
        notes.setComments(id, comments)
    }

    fun deleteComment(index: Int) {
        val id = player.current?.id ?: return
        if (index !in comments.indices) return
        comments = comments.toMutableList().also { it.removeAt(index) }
        notes.setComments(id, comments)
    }

    // ---- lifecycle --------------------------------------------------------------------------
    fun onAppStopped() {
        player.pause() // background playback comes later with a media service
    }

    override fun onCleared() {
        player.release()
    }
}
