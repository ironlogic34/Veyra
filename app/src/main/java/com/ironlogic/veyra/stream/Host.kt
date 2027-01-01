package com.ironlogic.veyra.stream

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import com.ironlogic.veyra.MainActivity
import com.ironlogic.veyra.data.DetailsStore
import com.ironlogic.veyra.data.Comment
import com.ironlogic.veyra.data.LibraryLoader
import com.ironlogic.veyra.data.MusicLibrary
import com.ironlogic.veyra.data.Track
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.player.PlaybackCore
import com.ironlogic.veyra.util.HttpRange
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

const val SERVICE_TYPE = "_veyra._tcp."
private const val PORT = 8765

/** What the screens show about hosting on this device. */
object Hosting {
    var running by mutableStateOf(false)
    var pin by mutableStateOf("")
    var address by mutableStateOf("")
    var port = PORT

    /** One-file passes handed out for casting: token -> item key. */
    val grants = ConcurrentHashMap<String, String>()

    private val random = SecureRandom()

    fun newToken(): String = ByteArray(24).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun newPin() {
        pin = (100_000 + random.nextInt(900_000)).toString()
    }

    fun forgetDevices(context: Context) =
        context.getSharedPreferences("veyra_host", Context.MODE_PRIVATE).edit().clear().apply()

    fun localAddress(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("ap")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                ?.hostAddress.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}

private class Request(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val raw: ByteArray,
    val from: String,
) {
    val body: String get() = String(raw, Charsets.UTF_8)
}

/**
 * A very small web server for your own devices on the same Wi-Fi. A device pairs once with the
 * PIN shown here and gets a long random token; only folders marked as shared are visible.
 * Traffic is not encrypted, so host only on networks you trust.
 */
class HostServer(private val context: Context) {
    private val core = PlaybackCore.get(context)
    private val tokens = context.getSharedPreferences("veyra_host", Context.MODE_PRIVATE)
    private val pool = Executors.newFixedThreadPool(8)
    private val main = Handler(Looper.getMainLooper())
    private var socket: ServerSocket? = null

    private var failures = 0
    private var lockedUntil = 0L

    private var videos: List<VideoItem> = emptyList()
    private var tracks: List<Track> = emptyList()
    private var loadedAt = 0L

    fun start(): Int {
        val server = try {
            ServerSocket(PORT)
        } catch (_: Exception) {
            ServerSocket(0) // the usual port is busy
        }
        socket = server
        Thread {
            while (!server.isClosed) {
                try {
                    val client = server.accept()
                    pool.execute { serve(client) }
                } catch (_: Exception) {
                    // Closed, or one bad connection.
                }
            }
        }.start()
        return server.localPort
    }

    fun stop() {
        runCatching { socket?.close() }
        pool.shutdownNow()
        Hosting.grants.clear()
    }

    private fun serve(client: Socket) {
        client.use { s ->
            try {
                s.soTimeout = 20_000
                val from = s.inetAddress
                // Only devices on the local network.
                if (!from.isSiteLocalAddress && !from.isLoopbackAddress && !from.isLinkLocalAddress) return
                val request = read(s.getInputStream(), from.hostAddress.orEmpty()) ?: return
                route(request, s.getOutputStream())
            } catch (_: Exception) {
                // The other side went away (normal when a player seeks).
            }
        }
    }

    private fun read(input: InputStream, from: String): Request? {
        fun line(): String? {
            val bytes = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) return null
                if (b == '\n'.code) return bytes.toString("UTF-8").trimEnd('\r')
                if (bytes.size() > 4_000) return null
                bytes.write(b)
            }
        }
        val first = line()?.split(' ') ?: return null
        if (first.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val header = line() ?: return null
            if (header.isEmpty()) break
            if (headers.size > 60) return null
            headers[header.substringBefore(':').trim().lowercase()] = header.substringAfter(':').trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val target = first[1]
        val query = target.substringAfter('?', "")
            .split('&')
            .filter { '=' in it }
            .associate { it.substringBefore('=') to Uri.decode(it.substringAfter('=')) }
        // Only a paired device may send something large, and only to be synced.
        val syncing = target.startsWith("/sync") || target.startsWith("/pinimage/")
        val limit = if (syncing && fullyPaired(query["t"].orEmpty())) 8_000_000 else 16_000
        if (length !in 0..limit) return null
        val body = ByteArray(length)
        var done = 0
        while (done < length) {
            val n = input.read(body, done, length - done)
            if (n < 0) return null
            done += n
        }
        return Request(first[0], target.substringBefore('?'), query, headers, body, from)
    }

