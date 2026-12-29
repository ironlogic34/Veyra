package com.ironlogic.veyra.stream

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.data.Comment
import com.ironlogic.veyra.data.Track
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.player.PlaybackCore
import com.ironlogic.veyra.util.StudyLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Another Veyra device. [address] is "ip:port"; [token] is empty until paired. */
data class Peer(val name: String, val address: String, val token: String = "", val uid: String = "")

data class RemoteItem(
    val key: String,
    val title: String,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    /** 0 when the other device runs an older Veyra that does not send it. */
    val addedSec: Long = 0L,
) {
    val isAudio: Boolean get() = key.startsWith("a")
}

/** What we know about the device we are casting to. */
data class Cast(
    val peer: Peer,
    val key: String,
    val title: String,
    val grant: String,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val reconnecting: Boolean,
)

/** Plain blocking calls to a host. Run them off the main thread. */
object StreamApi {
    fun request(url: String, method: String = "GET", body: JSONObject? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 15_000
            connection.requestMethod = method
            if (body != null) {
                val bytes = body.toString().toByteArray()
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Sends a small file (a pin's picture). */
    fun upload(url: String, bytes: ByteArray) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 20_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.outputStream.use { it.write(bytes) }
            if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
        } finally {
            connection.disconnect()
        }
    }

    fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 20_000
            if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    fun comments(array: JSONArray): List<Comment> = (0 until array.length()).map {
        val o = array.getJSONObject(it)
        Comment(o.getLong("p"), o.getString("t"), o.getLong("c"))
    }

    /** ".../media/v12?t=abc" -> ".../comments/v12?t=abc" */
    fun commentsUrl(media: Uri): String = media.toString().replaceFirst("/media/", "/comments/")
}

/** Finding devices, pairing, browsing their libraries and casting to them. */
class StreamHub(private val context: Context, private val core: PlaybackCore) {
    private val scope = MainScope()
    private val prefs = context.getSharedPreferences("veyra_peers", Context.MODE_PRIVATE)

    var saved by mutableStateOf(load())
        private set
    var found by mutableStateOf<List<Peer>>(emptyList())
        private set
    var browsing by mutableStateOf<Peer?>(null)
        private set
    var remoteItems by mutableStateOf<List<RemoteItem>>(emptyList())
        private set
    /** The folder open on the device being browsed; "" is its top. */
    var remoteFolder by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var cast by mutableStateOf<Cast?>(null)
        private set
    /** The casting controls are shrunk into a small bubble. */
    var castBubble by mutableStateOf(false)
    /** Goes up each time another device casts to us, so the screen can open the player. */
    var arrivals by mutableStateOf(0)
        private set

    private var discovery: NsdManager.DiscoveryListener? = null
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var castJob: Job? = null

    // ---- discovery --------------------------------------------------------------------------------

    fun startDiscovery() {
        if (discovery != null) return
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        found = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                scope.launch {
                    waiting.addLast(serviceInfo)
                    resolveNext(nsd)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                scope.launch { found = found.filter { it.name != serviceInfo.serviceName } }
            }
        }
        runCatching {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            discovery = listener
        }
    }

    fun stopDiscovery() {
        val listener = discovery ?: return
        discovery = null
        runCatching { context.getSystemService(NsdManager::class.java).stopServiceDiscovery(listener) }
    }

