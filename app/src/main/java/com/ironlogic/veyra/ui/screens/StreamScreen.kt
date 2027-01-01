package com.ironlogic.veyra.ui.screens

import com.ironlogic.veyra.stream.DeviceSaver
import com.ironlogic.veyra.data.MediaKind
import com.ironlogic.veyra.data.SortKey
import com.ironlogic.veyra.stream.RemoteItem
import com.ironlogic.veyra.ui.components.SortButton
import com.ironlogic.veyra.util.FolderPath
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.stream.HostService
import com.ironlogic.veyra.stream.Hosting
import com.ironlogic.veyra.stream.Peer
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format

/** V2: host this device, or browse and play what a paired device shares. */
@Composable
fun StreamScreen(vm: VeyraViewModel, bottomPadding: Dp, modifier: Modifier = Modifier, wide: Boolean = false) {
    val stream = vm.stream
    var pairing by remember { mutableStateOf<String?>(null) } // address waiting for a PIN
    val browsing = stream.browsing

    DisposableEffect(Unit) {
        stream.startDiscovery()
        onDispose { stream.stopDiscovery() }
    }
    // Back goes up one folder first, then leaves the device.
    val goBack = {
        if (stream.remoteFolder.isEmpty()) stream.browse(null)
        else stream.remoteFolder = FolderPath.parent(stream.remoteFolder)
    }
    BackHandler(enabled = browsing != null) { goBack() }

    if (wide) {
        StreamWide(vm, goBack, { pairing = it }, modifier)
    } else {
        Column(modifier.fillMaxSize()) {
            StreamTitle(browsing, goBack, Modifier.padding(start = 16.dp, top = 10.dp))
            if (browsing != null) {
                RemoteLibrary(vm, browsing, bottomPadding, Modifier.weight(1f))
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "host") { HostCard(vm) }
                    item(key = "shared") { SharedFoldersCard(vm) }
                    item(key = "devices") { DevicesCard(vm) { pairing = it } }
                }
            }
        }
    }

    pairing?.let { address ->
        var pin by remember(address) { mutableStateOf("") }
        var host by remember(address) { mutableStateOf(address) }
        Dialog(onDismissRequest = { pairing = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Pair a device", color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                SearchField(host, { host = it }, "Address, e.g. 192.168.1.5:8765", Modifier.fillMaxWidth())
                SearchField(pin, { pin = it }, "PIN shown on that device", Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraChip(if (stream.busy) "Pairing..." else "Pair", {
                        stream.pair(host, pin) { ok ->
                            if (ok) pairing = null
                            else vm.showMessage("Pairing failed. Check the address and PIN.")
                        }
                    }, selected = true, enabled = !stream.busy && host.isNotBlank() && pin.length >= 6)
                    VeyraChip("Cancel", { pairing = null })
                }
            }
        }
    }
}

@Composable
private fun StreamTitle(browsing: Peer?, goBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (browsing != null) IconTap(VIcon.Back, { goBack() })
        Text(
            browsing?.name ?: "Stream",
            color = VeyraColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Tablet: a big area on the left (the player while something streams, otherwise this device's
 * hosting controls) and the other devices and their files in a panel on the right.
 */
@Composable
private fun StreamWide(vm: VeyraViewModel, goBack: () -> Unit, onPair: (String) -> Unit, modifier: Modifier) {
    val stream = vm.stream
    val browsing = stream.browsing
    val playing = vm.player.current?.takeIf { it.uri.scheme == "http" }
    var showThisDevice by remember { mutableStateOf(false) }

    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (playing != null) {
                // Leaving the page pauses; going fullscreen keeps playing.
                DisposableEffect(Unit) {
                    onDispose { if (!vm.fullscreen && !vm.inPip) vm.player.pause() }
                }
                VideoPlayerBox(
                    vm = vm,
                    fullscreen = false,
                    onToggleFullscreen = { vm.fullscreen = true },
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)),
                )
            } else {
                Row(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.weight(1f)) { HostCard(vm) }
                    Box(Modifier.weight(1f)) { SharedFoldersCard(vm) }
                }
            }
        }
        GlassSurface(Modifier.width(360.dp).fillMaxHeight(), RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
                StreamTitle(browsing, goBack, Modifier.padding(horizontal = 14.dp))
                if (playing != null) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraChip("Devices", { showThisDevice = false }, selected = !showThisDevice)
                        VeyraChip("This device", { showThisDevice = true }, selected = showThisDevice)
                    }
                }
                when {
                    playing != null && showThisDevice -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HostCard(vm)
                        SharedFoldersCard(vm)
                    }
                    browsing != null -> RemoteLibrary(vm, browsing, 14.dp, Modifier.fillMaxSize())
                    else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                        DevicesCard(vm, onPair)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardBox(title: String, subtitle: String, content: @Composable () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(title, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = VeyraColors.TextMuted, fontSize = 12.sp)
            }
            content()
        }
    }
}

