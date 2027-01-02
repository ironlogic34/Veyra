package com.ironlogic.veyra

import com.ironlogic.veyra.data.VaultStore
import com.ironlogic.veyra.data.VaultEntry
import com.ironlogic.veyra.data.moveVideoData
import com.ironlogic.veyra.stream.Transfers
import android.app.RecoverableSecurityException
import android.provider.DocumentsContract
import com.ironlogic.veyra.data.DrawStroke
import com.ironlogic.veyra.data.Lecture
import com.ironlogic.veyra.data.PdfExport
import com.ironlogic.veyra.util.StudyLogic
import com.ironlogic.veyra.data.Pin
import com.ironlogic.veyra.util.Format
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.net.Uri
import android.content.ContentValues
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import java.io.File
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ironlogic.veyra.data.AudioExtractor
import com.ironlogic.veyra.data.Backup
import com.ironlogic.veyra.data.Comment
import com.ironlogic.veyra.data.Trace
import com.ironlogic.veyra.stream.HostService
import com.ironlogic.veyra.util.Rhythm
import com.ironlogic.veyra.data.CustomButton
import com.ironlogic.veyra.data.DetailsStore
import com.ironlogic.veyra.util.Search
import com.ironlogic.veyra.data.DayWatch
import com.ironlogic.veyra.data.LibraryLoader
import com.ironlogic.veyra.data.MusicLibrary
import com.ironlogic.veyra.data.MusicShelf
import com.ironlogic.veyra.data.SortKey
import com.ironlogic.veyra.data.Track
import com.ironlogic.veyra.data.SwipeAction
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.player.PlaybackCore
import com.ironlogic.veyra.player.PlaybackService
import com.ironlogic.veyra.stream.Hosting
import com.ironlogic.veyra.stream.Peer
import com.ironlogic.veyra.stream.StreamApi
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.MusicSection
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.nav.SettingsCategory
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.FolderPath
import com.ironlogic.veyra.util.ResumeLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A file about to be deleted: a video or a song. */
data class DeleteTarget(val uri: Uri, val title: String, val videoId: Long?, val trackId: Long?)

/** Something written about a video that matched a search; [atMs] null = no exact second. */
data class Moment(
    val key: String,
    val videoId: Long,
    val video: String,
    val atMs: Long?,
    val text: String,
    val kind: String,
)

/** A pin while it is being written; [frame] is the picture of a new one. */
class PinDraft(val pin: Pin, val frame: Bitmap?, val resume: Boolean)

/** Holds everything the screens need. The player lives here so it survives rotation. */
class VeyraViewModel(app: Application) : AndroidViewModel(app) {

    private val core = PlaybackCore.get(app)

    /** The colours around the edge of the video, for the ambient glow. */
    var ambient by mutableStateOf(com.ironlogic.veyra.ui.screens.AmbientColors.Off)

    /** Every user setting. Reading one in a composable keeps the UI in sync with it. */
    val settings = core.settings

    private val progress = core.progress
    private val stats = core.stats
    private val notes = core.notes
    private val details = DetailsStore(app)

    val player = core.video
    val music = core.music
    val shelf = MusicShelf(core.musicStore)
    val musicStore = core.musicStore
    val stream = core.stream
    /** The "cast to which device?" dialog is open. */
    var castPickerOpen by mutableStateOf(false)

    /** Connecting a controller is what starts the media notification service. */
    private val controller = MediaController.Builder(
        app,
        SessionToken(app, ComponentName(app, PlaybackService::class.java)),
    ).buildAsync()

    // ---- music screen state -------------------------------------------------------------------
    var nowPlayingOpen by mutableStateOf(false)
    /** A system file picker is open, so leaving the app for it must not start picture-in-picture. */
    var pickingFile = false
    var musicSection by mutableStateOf(MusicSection.Songs)
    /** The album, artist, folder or playlist opened inside the current section (null = the list). */
    var musicGroup by mutableStateOf<String?>(null)
    var musicQuery by mutableStateOf("")
    var videoQuery by mutableStateOf("")
    /** The song whose "add to playlist" / edit dialog is open. */
    var playlistTarget by mutableStateOf<Track?>(null)
    var editTarget by mutableStateOf<Track?>(null)