    /** A device that paired with the PIN (not one that only holds a study pass). */
    private fun fullyPaired(token: String): Boolean {
        val entry = tokens.getString(token, null) ?: return false
        return token.isNotEmpty() && !entry.startsWith("study|")
    }

    private fun route(r: Request, out: OutputStream) {
        val parts = r.path.trim('/').split('/')
        val what = parts.firstOrNull().orEmpty()
        val key = parts.getOrNull(1).orEmpty()
        if (what == "pair" && r.method == "POST") return pair(r, out)

        val token = r.query["t"].orEmpty()
        val paired = fullyPaired(token)
        val granted = token.isNotEmpty() && Hosting.grants[token] == key && (what == "media" || what == "comments")
        // A study pass opens the files that are in Study, and nothing else.
        val studyPass = token.isNotEmpty() && !paired && tokens.contains(token) &&
            (what == "media" || what == "comments") && isStudyFile(key)
        if (!paired && !granted && !studyPass) return reply(out, 401, JSONObject().put("error", "not paired"))

        when {
            what == "sync" && r.method == "POST" -> sync(r, token, out)
            what == "pinimage" -> pinImage(key, r, out)
            what == "library" -> reply(out, 200, library())
            what == "media" -> media(key, r, out)
            what == "comments" && (granted || shared(key)) -> comments(key, r, out)
            what == "status" -> reply(out, 200, status())
            what == "control" && r.method == "POST" -> control(JSONObject(r.body), out)
            what == "cast" && r.method == "POST" -> receive(JSONObject(r.body), r.from, out)
            else -> reply(out, 404, JSONObject().put("error", "not found"))
        }
    }