private fun setHosting(context: Context, on: Boolean) {
    val intent = Intent(context, HostService::class.java)
    if (on) ContextCompat.startForegroundService(context, intent) else context.stopService(intent)
}

@Composable
private fun HostCard(vm: VeyraViewModel) {
    val context = LocalContext.current
    // The notification is useful but hosting works even if it is refused.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        setHosting(context, true)
    }
    CardBox("Host this device", "Off until you turn it on. Use it only on Wi-Fi you trust: traffic is not encrypted.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (Hosting.running) "Hosting" else "Off",
                color = if (Hosting.running) VeyraColors.Violet else VeyraColors.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = Hosting.running,
                onCheckedChange = { on ->
                    if (on && Build.VERSION.SDK_INT >= 33) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        setHosting(context, on)
                    }
                },
                colors = SwitchDefaults.colors(checkedTrackColor = VeyraColors.Violet),
            )
        }
        if (Hosting.running) {
            Text(
                if (Hosting.address.isEmpty()) "No Wi-Fi address found. Connect to Wi-Fi or a hotspot."
                else "Address  ${Hosting.address}:${Hosting.port}",
                color = VeyraColors.TextPrimary,
                fontSize = 15.sp,
            )
            Text("PIN  ${Hosting.pin}", color = VeyraColors.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        SearchField(
            vm.settings.deviceName,
            { vm.settings.deviceName = it.take(40) },
            "This device's name",
            Modifier.fillMaxWidth(),
        )
        VeyraChip("Forget all paired devices", {
            Hosting.forgetDevices(context)
            vm.studySync.unlinkAll()
            vm.showMessage("Paired devices removed")
        })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharedFoldersCard(vm: VeyraViewModel) {
    val settings = vm.settings
    val folders = remember(vm.videos, vm.shelf.tracks) {
        (vm.videos.map { it.folder } + vm.shelf.tracks.map { it.folder }).distinct().sorted()
    }
    CardBox("Shared folders", "Paired devices see only the folders you tick here.") {
        if (folders.isEmpty()) Text("No folders found yet.", color = VeyraColors.TextMuted, fontSize = 13.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            folders.forEach { folder ->
                val on = folder in settings.sharedFolders
                VeyraChip(folder, {
                    settings.sharedFolders =
                        if (on) settings.sharedFolders - folder else settings.sharedFolders + folder
                }, selected = on, icon = if (on) VIcon.Check else VIcon.Folder)
            }
        }
    }
}

@Composable
private fun DevicesCard(vm: VeyraViewModel, onPair: (String) -> Unit) {
    val stream = vm.stream
    CardBox("Devices", "Turn hosting on over there, then pair once with its PIN.") {
        stream.saved.forEach { peer ->
            DeviceRow(peer.name, "Paired · ${peer.address}", { stream.browse(peer) }) {
                IconTap(VIcon.Close, { stream.forget(peer) }, size = 36.dp)
            }
        }
        stream.found.filter { f -> stream.saved.none { it.name == f.name } }.forEach { peer ->
            DeviceRow(peer.name, "Found nearby · ${peer.address}", { onPair(peer.address) }) {}
        }
        VeyraChip("Add by address", { onPair("") }, icon = VIcon.Add)
    }
}

@Composable
private fun DeviceRow(name: String, detail: String, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .veyraTouch(RoundedCornerShape(14.dp), bounce = false, onClick = onClick)
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VIconImage(VIcon.Stream, Modifier.size(22.dp), VeyraColors.Violet)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(detail, color = VeyraColors.TextMuted, fontSize = 12.sp)
        }
        trailing()
    }
}

