package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.Playlist
import com.ironlogic.veyra.data.SortKey
import com.ironlogic.veyra.data.Track
import com.ironlogic.veyra.data.rememberThumbnail
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.SortButton
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.nav.MusicSection
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The Music tab: songs, albums, artists, folders, playlists, liked, recent and most played. */
@Composable
fun MusicScreen(
    vm: VeyraViewModel,
    actions: LibraryActions,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val shelf = vm.shelf
    val section = vm.musicSection
    val group = vm.musicGroup
    val query = vm.musicQuery.trim()
    val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding)

    BackHandler(enabled = group != null && query.isEmpty()) { vm.musicGroup = null }

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Music",
            color = VeyraColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp),
        )
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(vm.musicQuery, { vm.musicQuery = it }, "Songs, artists, albums", Modifier.weight(1f))
            SortButton(vm.settings.musicSort, vm.settings.musicSortAscending, { key, ascending ->
                vm.settings.musicSort = key
                vm.settings.musicSortAscending = ascending
            })
            IconTap(VIcon.Refresh, {
                vm.refreshLibraries()
                vm.showMessage("Library refreshed")
            })
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(MusicSection.entries, key = { it.name }) { s ->
                VeyraChip(s.label, {
                    vm.musicSection = s
                    vm.musicGroup = null
                }, selected = section == s)
            }
        }

        val listModifier = Modifier.weight(1f).fillMaxWidth()
        when {
            !actions.audioGranted && shelf.tracks.isEmpty() ->
                Notice("Allow access to your music so Veyra can list it.", "Allow access", actions.requestPermission)
            shelf.tracks.isEmpty() ->
                Notice(
                    if (shelf.loading) "Scanning for music..." else "No music found on this device.",
                    "Add a folder",
                    actions.addFolder,
                )
            query.isNotEmpty() -> {
                val found = shelf.tracks.filter {
                    it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
                }
                SongList(vm, sorted(vm, found), listModifier, padding, emptyText = "Nothing matches \"$query\".")
            }
            else -> when (section) {
                MusicSection.Songs -> SongList(vm, sorted(vm, shelf.tracks), listModifier, padding)
                MusicSection.Liked -> SongList(
                    vm, sorted(vm, shelf.likedTracks()), listModifier, padding,
                    emptyText = "Tap the heart on a song to keep it here.",
                )
                // History lists keep their own order.
                MusicSection.Recent -> SongList(
                    vm, shelf.recentTracks(), listModifier, padding, emptyText = "Nothing played yet.",
                )
                MusicSection.Top -> SongList(
                    vm, shelf.mostPlayed(), listModifier, padding, emptyText = "Nothing played yet.",
                )
                MusicSection.Albums, MusicSection.Artists, MusicSection.Folders ->
                    Groups(vm, section, group, listModifier, padding)
                MusicSection.Playlists -> Playlists(vm, group, listModifier, padding)
            }
        }
    }
}

private fun sorted(vm: VeyraViewModel, list: List<Track>): List<Track> {
    val order: Comparator<Track> = when (vm.settings.musicSort) {
        SortKey.Added -> compareBy { it.dateAddedSec }
        SortKey.Name -> compareBy { it.title.lowercase() }
        SortKey.Length -> compareBy { it.durationMs }
        SortKey.Size -> compareBy { it.sizeBytes }
    }
    return list.sortedWith(if (vm.settings.musicSortAscending) order else order.reversed())
}

@Composable
private fun Notice(text: String, button: String, onClick: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text, color = VeyraColors.TextSecondary, fontSize = 13.sp)
            VeyraChip(button, onClick, selected = true)
        }
    }
}

// ---- song lists -------------------------------------------------------------------------------

@Composable
private fun SongList(
    vm: VeyraViewModel,
    songs: List<Track>,
    modifier: Modifier,
    padding: PaddingValues,
    playlist: Playlist? = null,
    emptyText: String = "No songs here.",
    header: (@Composable () -> Unit)? = null,
) {
    LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (header != null) item(key = "header") { header() }
        if (songs.isEmpty()) {
            item(key = "empty") { Text(emptyText, color = VeyraColors.TextMuted, fontSize = 13.sp) }
        } else {
            item(key = "play") {
                Row(
                    Modifier.padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VeyraChip("Play all", { vm.music.play(songs, 0) }, selected = true, icon = VIcon.Play)
                    VeyraChip("Shuffle", { vm.music.shufflePlay(songs) }, icon = VIcon.Shuffle)
                    Text("${songs.size} songs", color = VeyraColors.TextMuted, fontSize = 12.sp)
                }
            }
        }
        items(songs, key = { it.id }) { track ->
            SwipeToQueue({
                vm.music.addToQueue(track)
                vm.showMessage("Added to queue")
            }) {
                SongRow(vm, track, playlist) { vm.music.play(songs, songs.indexOf(track)) }
            }
        }
    }
}