    @Synchronized
    private fun pair(r: Request, out: OutputStream) {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) return reply(out, 429, JSONObject().put("error", "wait a minute"))
        val body = JSONObject(r.body)
        if (body.optString("pin") != Hosting.pin) {
            if (++failures >= 5) {
                // Guessing protection: pause, then use a new PIN.
                failures = 0
                lockedUntil = now + 60_000L
                main.post { Hosting.newPin() }
            }
            return reply(out, 401, JSONObject().put("error", "wrong PIN"))
        }
        failures = 0
        val token = Hosting.newToken()
        val uid = body.optString("uid").take(64)
        val entry = "$uid|${body.optString("name").take(60)}"
        val edit = tokens.edit()
        // One pass per device: pairing again replaces the old one.
        if (uid.isNotEmpty()) {
            tokens.all.filterValues { (it as? String)?.startsWith("$uid|") == true }.keys.forEach { edit.remove(it) }
        }
        edit.putString(token, entry).apply()
        reply(
            out, 200,
            JSONObject().put("token", token).put("name", core.settings.deviceName).put("uid", core.settings.uid),
        )
    }

    // ---- study sync ------------------------------------------------------------------------------

    /** The study data belongs to the main thread, so work on it happens there. */
    private fun <T> onMain(block: () -> T): T {
        val task = FutureTask(Callable { block() })
        main.post(task)
        return task.get(10, TimeUnit.SECONDS)
    }

    private fun isStudyFile(key: String): Boolean {
        if (!key.startsWith("v")) return false
        val id = key.drop(1).toLongOrNull() ?: return false
        val me = core.settings.uid
        return onMain { core.study.lectures.any { it.owner == me && it.mediaId == id } }
    }

    private fun sync(r: Request, token: String, out: OutputStream) {
        val body = JSONObject(r.body)
        // Who is asking comes from the pairing, not from what the request claims.
        val entry = tokens.getString(token, "").orEmpty()
        val uid = entry.substringBefore('|')
        val name = entry.substringAfter('|')
        val back = body.optJSONObject("back")
        val hidden = DetailsStore(context).privateIds()
        val answer = onMain {
            core.studySync.noteSynced(name)
            if (back != null) {
                val port = back.optInt("port")
                if (port in 1..65_535) {
                    core.studySync.link(Peer(name, "${r.from}:$port", back.optString("token"), uid))
                }
            }
            val data = body.optJSONObject("data")
            val result = JSONObject()
            if (data != null) {
                core.study.merge(data)
                result.put("data", core.study.export(hidden))
            } else {
                result.put("same", body.optString("digest") == core.study.digest(hidden))
            }
            val want = JSONArray()
            core.study.missingImages().forEach { want.put(it) }
            result.put("want", want)
        }
        reply(out, 200, answer)
    }

    private fun pinImage(key: String, r: Request, out: OutputStream) {
        val id = key.toLongOrNull() ?: return reply(out, 404, JSONObject())
        if (r.method == "POST") {
            // Only pictures of pins we know about are accepted.
            if (id !in onMain { core.study.missingImages() }) return reply(out, 200, JSONObject())
            core.study.writeImage(id, r.raw)
            main.post { core.study.noteImagesArrived() }
            return reply(out, 200, JSONObject())
        }
        val bytes = core.study.imageBytes(id) ?: return reply(out, 404, JSONObject())
        out.write(
            "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                .toByteArray(),
        )
        out.write(bytes)
        out.flush()
    }

    // ---- what is shared -------------------------------------------------------------------------

    @Synchronized
    private fun refresh() {
        if (System.currentTimeMillis() - loadedAt < 30_000L) return
        val folders = core.settings.extraFolders
        val details = DetailsStore(context)
        videos = LibraryLoader.load(context, folders).map { details.apply(it) }
        tracks = MusicLibrary.load(context, false, folders)
        loadedAt = System.currentTimeMillis()
    }

    private fun uriOf(key: String, onlyShared: Boolean): Uri? {
        refresh()
        val id = key.drop(1).toLongOrNull() ?: return null
        val folders = core.settings.sharedFolders
        return when (key.firstOrNull()) {
            // Adding a video to Study shares that one file with paired devices, unless it is private.
            'v' -> videos.firstOrNull {
                it.id == id && (!onlyShared || ("${it.id}" !in core.settings.vaultIds && it.shareable && (it.folder in folders || isStudyFile(key)))))
            }?.uri
            'a' -> tracks.firstOrNull { it.id == id && (!onlyShared || it.folder in folders) }?.uri
            else -> null
        }
    }

    private fun shared(key: String) = uriOf(key, onlyShared = true) != null

    private fun library(): JSONObject {
        refresh()
        val folders = core.settings.sharedFolders
        val items = JSONArray()
        fun add(key: String, title: String, folder: String, duration: Long, size: Long, added: Long) {
            items.put(
                JSONObject().put("key", key).put("title", title).put("folder", folder)
                    .put("duration", duration).put("size", size).put("added", added),
            )
        }
        videos.filter { it.folder in folders && it.shareable && "${it.id}" !in core.settings.vaultIds }.forEach { add("v${it.id}", it.title, it.folder, it.durationMs, it.sizeBytes, it.dateAddedSec) }
        tracks.filter { it.folder in folders }.forEach { add("a${it.id}", it.title, it.folder, it.durationMs, it.sizeBytes, it.dateAddedSec) }
        return JSONObject().put("name", core.settings.deviceName).put("items", items)
    }

    private fun media(key: String, r: Request, out: OutputStream) {
        val granted = Hosting.grants[r.query["t"].orEmpty()] == key
        val uri = uriOf(key, onlyShared = !granted) ?: return reply(out, 404, JSONObject())
        context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
            val size = file.statSize
            val range = HttpRange.resolve(r.headers["range"], size)
            if (size <= 0 || range == null) return reply(out, 416, JSONObject())
            val partial = r.headers["range"] != null
            val length = range.last - range.first + 1
            val head = StringBuilder()
                .append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                .append("Content-Type: ${context.contentResolver.getType(uri) ?: "application/octet-stream"}\r\n")
                .append("Content-Length: $length\r\n")
                .append("Accept-Ranges: bytes\r\n")
            if (partial) head.append("Content-Range: bytes ${range.first}-${range.last}/$size\r\n")
            head.append("Connection: close\r\n\r\n")
            out.write(head.toString().toByteArray())

            FileInputStream(file.fileDescriptor).use { stream ->
                val channel = stream.channel
                channel.position(range.first)
                val buffer = ByteBuffer.allocate(64 * 1024)
                var left = length
                while (left > 0) {
                    buffer.clear()
                    buffer.limit(minOf(left, buffer.capacity().toLong()).toInt())
                    val n = channel.read(buffer)
                    if (n <= 0) break
                    out.write(buffer.array(), 0, n)
                    left -= n
                }
            }
        }
    }

    private fun comments(key: String, r: Request, out: OutputStream) {
        val id = key.drop(1).toLongOrNull() ?: return reply(out, 404, JSONObject())
        synchronized(core.notes) {
            var list = core.notes.comments(id)
            if (r.method == "POST") {
                val body = JSONObject(r.body)
                val text = body.optString("t").trim().take(500)
                if (text.isNotEmpty() && list.size < 500) {
                    list = list + Comment(body.optLong("p"), text, System.currentTimeMillis())
                    core.notes.setComments(id, list)
                }
            } else if (r.method == "DELETE") {
                val created = r.query["c"]?.toLongOrNull()
                list = list.filter { it.createdAt != created }
                core.notes.setComments(id, list)
            }
            val array = JSONArray()
            list.forEach { array.put(JSONObject().put("p", it.positionMs).put("t", it.text).put("c", it.createdAt)) }
            reply(out, 200, JSONObject().put("comments", array))
        }
    }

    // ---- being controlled ------------------------------------------------------------------------

    private fun status(): JSONObject {
        val music = core.active === core.music.exo
        return JSONObject()
            .put("title", (if (music) core.music.current?.title else core.video.current?.title).orEmpty())
            .put("position", if (music) core.music.positionMs else core.video.positionMs)
            .put("duration", if (music) core.music.durationMs else core.video.durationMs)
            .put("playing", if (music) core.music.isPlaying else core.video.isPlaying)
    }

    private fun control(body: JSONObject, out: OutputStream) {
        val action = body.optString("action")
        val value = body.optLong("value")
        main.post {
            val music = core.active === core.music.exo
            when (action) {
                "toggle" -> if (music) core.music.togglePlay() else core.video.togglePlay()
                "seek" -> if (music) core.music.seekTo(value) else core.video.seekTo(value)
                "stop" -> if (music) core.music.close() else core.video.stop()
            }
        }
        reply(out, 200, JSONObject())
    }

    /** Another device sends us something to play. The address is taken from the connection itself. */
    private fun receive(body: JSONObject, from: String, out: OutputStream) {
        val key = body.optString("key")
        val port = body.optInt("port")
        val grant = body.optString("grant")
        if (key.length < 2 || port !in 1..65_535 || !grant.all { it.isLetterOrDigit() }) {
            return reply(out, 400, JSONObject())
        }
        val url = Uri.parse("http://$from:$port/media/${Uri.encode(key)}?t=$grant")
        val title = body.optString("title").take(200)
        val position = body.optLong("position")
        main.post { core.stream.playRemote(url, key, from, title, position) }
        reply(out, 200, JSONObject())
    }

    private fun reply(out: OutputStream, code: Int, body: JSONObject) {
        val bytes = body.toString().toByteArray()
        out.write(
            "HTTP/1.1 $code OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                .toByteArray(),
        )
        out.write(bytes)
        out.flush()
    }
}

/** Keeps the server running (with a visible notification) while the hosting switch is on. */
class HostService : Service() {
    private var server: HostServer? = null
    private var registration: NsdManager.RegistrationListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
        )
        if (server == null) {
            try {
                val created = HostServer(this)
                Hosting.port = created.start()
                server = created
                Hosting.newPin()
                Hosting.address = Hosting.localAddress()
                Hosting.running = true
                advertise()
            } catch (_: Exception) {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    /** Lets other devices on the Wi-Fi find this one without typing an address. */
    private fun advertise() {
        val info = NsdServiceInfo().apply {
            serviceName = PlaybackCore.get(this@HostService).settings.deviceName
            serviceType = SERVICE_TYPE
            port = Hosting.port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        runCatching {
            getSystemService(NsdManager::class.java).registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            registration = listener
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Hosting", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, HostService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Veyra is hosting")
            .setContentText("Your paired devices can see shared folders")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        registration?.let { listener ->
            runCatching { getSystemService(NsdManager::class.java).unregisterService(listener) }
        }
        server?.stop()
        server = null
        Hosting.running = false
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "veyra_hosting"
        const val NOTIFICATION_ID = 42
        const val STOP = "com.ironlogic.veyra.STOP_HOSTING"
    }
}