    /** Android resolves one service at a time. */
    @Suppress("DEPRECATION")
    private fun resolveNext(nsd: NsdManager) {
        if (resolving) return
        val next = waiting.removeFirstOrNull() ?: return
        resolving = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                scope.launch {
                    resolving = false
                    resolveNext(nsd)
                }
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                scope.launch {
                    val ip = serviceInfo.host?.hostAddress
                    val mine = Hosting.running && ip == Hosting.address && serviceInfo.port == Hosting.port
                    if (ip != null && !mine) {
                        val peer = Peer(serviceInfo.serviceName, "$ip:${serviceInfo.port}")
                        found = found.filter { it.name != peer.name } + peer
                        // A paired device may have a new address since last time.
                        saved.firstOrNull { it.name == peer.name && it.address != peer.address }
                            ?.let { remember(it.copy(address = peer.address)) }
                    }
                    resolving = false
                    resolveNext(nsd)
                }
            }
        }
        runCatching { nsd.resolveService(next, listener) }.onFailure { resolving = false }
    }

    // ---- pairing and browsing ---------------------------------------------------------------------

    fun pair(address: String, pin: String, onResult: (Boolean) -> Unit) {
        val clean = address.trim().removePrefix("http://").trim('/')
        val full = if (':' in clean) clean else "$clean:8765"
        scope.launch {
            busy = true
            val peer = withContext(Dispatchers.IO) {
                runCatching {
                    val body = JSONObject().put("pin", pin.trim()).put("name", core.settings.deviceName)
                        .put("uid", core.settings.uid)
                    val answer = StreamApi.request("http://$full/pair", "POST", body)
                    Peer(answer.getString("name"), full, answer.getString("token"), answer.optString("uid"))
                }.getOrNull()
            }
            busy = false
            if (peer != null) {
                remember(peer)
                browse(peer)
            }
            onResult(peer != null)
        }
    }

    fun browse(peer: Peer?) {
        if (peer?.name != browsing?.name) remoteFolder = ""
        browsing = peer
        remoteItems = emptyList()
        if (peer == null) return
        scope.launch {
            busy = true
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val array = StreamApi.request("http://${peer.address}/library?t=${peer.token}").getJSONArray("items")
                    (0 until array.length()).map {
                        val o = array.getJSONObject(it)
                        RemoteItem(
                            o.getString("key"), o.getString("title"), o.getString("folder"),
                            o.getLong("duration"), o.getLong("size"), o.optLong("added"),
                        )
                    }
                }.getOrNull()
            }
            busy = false
            if (items == null) core.notice = "Could not reach ${peer.name}. Is hosting on?"
            else if (browsing == peer) remoteItems = items
        }
    }

    fun forget(peer: Peer) {
        if (peer.uid.isNotEmpty()) core.studySync.unlink(peer.uid)
        saved = saved.filter { it.name != peer.name }
        store()
        if (browsing?.name == peer.name) browse(null)
    }

    /**
     * Stream one item from the device being browsed. [siblings] is the list it was tapped in, so
     * Next and Previous move through that folder.
     */
    fun playItem(item: RemoteItem, siblings: List<RemoteItem> = listOf(item)) {
        val peer = browsing ?: return
        val same = siblings.filter { it.isAudio == item.isAudio }.ifEmpty { listOf(item) }
        val start = same.indexOfFirst { it.key == item.key }.coerceAtLeast(0)
        if (item.isAudio) {
            core.music.play(same.map { remoteTrack(peer, it) }, start)
        } else {
            val queue = same.map { remoteVideo(peer, it) }
            core.video.play(queue[start], queue)
            arrivals++
        }
    }

    private fun mediaUrl(peer: Peer, key: String) = Uri.parse("http://${peer.address}/media/$key?t=${peer.token}")

    private fun remoteTrack(peer: Peer, item: RemoteItem) = Track(
        "${peer.name}/${item.key}".hashCode().toLong(), mediaUrl(peer, item.key), item.title, peer.name,
        "Streaming", -1L, "Streaming", item.durationMs, item.sizeBytes, 0L,
    )

    /** The same id a lecture or pin of this file has, so they find each other. */
    private fun remoteVideoId(uid: String?, fallback: String, key: String): Long {
        val mediaId = key.drop(1).toLongOrNull()
        return if (uid.isNullOrEmpty() || mediaId == null) "$fallback/$key".hashCode().toLong()
        else StudyLogic.remoteId(uid, mediaId)
    }

    private fun remoteVideo(peer: Peer, item: RemoteItem) = VideoItem(
        remoteVideoId(peer.uid, peer.name, item.key), mediaUrl(peer, item.key), item.title,
        "Streaming", item.durationMs, item.sizeBytes, 0L,
    )

    fun playRemote(
        url: Uri,
        key: String,
        source: String,
        title: String,
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        val id = remoteVideoId(core.studySync.uidAt(url.encodedAuthority.orEmpty()), source, key)
        if (key.startsWith("a")) {
            val track = Track(id, url, title, source, "Streaming", -1L, "Streaming", durationMs, 0L, 0L)
            core.music.play(listOf(track), 0)
            if (positionMs > 0) core.music.seekTo(positionMs)
        } else {
            val item = VideoItem(id, url, title, "Streaming", durationMs, 0L, 0L)
            core.video.play(item, listOf(item))
            if (positionMs > 0) core.video.seekTo(positionMs)
            arrivals++
        }
    }

    // ---- casting ------------------------------------------------------------------------------------

    /** Sends a file on this device to another one. Hosting must be on so it can fetch the file. */
    fun startCast(peer: Peer, key: String, title: String, positionMs: Long) {
        if (!Hosting.running) {
            core.notice = "Turn on hosting on this device first (Stream tab)"
            return
        }
        val grant = Hosting.newToken()
        Hosting.grants[grant] = key
        val first = Cast(peer, key, title, grant, positionMs, 0L, true, false)
        cast = first
        castBubble = false
        castJob?.cancel()
        castJob = scope.launch {
            if (!withContext(Dispatchers.IO) { send(first) }) {
                core.notice = "Could not cast to ${peer.name}. Is hosting on there?"
                endCast()
                return@launch
            }
            core.video.pause()
            core.music.pause()
            var misses = 0
            while (cast != null) {
                delay(1_000)
                val now = cast ?: break
                val status = withContext(Dispatchers.IO) {
                    runCatching { StreamApi.request("http://${peer.address}/status?t=${peer.token}") }.getOrNull()
                }
                if (cast == null) break
                misses = if (status == null) misses + 1 else 0
                if (misses >= 20) {
                    core.notice = "Lost ${peer.name}. Casting stopped."
                    endCast()
                    break
                }
                if (status == null) {
                    cast = now.copy(reconnecting = true)
                } else if (now.reconnecting && status.optString("title") != now.title) {
                    // It came back but lost the video: send it again from the remembered position.
                    if (withContext(Dispatchers.IO) { send(now) }) cast = now.copy(reconnecting = false)
                } else {
                    cast = now.copy(
                        positionMs = status.optLong("position"),
                        durationMs = status.optLong("duration"),
                        playing = status.optBoolean("playing"),
                        reconnecting = false,
                    )
                }
            }
        }
    }

    private fun send(c: Cast): Boolean = runCatching {
        val body = JSONObject().put("key", c.key).put("title", c.title).put("grant", c.grant)
            .put("port", Hosting.port).put("position", c.positionMs)
        StreamApi.request("http://${c.peer.address}/cast?t=${c.peer.token}", "POST", body)
    }.isSuccess

    fun control(action: String, value: Long = 0L) {
        val peer = cast?.peer ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("action", action).put("value", value)
                StreamApi.request("http://${peer.address}/control?t=${peer.token}", "POST", body)
            }
        }
    }

    fun endCast() {
        cast?.let { Hosting.grants.remove(it.grant) }
        cast = null
        castJob?.cancel()
    }

    fun stopCast() {
        control("stop")
        endCast()
    }

    // ---- saved devices ------------------------------------------------------------------------------

    private fun remember(peer: Peer) {
        // The same device keeps its id even if it was renamed; old entries without one go by name.
        saved = saved.filter { it.name != peer.name && (peer.uid.isEmpty() || it.uid != peer.uid) } + peer
        store()
    }

    private fun load(): List<Peer> = try {
        val array = JSONArray(prefs.getString("peers", "[]"))
        (0 until array.length()).map {
            val o = array.getJSONObject(it)
            Peer(o.getString("n"), o.getString("a"), o.getString("t"), o.optString("u"))
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun store() {
        val array = JSONArray()
        saved.forEach {
            array.put(JSONObject().put("n", it.name).put("a", it.address).put("t", it.token).put("u", it.uid))
        }
        prefs.edit().putString("peers", array.toString()).apply()
    }
}