/** Swipe a song to the right to add it to the queue. */
@Composable
private fun SwipeToQueue(onQueue: () -> Unit, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val action = androidx.compose.runtime.rememberUpdatedState(onQueue)
    Box(Modifier.fillMaxWidth()) {
        if (offset.value > 0f) {
            VIconImage(
                VIcon.Queue,
                Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(22.dp),
                VeyraColors.Violet,
            )
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total > 80.dp.toPx()) action.value()
                            scope.launch { offset.animateTo(0f, Motion.spatial()) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, Motion.spatial()) } },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            total = (total + amount).coerceIn(0f, 120.dp.toPx())
                            val target = total
                            scope.launch { offset.snapTo(target) }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

/** Cover art with a music note while there is none. */
@Composable
fun Artwork(track: Track?, modifier: Modifier, corner: Dp = 10.dp, edge: Int = 320) {
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(VeyraColors.accentDiagonal()), contentAlignment = Alignment.Center) {
        VIconImage(VIcon.Music, Modifier.fillMaxSize(0.4f), VeyraColors.OnAccent)
        if (track != null) {
            val image = rememberThumbnail(track.uri, track.thumbKey() + "_$edge", video = false, edge = edge)
            if (image != null) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

/** Three bars that bounce on the song that is playing. */
@Composable
fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Color.White) {
    val heights = if (playing) {
        val transition = rememberInfiniteTransition(label = "bars")
        listOf(
            Triple(0.25f, 0.95f, 480),
            Triple(0.95f, 0.30f, 640),
            Triple(0.35f, 1f, 530),
        ).map { (from, to, time) ->
            val value by transition.animateFloat(
                initialValue = from,
                targetValue = to,
                animationSpec = infiniteRepeatable(tween(time, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$time",
            )
            value
        }
    } else {
        listOf(0.35f, 0.6f, 0.45f)
    }
    Canvas(modifier) {
        val barWidth = size.width / 5f
        heights.forEachIndexed { i, h ->
            drawRoundRect(
                color = color,
                topLeft = Offset(i * barWidth * 2f, size.height * (1f - h)),
                size = Size(barWidth, size.height * h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
private fun SongRow(vm: VeyraViewModel, track: Track, playlist: Playlist?, onClick: () -> Unit) {
    val current = vm.music.current?.id == track.id
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .veyraTouch(shape, bounce = false, onClick = onClick)
            .background(if (current) VeyraColors.Violet.copy(alpha = 0.16f) else Color.Transparent, shape)
            .padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(track, Modifier.size(50.dp), edge = 160)
            if (current) {
                Box(
                    Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayingBars(vm.music.isPlaying, Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (current) VeyraColors.Violet else VeyraColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val length = if (track.durationMs > 0) " · " + Format.time(track.durationMs) else ""
            Text(
                track.artist + length,
                color = VeyraColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val liked = track.id in vm.shelf.liked
        IconTap(
            if (liked) VIcon.Heart else VIcon.HeartOutline,
            { vm.shelf.toggleLike(track) },
            size = 40.dp,
            tint = if (liked) VeyraColors.Pink else VeyraColors.TextMuted,
        )
        SongMenu(vm, track, playlist)
    }
}

@Composable
private fun SongMenu(vm: VeyraViewModel, track: Track, playlist: Playlist?) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun Item(label: String, action: () -> Unit) {
        DropdownMenuItem(text = { Text(label) }, onClick = {
            open = false
            action()
        })
    }
    Box {
        IconTap(VIcon.More, { open = true }, size = 40.dp)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Item("Play next") { vm.music.playNext(track) }
            Item("Add to queue") { vm.music.addToQueue(track) }
            Item("Add to playlist") { vm.playlistTarget = track }
            Item("Go to album") {
                vm.musicSection = MusicSection.Albums
                vm.musicGroup = track.album
                vm.musicQuery = ""
            }
            Item("Go to artist") {
                vm.musicSection = MusicSection.Artists
                vm.musicGroup = track.artist
                vm.musicQuery = ""
            }
            Item("Edit title and artist") { vm.editTarget = track }
            Item("Delete file") { vm.askDelete(track) }
            if (playlist != null) {
                Item("Remove from this playlist") { vm.shelf.removeFromPlaylist(playlist.id, track.id) }
            }
        }
    }
}

// ---- albums, artists, folders -------------------------------------------------------------------

@Composable
private fun Groups(
    vm: VeyraViewModel,
    section: MusicSection,
    open: String?,
    modifier: Modifier,
    padding: PaddingValues,
) {
    val tracks = vm.shelf.tracks
    val groups = remember(tracks, section) {
        tracks.groupBy {
            when (section) {
                MusicSection.Albums -> it.album
                MusicSection.Artists -> it.artist
                else -> it.folder
            }
        }.entries.sortedBy { it.key.lowercase() }.map { it.key to it.value }
    }
    val chosen = groups.firstOrNull { it.first == open }
    if (chosen != null) {
        val songs = if (section == MusicSection.Albums) {
            chosen.second.sortedBy { it.trackNo }
        } else {
            sorted(vm, chosen.second)
        }
        SongList(vm, songs, modifier, padding, header = { GroupHeader(vm, chosen.first, songs.firstOrNull()) })
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = modifier,
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(groups, key = { it.first }) { (name, songs) ->
            val shape = RoundedCornerShape(if (section == MusicSection.Artists) 80.dp else 16.dp)
            Column(
                Modifier.veyraTouch(RoundedCornerShape(16.dp), onClick = { vm.musicGroup = name }),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)) {
                    Artwork(songs.first(), Modifier.fillMaxSize(), corner = 0.dp)
                }
                Text(
                    name,
                    color = VeyraColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text("${songs.size} songs", color = VeyraColors.TextMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun GroupHeader(vm: VeyraViewModel, name: String, cover: Track?) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTap(VIcon.Back, { vm.musicGroup = null })
        Artwork(cover, Modifier.size(72.dp), corner = 16.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            name,
            color = VeyraColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---- playlists ----------------------------------------------------------------------------------

@Composable
private fun Playlists(vm: VeyraViewModel, open: String?, modifier: Modifier, padding: PaddingValues) {
    val shelf = vm.shelf
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    val chosen = shelf.playlists.firstOrNull { it.id.toString() == open }

    if (chosen != null) {
        val songs = shelf.tracksOf(chosen)
        SongList(vm, songs, modifier, padding, playlist = chosen, emptyText = "Add songs from their 3-dot menu.") {
            Column {
                GroupHeader(vm, chosen.name, songs.firstOrNull())
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraChip("Rename", { renaming = chosen })
                    VeyraChip("Delete playlist", {
                        shelf.deletePlaylist(chosen.id)
                        vm.musicGroup = null
                    }, icon = VIcon.Delete)
                }
            }
        }
    } else {
        LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "new") { VeyraChip("New playlist", { creating = true }, selected = true, icon = VIcon.Add) }
            items(shelf.playlists, key = { it.id }) { list ->
                val shape = RoundedCornerShape(16.dp)
                GlassSurface(
                    Modifier.fillMaxWidth().veyraTouch(shape, onClick = { vm.musicGroup = list.id.toString() }),
                    shape,
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(shelf.tracksOf(list).firstOrNull(), Modifier.size(52.dp), edge = 160)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(list.name, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${list.trackIds.size} songs", color = VeyraColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog("New playlist", "", onDismiss = { creating = false }) {
            shelf.createPlaylist(it)
            creating = false
        }
    }
    renaming?.let { list ->
        NameDialog("Rename playlist", list.name, onDismiss = { renaming = null }) {
            shelf.renamePlaylist(list.id, it)
            renaming = null
        }
    }
}

// ---- dialogs ------------------------------------------------------------------------------------

@Composable
private fun DialogBody(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    DialogBody(title, onDismiss) {
        SearchField(name, { name = it }, "Name", Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip("Save", { onSave(name) }, selected = true)
            VeyraChip("Cancel", onDismiss)
        }
    }
}

/** "Add to playlist" and "Edit title and artist", opened from any song menu. */
@Composable
fun MusicDialogs(vm: VeyraViewModel) {
    vm.playlistTarget?.let { track ->
        var name by remember(track.id) { mutableStateOf("") }
        DialogBody("Add to playlist", { vm.playlistTarget = null }) {
            LazyColumn(Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(vm.shelf.playlists, key = { it.id }) { list ->
                    VeyraChip(list.name, {
                        vm.shelf.addToPlaylist(list.id, track)
                        vm.playlistTarget = null
                        vm.showMessage("Added to ${list.name}")
                    }, Modifier.fillMaxWidth())
                }
            }
            SearchField(name, { name = it }, "New playlist name", Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Create and add", {
                    vm.shelf.createPlaylist(name, track)
                    vm.playlistTarget = null
                }, selected = true)
                VeyraChip("Cancel", { vm.playlistTarget = null })
            }
        }
    }
    vm.editTarget?.let { track ->
        var title by remember(track.id) { mutableStateOf(track.title) }
        var artist by remember(track.id) { mutableStateOf(track.artist) }
        DialogBody("Edit details", { vm.editTarget = null }) {
            SearchField(title, { title = it }, "Title", Modifier.fillMaxWidth())
            SearchField(artist, { artist = it }, "Artist", Modifier.fillMaxWidth())
            Text(
                "Shown inside Veyra only. The file is not changed.",
                color = VeyraColors.TextMuted,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Save", {
                    vm.editTrack(track, title, artist)
                    vm.editTarget = null
                }, selected = true)
                VeyraChip("Cancel", { vm.editTarget = null })
            }
        }
    }
}