    private var videoGranted = false
    private var audioGranted = false
    private var reloadJob: Job? = null

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            // Many changes arrive at once while files are copied, so wait for them to settle.
            reloadJob?.cancel()
            reloadJob = viewModelScope.launch {
                delay(1_200)
                refreshLibraries()
            }
        }
    }

    // ---- navigation -------------------------------------------------------------------------
    var destination by mutableStateOf(Destination.Video)

    /** Tablet: the embedded player is expanded to the whole screen. */
    var fullscreen by mutableStateOf(false)

    /** Player "lock controls" mode: every touch on the video is ignored except the unlock button. */
    var playerLocked by mutableStateOf(false)

    /** True while the app is shown in the small picture-in-picture window. */
    var inPip by mutableStateOf(false)

    /** The rotate button on the phone player: true = portrait, null = follow the setting. */
    var turnOverride by mutableStateOf<Boolean?>(null)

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
        if (stack.last() == Route.Player) {
            player.pause()
            turnOverride = null
        }
        stack = stack.dropLast(1)
    }

    // ---- small message pill (e.g. "Screenshot saved") ---------------------------------------
    var message by mutableStateOf<String?>(null)
        private set
    private var messageToken = 0

    fun showMessage(text: String) {
        message = text
        Trace.add(text)
        val token = ++messageToken
        viewModelScope.launch {
            delay(2200)
            if (token == messageToken) message = null
        }
    }

    // ---- library ----------------------------------------------------------------------------
    private var allVideos by mutableStateOf<List<VideoItem>>(emptyList())
    // Above init, like everything the startup code touches.
    val vault = VaultStore(app)
    /** The library as every screen sees it: without what is in the vault. */
    val videos: List<VideoItem> by derivedStateOf {
        val hidden = settings.vaultIds
        if (hidden.isEmpty()) allVideos else allVideos.filter { it.id.toString() !in hidden }
    }
    var loading by mutableStateOf(false)
        private set

    /** Tablet: the folder that is open; "" is the top of the library. */
    var folderPath by mutableStateOf("")
    /** +1 when the last move went deeper, -1 when it went back; the folder animation uses it. */
    var folderDirection by mutableIntStateOf(1)
        private set

    fun openFolder(path: String) {
        folderDirection = if (path.length >= folderPath.length) 1 else -1
        folderPath = path
    }

    /** Phone: full folder path chip (null = all). */
    var phoneFolder by mutableStateOf<String?>(null)

    var continueList by mutableStateOf<List<VideoItem>>(emptyList())
        private set
    var week by mutableStateOf<List<DayWatch>>(stats.last7())
        private set

    /** Seven days of study time by subject, refreshed with the watch graph. */
    // Keep this state above init: the startup coroutine writes it immediately.
    var studyDays by mutableStateOf<Map<Long, Map<String, Long>>>(stats.studyDays())
        private set

    /** The video whose Details dialog is open (null = none). */
    var detailsItem by mutableStateOf<VideoItem?>(null)

    // ---- notes for the current video --------------------------------------------------------
    var description by mutableStateOf("")
        private set
    var comments by mutableStateOf<List<Comment>>(emptyList())
        private set

    // ---- sleep timer (shared with background playback) -----------------------------------------
    val sleepAtUptimeMs: Long? get() = core.sleepAtUptimeMs
    val sleepAfterVideo: Boolean get() = core.sleepAfterCurrent

    fun startSleepTimer(minutes: Int) = core.startSleepTimer(minutes)
    fun sleepWhenVideoEnds() = core.sleepWhenCurrentEnds()
    fun cancelSleep() = core.cancelSleep()

    // ---- setting shortcuts used by several screens -----------------------------------------
    val aspectMode: AspectMode get() = settings.aspectMode
    val invertColors: Boolean get() = settings.invertColors
    val autoResume: Boolean get() = settings.autoResume
    val profileName: String get() = settings.profileName

    init {
        // The colour and motion systems read the settings directly, so they stay live.
        VeyraColors.settings = settings
        Motion.settings = settings
        // Whatever the vault holds stays hidden, even if older settings were restored.
        settings.vaultIds = settings.vaultIds + vault.entries.map { it.id.toString() }

        viewModelScope.launch {
            while (true) {
                week = stats.last7()
                studyDays = stats.studyDays()
                refreshContinue()
                delay(5_000)
            }
        }
        // Keeps description and comments with the video, also after Next or auto-advance.
        viewModelScope.launch {
            snapshotFlow { player.current?.id }.collect { loadNotes() }
        }
        viewModelScope.launch {
            snapshotFlow { core.notice }.collect {
                if (it != null) {
                    showMessage(it)
                    core.notice = null
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(3_000)
                syncComments()
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(8_000)
                if (appVisible) studySync.syncNow()
            }
        }
        val resolver = app.contentResolver
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
        resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
    }

    /** Called by the screen whenever permissions are (re)checked. */
    fun onPermissions(video: Boolean, audio: Boolean) {
        videoGranted = video
        audioGranted = audio
        refreshLibraries()
    }

    fun refreshLibraries() {
        if (videoGranted || settings.extraFolders.isNotEmpty()) loadLibrary()
        if (audioGranted || settings.extraFolders.isNotEmpty()) loadMusic()
    }

    fun loadLibrary() {
        viewModelScope.launch {
            loading = true
            val folders = settings.extraFolders
            val found = withContext(Dispatchers.IO) {
                LibraryLoader.load(getApplication(), folders).map { details.apply(it) }
            }
            allVideos = found
            loading = false
            refreshContinue()
        }
    }

    fun loadMusic() {
        viewModelScope.launch {
            shelf.loading = true
            val all = settings.musicAllAudio
            val folders = settings.extraFolders
            val found = withContext(Dispatchers.IO) { MusicLibrary.load(getApplication(), all, folders) }
            shelf.show(found)
            shelf.loading = false
            music.restore(shelf.tracks)
        }
    }

    /** Lets a picked file be opened again after the app restarts. */
    fun keepReadAccess(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Casts whatever is playing here (a video if one is loaded, otherwise the song). */
    fun castCurrent(peer: Peer) {
        val video = player.current
        val song = music.current
        val useSong = song != null && (music.isPlaying || video == null)
        val local = if (useSong) song?.uri?.scheme != "http" else video?.uri?.scheme != "http"
        when {
            !local -> showMessage("That is already streaming from another device")
            !useSong && video?.folder == "Opened files" ->
                showMessage("Only videos in your library can be cast")
            useSong && song != null -> stream.startCast(peer, "a${song.id}", song.title, music.positionMs)
            video != null -> {
                // A study video that is also here goes out under its id on this device.
                val id = videos.firstOrNull { it.uri == video.uri }?.id ?: video.id
                stream.startCast(peer, "v$id", video.title, player.positionMs)
            }
            else -> showMessage("Play something first")
        }
        castPickerOpen = false
    }

    // ---- folders added with the system picker ---------------------------------------------------
    fun addFolder(tree: Uri) {
        val resolver = getApplication<Application>().contentResolver
        // Write access is only used to delete a file you ask to delete; reading is enough otherwise.
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val kept = runCatching { resolver.takePersistableUriPermission(tree, both) }.isSuccess ||
            runCatching { resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        if (!kept) {
            showMessage("That folder cannot be kept")
            return
        }
        settings.extraFolders = settings.extraFolders + tree.toString()
        refreshLibraries()
    }

    fun removeFolder(tree: String) {
        listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION, Intent.FLAG_GRANT_WRITE_URI_PERMISSION).forEach { mode ->
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(tree), mode)
            }
        }
        settings.extraFolders = settings.extraFolders - tree
        refreshLibraries()
    }

    fun editTrack(track: Track, title: String, artist: String) {
        music.updateTrack(shelf.edit(track, title, artist))
    }

    /** A file opened from the picker or from another app ("Open with Veyra"). */
    fun openUri(uri: Uri) {
        val item = details.apply(LibraryLoader.fromUri(getApplication(), uri))
        playVideo(item, listOf(item))
        pendingOpen = true
    }

    fun playVideo(item: VideoItem, queue: List<VideoItem>) {
        Trace.add(if (item.id.toString() in settings.vaultIds) "Play" else "Play video ${item.id}")
        turnOverride = null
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

    /** Name, date, length or size, as chosen in the sort menu. */
    fun sortedVideos(list: List<VideoItem>): List<VideoItem> {
        val order: Comparator<VideoItem> = when (settings.videoSort) {
            SortKey.Added -> compareBy { it.dateAddedSec }
            SortKey.Name -> compareBy { it.title.lowercase() }
            SortKey.Length -> compareBy { it.durationMs }
            SortKey.Size -> compareBy { it.sizeBytes }
        }
        return list.sortedWith(if (settings.videoSortAscending) order else order.reversed())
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

    /**
     * What the files panel lists for a folder: the files directly in it, or, when it only holds
     * other folders, everything inside them. The top of the library lists everything.
     */
    fun filesIn(path: String): List<VideoItem> {
        if (path.isEmpty()) return videos
        val direct = videos.filter { it.folder == path }
        return direct.ifEmpty { videos.filter { FolderPath.isUnder(it.folder, path) } }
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

    fun updateAutoNext(on: Boolean) {
        settings.autoNext = on
        player.setAutoNext(on)
    }

    fun updateProfileName(name: String) {
        settings.profileName = name
    }

    /** Lower case letters, digits, dot and underscore only. */
    fun updateUsername(name: String) {
        settings.username = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }.take(20)
    }

    fun updateVolumeBoost(db: Int) {
        settings.volumeBoostDb = db
        player.setVolumeBoost(db)
    }

    // ---- description & comments -------------------------------------------------------------
    fun loadNotes() {
        val item = player.current
        description = item?.let { notes.description(it.id) }.orEmpty()
        comments = when {
            item == null -> emptyList()
            item.uri.scheme == "http" -> emptyList() // fetched from the other device below
            else -> notes.comments(item.id)
        }
        if (item?.uri?.scheme == "http") remoteComments("GET", null)
    }

    /** Comments of a streamed video live on the device that has the file. */
    private fun remoteComments(method: String, body: JSONObject?, extra: String = "") {
        val item = player.current ?: return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching {
                    val answer = StreamApi.request(StreamApi.commentsUrl(item.uri) + extra, method, body)
                    StreamApi.comments(answer.getJSONArray("comments"))
                }.getOrNull()
            }
            if (list != null && player.current?.id == item.id) comments = list
        }
    }

    /** Picks up comments added by a connected device. */
    private fun syncComments() {
        val item = player.current ?: return
        if (item.uri.scheme == "http") remoteComments("GET", null)
        else if (Hosting.running) comments = notes.comments(item.id)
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
        if (player.current?.uri?.scheme == "http") {
            remoteComments("POST", JSONObject().put("p", player.positionMs).put("t", clean))
            return
        }
        comments = comments + Comment(player.positionMs, clean, System.currentTimeMillis())
        notes.setComments(id, comments)
    }

    fun deleteComment(index: Int) {
        val id = player.current?.id ?: return
        if (index !in comments.indices) return
        if (player.current?.uri?.scheme == "http") {
            remoteComments("DELETE", null, "&c=${comments[index].createdAt}")
            return
        }
        comments = comments.toMutableList().also { it.removeAt(index) }
        notes.setComments(id, comments)
    }

    // ---- file details -----------------------------------------------------------------------
    /** A system "allow this change?" prompt the Activity has to show. */
    var writeRequest by mutableStateOf<IntentSender?>(null)
        private set
    private var pendingWrite: ((Boolean) -> Unit)? = null

    fun descriptionOf(item: VideoItem): String =
        if (item.id == player.current?.id) description else notes.description(item.id)

    /**
     * Saves what was edited. A new [name] renames the real file where Android allows it (after
     * asking you); otherwise the new name is kept inside Veyra.
     */
    fun saveDetails(
        item: VideoItem,
        name: String,
        dateSec: Long?,
        shareable: Boolean,
        tags: List<String>,
        text: String,
    ) {
        notes.setDescription(item.id, text)
        if (player.current?.id == item.id) description = text
        val newName = name.trim().replace('/', ' ')
        val renamed = newName.isNotEmpty() && newName != item.title
        details.save(item.id, if (renamed) newName else keptTitle(item), dateSec, tags, shareable)
        val updated = item.copy(
            title = if (renamed) newName else item.title,
            dateAddedSec = dateSec ?: item.dateAddedSec,
            tags = tags,
            shareable = shareable,
        )
        replaceVideo(updated)
        if (renamed) requestRename(updated, newName) else showMessage("Saved")
    }

    private fun keptTitle(item: VideoItem): String? =
        item.title.takeIf { details.apply(item.copy(title = "")).title == it }

    private fun replaceVideo(item: VideoItem) {
        allVideos = allVideos.map { if (it.id == item.id) item else it }
        player.updateItem(item)
        if (detailsItem?.id == item.id) detailsItem = item
        refreshContinue()
    }

    private fun isMediaStoreVideo(item: VideoItem): Boolean =
        item.uri.scheme == "content" && item.uri.authority == MediaStore.AUTHORITY

    private fun requestRename(item: VideoItem, newName: String) {
        if (Build.VERSION.SDK_INT < 30 || !isMediaStoreVideo(item)) {
            showMessage("Saved. The new name is shown in Veyra only")
            return
        }
        pendingWrite = { allowed -> renameAllowed(item, newName, allowed) }
        runCatching {
            writeRequest = MediaStore.createWriteRequest(
                getApplication<Application>().contentResolver,
                listOf(item.uri),
            ).intentSender
        }.onFailure {
            pendingWrite = null
            showMessage("Saved. The new name is shown in Veyra only")
        }
    }

    /** The Activity has put the prompt on screen. */
    fun writeRequestShown() {
        writeRequest = null
    }

    fun onWriteResult(allowed: Boolean) {
        val next = pendingWrite ?: return
        pendingWrite = null
        next(allowed)
    }

    private fun renameAllowed(item: VideoItem, newName: String, allowed: Boolean) {
        if (!allowed) {
            showMessage("The file was not renamed; Veyra still shows the new name")
            return
        }
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) { renameFile(item, newName) }
            showMessage(if (done) "File renamed" else "Could not rename the file; the new name is shown in Veyra")
        }
    }

    private fun renameFile(item: VideoItem, newName: String): Boolean = runCatching {
        val resolver = getApplication<Application>().contentResolver
        val old = resolver.query(item.uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            .orEmpty()
        val extension = old.substringAfterLast('.', "")
        val clean = newName.replace(Regex("[\\\\/:*?\"<>|]"), " ")
        val fileName = if (extension.isEmpty() || clean.endsWith(".$extension", true)) clean else "$clean.$extension"
        val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, fileName) }
        resolver.update(item.uri, values, null, null) > 0
    }.getOrDefault(false)

    // ---- tags -------------------------------------------------------------------------------
    /** The video whose tags are being edited. */
    var tagTarget by mutableStateOf<VideoItem?>(null)

    /** Every tag used anywhere, for quick picking. */
    val allTags: List<String>
        get() = videos.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun setTags(item: VideoItem, tags: List<String>) {
        details.saveTags(item.id, tags)
        val updated = (videos.firstOrNull { it.id == item.id } ?: item).copy(tags = tags)
        replaceVideo(updated)
        if (tagTarget?.id == item.id) tagTarget = updated
    }

    // ---- deleting files ---------------------------------------------------------------------
    /** A file waiting for "really delete?" (only where Android does not ask by itself). */
    var deleteAsk by mutableStateOf<DeleteTarget?>(null)

    fun askDelete(video: VideoItem) = askDelete(DeleteTarget(video.uri, video.title, video.id, null))

    fun askDelete(track: Track) = askDelete(DeleteTarget(track.uri, track.title, null, track.id))

    private fun askDelete(target: DeleteTarget) {
        if (target.uri.scheme == "http") {
            showMessage("Delete it on the device that has the file")
            return
        }
        // Android 11 and newer show their own "delete this file?" question.
        if (Build.VERSION.SDK_INT >= 30 && target.uri.authority == MediaStore.AUTHORITY) {
            val asked = runCatching {
                pendingWrite = { allowed -> if (allowed) deleted(target) }
                writeRequest = MediaStore.createDeleteRequest(
                    getApplication<Application>().contentResolver,
                    listOf(target.uri),
                ).intentSender
            }.isSuccess
            if (asked) return
            pendingWrite = null
        }
        deleteAsk = target
    }

    fun confirmDelete() {
        val target = deleteAsk ?: return
        deleteAsk = null
        delete(target)
    }

    private fun delete(target: DeleteTarget) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (DocumentsContract.isDocumentUri(app, target.uri)) {
                        DocumentsContract.deleteDocument(app.contentResolver, target.uri)
                    } else {
                        app.contentResolver.delete(target.uri, null, null) > 0
                    }
                }
            }
            val problem = result.exceptionOrNull()
            when {
                result.getOrDefault(false) -> deleted(target)
                // Android 10 asks separately, then the delete is tried again.
                Build.VERSION.SDK_INT >= 29 && problem is RecoverableSecurityException -> {
                    pendingWrite = { allowed -> if (allowed) delete(target) }
                    writeRequest = problem.userAction.actionIntent.intentSender
                }
                else -> showMessage("Could not delete it. For an added folder, remove the folder and add it again.")
            }
        }
    }

    private fun deleted(target: DeleteTarget) {
        target.videoId?.let { id ->
            allVideos = allVideos.filter { it.id != id }
            player.forget(id)
            if (detailsItem?.id == id) detailsItem = null
            if (tagTarget?.id == id) tagTarget = null
            if (openLecture == id) openLecture = null
            if (player.current == null) {
                fullscreen = false
                if (stack.last() == Route.Player) pop()
            }
            refreshContinue()
        }
        target.trackId?.let { id ->
            music.forget(id)
            shelf.drop(id)
        }
        showMessage("Deleted ${target.title}")
    }

    // ---- study and pins -----------------------------------------------------------------------
    val study = core.study
    val studySync = core.studySync
    private var appVisible = true

    // Where you are in Study, kept here so that turning the tablet does not lose it.
    var studyTab by mutableIntStateOf(0)
    var studySubject by mutableStateOf("")
    var studyLabel by mutableStateOf("")
    var studyPanelHidden by mutableStateOf(false)
    var labelsOpen by mutableStateOf(false)
    /** The pins waiting for you to choose where their PDF goes. */
    var pendingExport: List<Pin> = emptyList()

    fun exportPins(target: Uri) {
        val pins = pendingExport
        pendingExport = emptyList()
        if (pins.isEmpty()) return
        val lectures = study.lectures
        val labels = study.labels.associateBy { it.id }
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(target)!!.use { out ->
                        PdfExport.write(out, StudyLogic.organise(pins, lectures), labels) { study.imageFile(it) }
                    }
                }.isSuccess
            }
            showMessage(if (done) "PDF saved (${pins.size} pins)" else "Could not save the PDF")
        }
    }

    /** The video open on the Study page. */
    var openLecture by mutableStateOf<Long?>(null)
    /** The "add lectures" window is open, with these videos already ticked. */
    var studyAdd by mutableStateOf<Set<Long>?>(null)
    /** The pins being revised, in order; null = not revising. */
    var revision by mutableStateOf<List<Long>?>(null)
    var revisionIndex by mutableIntStateOf(0)
    /** A button outside the player asks it to make a pin (it owns the picture). */
    var pinWanted by mutableStateOf<String?>(null)
    /** The pin being made or edited. */
    var pinDraft by mutableStateOf<PinDraft?>(null)
        private set

    fun videoById(id: Long): VideoItem? =
        videos.firstOrNull { it.id == id } ?: player.current?.takeIf { it.id == id } ?: studyVideo(id)

    /** A lecture or pin whose file is on another device: a local copy if there is one, else a stream. */
    private fun studyVideo(id: Long): VideoItem? {
        val lecture = study.lectureOf(id)
        val pin = if (lecture == null) study.pins.firstOrNull { it.videoId == id } else null
        val owner = lecture?.owner ?: pin?.owner ?: return null
        if (owner == settings.uid) return null
        val mediaId = lecture?.mediaId ?: pin?.mediaId ?: return null
        val title = lecture?.title ?: pin?.videoTitle.orEmpty()
        if (lecture != null && lecture.sizeBytes > 0L) {
            videos.firstOrNull {
                it.sizeBytes == lecture.sizeBytes && kotlin.math.abs(it.durationMs - lecture.durationMs) < 1_500L
            }?.let { return it.copy(id = id) }
        }
        val peer = studySync.peerFor(owner) ?: return null
        val url = Uri.parse("http://${peer.address}/media/v$mediaId?t=${peer.token}")
        return VideoItem(id, url, title, "Streaming", lecture?.durationMs ?: 0L, lecture?.sizeBytes ?: 0L, 0L)
    }

    /** Which device has this video, and its id there. */
    private fun sourceOf(video: VideoItem): Pair<String, Long> {
        study.lectureOf(video.id)?.let { return it.owner to it.mediaId }
        if (video.uri.scheme == "http") {
            val uid = studySync.uidAt(video.uri.encodedAuthority.orEmpty())
            val mediaId = video.uri.lastPathSegment?.drop(1)?.toLongOrNull()
            if (uid != null && mediaId != null) return uid to mediaId
        }
        return settings.uid to video.id
    }

    /** Adds library videos to Study under a subject and chapter. */
    fun addToStudy(picked: List<VideoItem>, subject: String, chapter: String) {
        val records = picked.map {
            val (owner, mediaId) = sourceOf(it)
            Lecture(
                it.id, it.title, subject, 0L, owner, mediaId,
                durationMs = it.durationMs, sizeBytes = it.sizeBytes,
            )
        }
        study.addLectures(records, subject, chapter)
        showMessage("Added to Study")
    }

    /** Lecture whose subject and chapter are being changed. */
    var placeTarget by mutableStateOf<Long?>(null)

    fun syncStudyNow() {
        viewModelScope.launch {
            if (studySync.running) return@launch
            showMessage(
                when {
                    stream.saved.isEmpty() && Hosting.running -> "The paired device syncs by itself while it is open"
                    stream.saved.isEmpty() -> "Pair a device in the Stream tab first"
                    studySync.syncNow() -> "Synced with ${studySync.lastPeer}"
                    else -> "No device answered. Is hosting on there?"
                },
            )
        }
    }

    private fun newPin(label: String, at: Long): Pin? {
        val video = player.current ?: return null
        val (owner, mediaId) = sourceOf(video)
        return Pin(0L, video.id, video.title, at, "", label = label, owner = owner, mediaId = mediaId)
    }

    /** The small floating box for a quick pin. */
    var quickPin by mutableStateOf<PinDraft?>(null)
        private set

    fun startPin(frame: Bitmap?, label: String = "") {
        if (quickPin != null) return
        val resume = player.isPlaying
        val pin = newPin(label, player.exo.currentPosition) ?: return
        player.pause()
        quickPin = PinDraft(pin, frame, resume)
    }

    fun saveQuickPin(label: String, name: String, text: String) {
        val draft = quickPin ?: return
        val clean = text.trim()
        // Without a name, the first line of the note serves as one.
        val title = name.trim().ifEmpty { clean.lineSequence().firstOrNull().orEmpty().take(80) }
        val labelName = study.labelOf(label)?.name
        study.save(
            draft.pin.copy(
                label = label,
                name = title.ifEmpty { "${labelName ?: "Pin"} at ${Format.time(draft.pin.positionMs)}" },
                note = if (clean == title) "" else clean,
            ),
            draft.frame,
        )
        quickPin = null
        resume(draft)
        showMessage("Pinned")
    }

    /** From the floating box to the full editor, to draw on the frame. */
    fun expandQuickPin(label: String, name: String, text: String) {
        val draft = quickPin ?: return
        quickPin = null
        pinDraft = PinDraft(draft.pin.copy(label = label, name = name.trim(), note = text), draft.frame, draft.resume)
    }

    fun closeQuickPin() {
        val draft = quickPin ?: return
        quickPin = null
        resume(draft)
    }

    private fun resume(draft: PinDraft) {
        if (draft.resume && player.current?.id == draft.pin.videoId) player.exo.play()
    }

    fun editPin(pin: Pin) {
        val resume = player.isPlaying
        player.pause()
        pinDraft = PinDraft(pin, null, resume)
    }

    fun finishPin(name: String, note: String, strokes: List<DrawStroke>, label: String) {
        val draft = pinDraft ?: return
        val pin = draft.pin
        study.save(
            pin.copy(
                name = name.trim().ifEmpty { "Pin at ${Format.time(pin.positionMs)}" },
                note = note.trim(),
                strokes = strokes,
                label = label,
            ),
            draft.frame,
        )
        closePin()
        showMessage(if (pin.id == 0L) "Pinned" else "Pin saved")
    }

    fun closePin() {
        val draft = pinDraft ?: return
        pinDraft = null
        resume(draft)
    }

    /** Opens a video on the Study page, at [atMs] when given. */
    fun showLecture(videoId: Long, atMs: Long? = null) {
        val video = videoById(videoId)
        if (video == null) {
            val away = study.lectureOf(videoId)?.owner?.let { it != settings.uid } == true
            showMessage(
                if (away) "Pair with the device that has this file, with hosting on there"
                else "That file is not in the library any more",
            )
            return
        }
        destination = Destination.Study
        openLecture = videoId
        if (player.current?.id != videoId) playVideo(video, listOf(video))
        if (atMs != null) {
            player.seekTo(atMs)
            player.exo.play()
        }
    }

    fun startRevision(pins: List<Pin>) {
        if (pins.isEmpty()) return
        player.pause()
        revisionIndex = 0
        revision = pins.map { it.id }
    }

    fun answerRevision(remembered: Boolean) {
        val list = revision ?: return
        list.getOrNull(revisionIndex)?.let { study.review(it, remembered) }
        if (revisionIndex + 1 >= list.size) {
            revision = null
            showMessage("Revision done")
        } else {
            revisionIndex++
        }
    }

    // ---- saving a video's sound -------------------------------------------------------------
    /** Percent done while a video's audio is being saved, otherwise null. */
    var extracting by mutableStateOf<Int?>(null)
        private set

    fun saveAudio(item: VideoItem) {
        if (extracting != null) {
            showMessage("One audio file is already being saved")
            return
        }
        if (item.uri.scheme == "http") {
            showMessage("Save the audio on the device that has the file")
            return
        }
        extracting = 0
        showMessage("Saving audio from ${item.title}")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AudioExtractor.extract(getApplication(), item.uri, item.title) { percent ->
                    viewModelScope.launch { if (extracting != null) extracting = percent }
                }
            }
            extracting = null
            showMessage(result.problem ?: "Audio saved to ${result.where}")
            if (result.problem == null && audioGranted) loadMusic()
        }
    }

    // ---- live search --------------------------------------------------------------------------
    var searchOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    /** Where the search button is on screen, so the window can grow out of it. */
    var searchAnchor = Offset.Zero

    fun searchVideos(query: String): List<VideoItem> {
        if (query.isBlank()) return emptyList()
        return videos
            .map { it to Search.score(query, it.title, it.folder, it.tags, notes.description(it.id)) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<VideoItem, Int>> { it.second }.thenBy { it.first.title.lowercase() })
            .map { it.first }
    }

    /** Every folder of the library (including the ones that only hold other folders) matching [query]. */
    fun searchFolders(query: String): List<String> {
        val wanted = query.trim()
        if (wanted.isEmpty()) return emptyList()
        val all = LinkedHashSet<String>()
        videos.forEach { video ->
            var path = video.folder
            while (path.isNotEmpty()) {
                all.add(path)
                path = FolderPath.parent(path)
            }
        }
        return all.filter { it.substringAfterLast('/').contains(wanted, ignoreCase = true) }
            .sortedBy { it.lowercase() }
    }

    fun showFolder(path: String) {
        searchOpen = false
        destination = Destination.Video
        openFolder(path)
        phoneFolder = path
    }

    // ---- vault ---------------------------------------------------------------------------------
    var vaultOpen by mutableStateOf(false)
        private set
    /** The right knock was made: the screen now asks for your fingerprint or PIN. */
    var vaultAsked by mutableStateOf(false)
    private val knocks = ArrayList<Long>()

    val vaultVideos: List<VideoItem>
        get() {
            val kept = vault.entries.map { vault.item(it) }
            val ids = kept.mapTo(HashSet()) { it.id }
            val hidden = settings.vaultIds
            return kept + allVideos.filter { it.id !in ids && it.id.toString() in hidden }
        }

    fun knock() {
        knocks.add(SystemClock.elapsedRealtime())
        while (knocks.size > 4) knocks.removeAt(0)
        if (Rhythm.matches(knocks)) {
            knocks.clear()
            vaultAsked = true
        }
    }

    fun openVault() {
        vaultAsked = false
        vaultOpen = true
    }

    fun closeVault() {
        vaultOpen = false
        vaultAsked = false
        val playing = player.current ?: return
        if (playing.id.toString() in settings.vaultIds) {
            player.forget(playing.id)
            fullscreen = false
            if (stack.last() == Route.Player) pop()
        }
    }

    /** Only videos Android's media library knows, on Android 11+, can be moved out of sight. */
    private fun canMove(item: VideoItem): Boolean = Build.VERSION.SDK_INT >= 30 && isMediaStoreVideo(item)

    fun hideInVault(item: VideoItem) {
        player.forget(item.id)
        settings.vaultIds = settings.vaultIds + item.id.toString()
        if (detailsItem?.id == item.id) detailsItem = null
        refreshContinue()
        if (canMove(item)) moveToVault(item)
        else showMessage("Hidden inside Veyra only. This file cannot be moved")
    }

    /** Copies the file into Veyra's private storage, then asks Android to remove the original. */
    fun moveToVault(item: VideoItem) {
        val kept = vault.entry(item.id)
        if (kept != null) {
            askRemoveOriginal(kept)
            return
        }
        val original = allVideos.firstOrNull { it.id == item.id } ?: return
        val started = Transfers.start(
            getApplication<Application>(), "vault:${item.id}", item.title,
            { progress -> vault.copyIn(original, progress) },
        ) { result ->
            // Taken out again while it was copying: throw the copy away and touch nothing else.
            val wanted = item.id.toString() in settings.vaultIds
            result.onSuccess {
                if (wanted) {
                    vault.put(it)
                    askRemoveOriginal(it)
                } else {
                    vault.discard(it)
                }
            }.onFailure {
                if (wanted) showMessage("Could not copy it. Hidden inside Veyra only")
            }
        }
        if (started) showMessage("Moving to the vault. Allow Android to delete the original")
    }

    private fun askRemoveOriginal(entry: VaultEntry) {
        if (Build.VERSION.SDK_INT < 30 || entry.moved) return
        // Veyra was closed while Android was asking, and the answer was yes.
        if (vault.originalIsGone(entry)) {
            vault.put(entry.copy(moved = true))
            showMessage("In the vault. Other apps cannot see it now")
            return
        }
        // One system question at a time.
        if (pendingWrite != null) {
            showMessage("Copied. Open the vault to finish hiding it")
            return
        }
        runCatching {
            pendingWrite = { allowed ->
                if (allowed) {
                    vault.put(entry.copy(moved = true))
                    allVideos = allVideos.filter { it.id != entry.id }
                    refreshContinue()
                    showMessage("In the vault. Other apps cannot see it now")
                } else {
                    showMessage("Original kept, so other apps can still see it")
                }
            }
            writeRequest = MediaStore.createDeleteRequest(
                getApplication<Application>().contentResolver,
                listOf(Uri.parse(entry.original)),
            ).intentSender
        }.onFailure {
            pendingWrite = null
            showMessage("Original kept, so other apps can still see it")
        }
    }

    fun takeOutOfVault(item: VideoItem) {
        player.forget(item.id)
        val entry = vault.entry(item.id)
        if (entry == null) {
            Transfers.cancel("vault:${item.id}")
            settings.vaultIds = settings.vaultIds - item.id.toString()
            refreshContinue()
            showMessage("Back in the library")
            return
        }
        val app = getApplication<Application>()
        Transfers.start(
            app, "unvault:${entry.id}", entry.title,
            { progress ->
                // If the original was never removed there is nothing to copy back.
                if (!entry.moved && vault.originalExists(entry)) entry.id else vault.copyOut(entry, progress)
            },
        ) { result ->
            result.onSuccess { id ->
                if (id != entry.id) {
                    moveVideoData(app, entry.id, id)
                    study.moveVideo(entry.id, id)
                }
                vault.discard(entry)
                settings.vaultIds = settings.vaultIds - entry.id.toString()
                loadLibrary()
                showMessage("Back in the library")
            }.onFailure {
                showMessage("Could not take it out. It is still safe in the vault")
            }
        }
    }

    // ---- God mode -------------------------------------------------------------------------------
    var godOpen by mutableStateOf(false)
    private var versionTaps = 0
    private var lastVersionTap = 0L

    /** Seven quick taps on the version number. */
    fun versionTapped() {
        val now = SystemClock.elapsedRealtime()
        versionTaps = if (now - lastVersionTap < 1_500L) versionTaps + 1 else 1
        lastVersionTap = now
        if (versionTaps >= 7) {
            versionTaps = 0
            settings.godMode = true
            godOpen = true
        }
    }

    // ---- backup ---------------------------------------------------------------------------------
    fun backUp(target: Uri) {
        player.saveProgress()
        music.save()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(target, "wt")!!
                        .use { Backup.write(getApplication(), it) }
                }
            }
            Trace.add("Backup: ${result.exceptionOrNull()?.message ?: "written"}")
            showMessage(if (result.isSuccess) "Backup saved" else "Could not save the backup")
        }
    }

    /** Puts a backup in place and starts the app again, so that everything is read fresh. */
    fun restoreBackup(source: Uri) {
        val app = getApplication<Application>()
        player.pause()
        music.pause()
        // On the main thread on purpose: nothing else may save while files are being replaced.
        val result = runCatching {
            app.contentResolver.openInputStream(source)!!.use { Backup.restore(app, it) }
        }
        if (result.isFailure) {
            Trace.add("Restore failed: ${result.exceptionOrNull()?.message}")
            showMessage("That file could not be restored")
            return
        }
        app.stopService(Intent(app, HostService::class.java))
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        Runtime.getRuntime().exit(0)
    }

    // ---- warp search ----------------------------------------------------------------------------
    /** Pins, comments and descriptions containing every typed word. */
    fun searchMoments(query: String): List<Moment> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || query.trim().length < 2) return emptyList()
        fun hit(text: String) = text.lowercase().let { t -> words.all { it in t } }
        val hidden = settings.vaultIds
        val out = ArrayList<Moment>()
        study.pins.forEach {
            if (it.videoId.toString() !in hidden && hit("${it.name} ${it.note}")) {
                out.add(Moment("p${it.id}", it.videoId, it.videoTitle, it.positionMs, it.name, "Pin"))
            }
        }
        videos.forEach { video ->
            notes.comments(video.id).forEachIndexed { i, comment ->
                if (hit(comment.text)) {
                    out.add(Moment("c${video.id}_$i", video.id, video.title, comment.positionMs, comment.text, "Comment"))
                }
            }
            val text = notes.description(video.id)
            if (text.isNotEmpty() && hit(text)) {
                out.add(Moment("d${video.id}", video.id, video.title, null, text, "Description"))
            }
        }
        return out.take(60)
    }

    // ---- galaxy --------------------------------------------------------------------------------
    /** A star was tapped: "v12" opens that video in Video, "a7" plays that song in Music. */
    fun openFromGalaxy(key: String) {
        val id = key.drop(1).toLongOrNull() ?: return
        if (key.startsWith("v")) {
            val item = videos.firstOrNull { it.id == id } ?: return
            destination = Destination.Video
            openFolder(item.folder)
            playVideo(item, videos.filter { it.folder == item.folder })
            pendingOpen = true
        } else {
            val list = shelf.tracks
            val at = list.indexOfFirst { it.id == id }
            if (at < 0) return
            destination = Destination.Music
            music.play(list, at)
            nowPlayingOpen = true
        }
    }

    // ---- custom buttons --------------------------------------------------------------------------
    /** The player owns the video surface, so it takes the picture when this is set. */
    var screenshotWanted by mutableStateOf(false)

    fun toggleCustomButton(button: CustomButton) {
        settings.customButtons = CustomButton.toggle(settings.customButtons, button)
    }

    /** Sleep timer steps for the one-button version: off, 15, 30, 60 minutes, end of video. */
    fun cycleSleep() {
        val at = sleepAtUptimeMs
        when {
            sleepAfterVideo -> {
                cancelSleep()
                showMessage("Sleep timer off")
            }
            at == null -> {
                startSleepTimer(15)
                showMessage("Pausing in 15 minutes")
            }
            else -> {
                val left = (at - SystemClock.elapsedRealtime()) / 60_000L
                when {
                    left < 15 -> {
                        startSleepTimer(30)
                        showMessage("Pausing in 30 minutes")
                    }
                    left < 30 -> {
                        startSleepTimer(60)
                        showMessage("Pausing in 60 minutes")
                    }
                    else -> {
                        sleepWhenVideoEnds()
                        showMessage("Pausing when this video ends")
                    }
                }
            }
        }
    }

    // ---- profile picture -------------------------------------------------------------------------
    var photo by mutableStateOf<Bitmap?>(null)
        private set

    private val photoFile: File get() = File(getApplication<Application>().filesDir, "profile.jpg")

    // Its own block, down here: the property above must exist before anything is put into it.
    init {
        loadPhoto()
    }

    private fun loadPhoto() {
        viewModelScope.launch {
            photo = if (settings.photoStamp == 0) {
                null
            } else {
                withContext(Dispatchers.IO) { BitmapFactory.decodeFile(photoFile.absolutePath) }
            }
        }
    }

    /** Copies a small square version of the chosen picture into the app. */
    fun setPhoto(uri: Uri?) {
        if (uri == null) {
            photoFile.delete()
            settings.photoStamp = 0
            photo = null
            return
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { copyPhoto(uri) }
            if (saved) {
                settings.photoStamp = settings.photoStamp + 1
                loadPhoto()
            } else {
                showMessage("That picture could not be opened")
            }
        }
    }

    private fun copyPhoto(uri: Uri): Boolean = runCatching {
        val resolver = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val full = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return@runCatching false
        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, minOf(side, 512), minOf(side, 512), true)
        photoFile.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }.getOrDefault(false)

    // ---- lifecycle --------------------------------------------------------------------------
    /** Music always carries on; video does only if the user allows it. */
    fun onAppStopped() {
        appVisible = false
        // Leaving the app locks the vault again.
        if (!inPip && !pickingFile) closeVault()
        if (!settings.backgroundPlay && !inPip) {
            player.pause()
        } else {
            player.saveProgress()
            // Nobody can see the picture now (screen off or app hidden), so only play the sound.
            if (settings.videoOffInBackground) player.setPictureHidden(true)
        }
        music.save()
    }

    fun onAppStarted() {
        appVisible = true
        player.setPictureHidden(false)
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
        player.saveProgress()
        music.save()
        MediaController.releaseFuture(controller)
        // The players stay alive in PlaybackCore so sound can continue without the screen.
    }
}