/** The other device's shared files, folder by folder, with videos and audio kept apart. */
@Composable
private fun RemoteLibrary(vm: VeyraViewModel, peer: Peer, bottomPadding: Dp, modifier: Modifier) {
    val stream = vm.stream
    val settings = vm.settings
    val context = LocalContext.current
    // Saving works either way; the answer only decides whether the notification shows.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var query by remember(peer.name) { mutableStateOf("") }
    val kind = settings.remoteKind
    val all = stream.remoteItems
    val ofKind = all.filter {
        kind == MediaKind.All || (kind == MediaKind.Audio) == it.isAudio
    }
    val path = stream.remoteFolder
    val searching = query.isNotBlank()
    val folders = if (searching) emptyList() else {
        FolderPath.children(ofKind.map { it.folder }, path).sortedBy { it.first.lowercase() }
    }
    val order: Comparator<RemoteItem> = when (settings.remoteSort) {
        SortKey.Added -> compareBy { it.addedSec }
        SortKey.Name -> compareBy { it.title.lowercase() }
        SortKey.Length -> compareBy { it.durationMs }
        SortKey.Size -> compareBy { it.sizeBytes }
    }
    val files = ofKind
        .filter { if (searching) it.title.contains(query, true) || it.folder.contains(query, true) else it.folder == path }
        .sortedWith(if (settings.remoteSortAscending) order else order.reversed())
    val videos = files.filter { !it.isAudio }
    val songs = files.filter { it.isAudio }

    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(query, { query = it }, "Search ${peer.name}", Modifier.weight(1f))
            SortButton(
                key = settings.remoteSort,
                ascending = settings.remoteSortAscending,
                onPick = { key, ascending ->
                    settings.remoteSort = key
                    settings.remoteSortAscending = ascending
                },
            )
            IconTap(VIcon.Refresh, { stream.browse(peer) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MediaKind.entries.forEach { option ->
                val count = when (option) {
                    MediaKind.All -> all.size
                    MediaKind.Videos -> all.count { !it.isAudio }
                    MediaKind.Audio -> all.count { it.isAudio }
                }
                VeyraChip("${option.label} $count", { settings.remoteKind = option }, selected = kind == option)
            }
        }
        if (!searching && path.isNotEmpty()) {
            Text(path.replace("/", "  ›  "), color = VeyraColors.TextSecondary, fontSize = 12.sp)
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (folders.isEmpty() && files.isEmpty()) {
                item(key = "none") {
                    Text(
                        when {
                            stream.busy -> "Loading..."
                            searching -> "Nothing matches."
                            else -> "Nothing is shared here."
                        },
                        color = VeyraColors.TextMuted,
                        fontSize = 13.sp,
                    )
                }
            }
            items(folders, key = { "dir:${it.first}" }) { (folder, count) ->
                RemoteRow(
                    icon = VIcon.Folder,
                    title = folder.substringAfterLast('/'),
                    detail = if (count == 1) "1 file" else "$count files",
                ) { stream.remoteFolder = folder }
            }
            listOf("Videos" to videos, "Audio" to songs).forEach { (label, group) ->
                if (group.isEmpty()) return@forEach
                if (kind == MediaKind.All) {
                    item(key = "head:$label") {
                        Text(label, color = VeyraColors.Violet, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                items(group, key = { it.key }) { item ->
                    val saving = DeviceSaver.stateOf(item)
                    val copying = saving != null
                    val facts = buildList {
                        if (item.durationMs > 0) add(Format.time(item.durationMs))
                        if (item.sizeBytes > 0) add(Format.size(item.sizeBytes))
                        if (searching) add(item.folder)
                        if (saving != null) add(if (saving < 0) "Waiting" else "Saving $saving%")
                    }
                    RemoteRow(
                        icon = if (item.isAudio) VIcon.Music else VIcon.Play,
                        title = item.title,
                        detail = facts.joinToString(" · "),
                        trailing = {
                            IconTap(
                                if (copying) VIcon.Close else VIcon.Download,
                                {
                                    if (copying) {
                                        DeviceSaver.cancel(item)
                                    } else {
                                        // The progress notification needs permission on Android 13+.
                                        if (Build.VERSION.SDK_INT >= 33) {
                                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        DeviceSaver.save(context, peer, item, vm::showMessage)
                                    }
                                },
                                size = 40.dp,
                            )
                        },
                    ) { stream.playItem(item, group) }
                }
            }
        }
    }
}

@Composable
private fun RemoteRow(
    icon: VIcon,
    title: String,
    detail: String,
    trailing: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .veyraTouch(RoundedCornerShape(14.dp), bounce = false, onClick = onClick)
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VIconImage(icon, Modifier.size(20.dp), VeyraColors.Violet)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = VeyraColors.TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = VeyraColors.TextMuted, fontSize = 12.sp)
        }
        trailing()
    }
}

/** Choose which paired device receives what is playing. */
@Composable
fun CastDialog(vm: VeyraViewModel) {
    if (!vm.castPickerOpen) return
    Dialog(onDismissRequest = { vm.castPickerOpen = false }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Cast to", color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (vm.stream.saved.isEmpty()) {
                Text("Pair a device in the Stream tab first.", color = VeyraColors.TextSecondary, fontSize = 13.sp)
            }
            vm.stream.saved.forEach { peer ->
                VeyraChip(peer.name, { vm.castCurrent(peer) }, Modifier.fillMaxWidth(), icon = VIcon.Stream)
            }
            if (!Hosting.running) {
                Text(
                    "Hosting must be on here and on the other device.",
                    color = VeyraColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
            VeyraChip("Cancel", { vm.castPickerOpen = false })
        }
    }
}

/**
 * Sender-side remote control, shown while casting. It shrinks into a small bubble (the arrow, a
 * swipe up, or a few seconds without touching it) so it never sits on top of the app.
 */
@Composable
fun CastBar(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    val cast = vm.stream.cast ?: return
    var drag by remember { mutableStateOf<Float?>(null) }
    var touched by remember { mutableIntStateOf(0) }
    val skip = vm.settings.skipStepSec * 1000L
    val bubble = vm.stream.castBubble
    LaunchedEffect(bubble, touched, cast.key) {
        if (!bubble) {
            delay(8_000)
            vm.stream.castBubble = true
        }
    }
    Box(modifier.fillMaxWidth().animateContentSize(), contentAlignment = Alignment.TopEnd) {
        if (bubble) {
            GlassSurface(Modifier.size(48.dp), CircleShape, borderColor = VeyraColors.Violet) {
                IconTap(
                    VIcon.Stream,
                    { vm.stream.castBubble = false },
                    Modifier.align(Alignment.Center),
                    tint = VeyraColors.Violet,
                )
            }
        } else {
            GlassSurface(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectVerticalDragGestures { _, amount -> if (amount < -6f) vm.stream.castBubble = true }
                },
                RoundedCornerShape(22.dp),
            ) {
                Column(Modifier.background(VeyraColors.BgRaised.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        cast.title,
                        color = VeyraColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (cast.reconnecting) "Reconnecting to ${cast.peer.name}..."
                        else "On ${cast.peer.name} · ${Format.time(cast.positionMs)} / ${Format.time(cast.durationMs)}",
                        color = VeyraColors.TextMuted,
                        fontSize = 12.sp,
                    )
                    if (cast.durationMs > 0) {
                        Slider(
                            value = drag ?: (cast.positionMs.toFloat() / cast.durationMs).coerceIn(0f, 1f),
                            onValueChange = { drag = it; touched++ },
                            onValueChangeFinished = {
                                drag?.let { vm.stream.control("seek", (it * cast.durationMs).toLong()) }
                                drag = null
                            },
                            colors = SliderDefaults.colors(thumbColor = VeyraColors.Violet, activeTrackColor = VeyraColors.Violet),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        IconTap(VIcon.Replay, {
                            vm.stream.control("seek", (cast.positionMs - skip).coerceAtLeast(0L))
                            touched++
                        }, size = 40.dp)
                        IconTap(if (cast.playing) VIcon.Pause else VIcon.Play, {
                            vm.stream.control("toggle")
                            touched++
                        }, size = 40.dp)
                        IconTap(VIcon.Forward, {
                            vm.stream.control("seek", cast.positionMs + skip)
                            touched++
                        }, size = 40.dp)
                        Spacer(Modifier.weight(1f))
                        VeyraChip("Hide", { vm.stream.castBubble = true }, icon = VIcon.ChevronUp)
                        Spacer(Modifier.width(8.dp))
                        VeyraChip("Stop", { vm.stream.stopCast() }, icon = VIcon.Close)
                    }
                }
            }
        }
    }
}
