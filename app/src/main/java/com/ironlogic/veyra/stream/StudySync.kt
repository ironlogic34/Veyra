package com.ironlogic.veyra.stream

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.data.DetailsStore
import com.ironlogic.veyra.data.Trace
import com.ironlogic.veyra.player.PlaybackCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps lectures, pins and labels the same on paired devices. The device that did the pairing
 * sends and fetches; the other one only has to be hosting. If this device is hosting too, it
 * hands over a pass so the other side can play its study videos.
 */
class StudySync(private val context: Context, private val core: PlaybackCore) {
    private val prefs = context.getSharedPreferences("veyra_links", Context.MODE_PRIVATE)
    private val hostTokens = context.getSharedPreferences("veyra_host", Context.MODE_PRIVATE)
    private val details = DetailsStore(context)

    /** Devices that synced into this one and let it play their study videos, by their id. */
    private var links by mutableStateOf(loadLinks())

    /** When the last successful exchange happened (0 = not yet), and with whom. */
    var lastSyncAt by mutableStateOf(0L)
        private set
    var lastPeer by mutableStateOf("")
        private set
    var running by mutableStateOf(false)
        private set

    /** How to reach the device with this id, or null. */
    fun peerFor(uid: String): Peer? = core.stream.saved.firstOrNull { it.uid == uid } ?: links[uid]

    /** The id of the device serving at "ip:port", or null. */
    fun uidAt(address: String): String? =
        (core.stream.saved + links.values).firstOrNull { it.address == address && it.uid.isNotEmpty() }?.uid

    /** Called by the host (on the main thread) when a paired device syncs into this one. */
    fun noteSynced(name: String) {
        lastPeer = name
        lastSyncAt = System.currentTimeMillis()
    }

    /** A paired device offers its pass. */
    fun link(peer: Peer) {
        if (peer.uid.isEmpty() || links[peer.uid] == peer) return
        links = links + (peer.uid to peer)
        storeLinks()
    }

    fun unlink(uid: String) {
        links = links - uid
        storeLinks()
        val edit = hostTokens.edit()
        hostTokens.all.filterValues { (it as? String)?.startsWith("study|$uid|") == true }.keys.forEach { edit.remove(it) }
        edit.apply()
        prefs.edit().remove("back_$uid").apply()
    }

    fun unlinkAll() {
        links = emptyMap()
        storeLinks()
    }

    /** One round with every paired device. Call from the main thread. */
    suspend fun syncNow(): Boolean {
        if (running) return false
        running = true
        var any = false
        try {
            for (peer in core.stream.saved.toList()) {
                if (peer.token.isEmpty()) continue
                val result = runCatching { exchange(peer) }
                val done = result.isSuccess
                Trace.add("Sync with ${peer.name}: ${result.exceptionOrNull()?.message ?: "ok"}")
                if (done) {
                    any = true
                    lastPeer = peer.name
                    lastSyncAt = System.currentTimeMillis()
                }
            }
        } finally {
            running = false
        }
        return any
    }

    private suspend fun exchange(peer: Peer) {
        val study = core.study
        val hidden = details.privateIds()
        val url = "http://${peer.address}/sync?t=${peer.token}"
        val ask = JSONObject()
            .put("uid", core.settings.uid)
            .put("name", core.settings.deviceName)
            .put("digest", study.digest(hidden))
        if (Hosting.running && peer.uid.isNotEmpty()) {
            ask.put("back", JSONObject().put("token", backToken(peer)).put("port", Hosting.port))
        }
        var answer = withContext(Dispatchers.IO) { StreamApi.request(url, "POST", ask) }
        if (!answer.optBoolean("same")) {
            ask.put("data", study.export(hidden))
            answer = withContext(Dispatchers.IO) { StreamApi.request(url, "POST", ask) }
            answer.optJSONObject("data")?.let { study.merge(it) }
        }

        // Pictures travel one by one, only when the other side lacks them.
        val wanted = answer.optJSONArray("want") ?: JSONArray()
        val missing = study.missingImages()
        var arrived = false
        withContext(Dispatchers.IO) {
            for (i in 0 until wanted.length()) {
                val id = wanted.getLong(i)
                val bytes = study.imageBytes(id) ?: continue
                runCatching { StreamApi.upload("http://${peer.address}/pinimage/$id?t=${peer.token}", bytes) }
            }
            for (id in missing) {
                runCatching {
                    study.writeImage(id, StreamApi.download("http://${peer.address}/pinimage/$id?t=${peer.token}"))
                    arrived = true
                }
            }
        }
        if (arrived) study.noteImagesArrived()
    }

    /** The pass this device gives [peer] for playing its study videos. Made once per device. */
    private fun backToken(peer: Peer): String {
        val token = prefs.getString("back_${peer.uid}", null)
            ?: Hosting.newToken().also { prefs.edit().putString("back_${peer.uid}", it).apply() }
        if (!hostTokens.contains(token)) {
            hostTokens.edit().putString(token, "study|${peer.uid}|${peer.name}").apply()
        }
        return token
    }

    private fun loadLinks(): Map<String, Peer> = try {
        val array = JSONArray(prefs.getString("links", "[]"))
        (0 until array.length()).map {
            val o = array.getJSONObject(it)
            Peer(o.getString("n"), o.getString("a"), o.getString("t"), o.getString("u"))
        }.associateBy { it.uid }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun storeLinks() {
        val array = JSONArray()
        links.values.forEach {
            array.put(JSONObject().put("n", it.name).put("a", it.address).put("t", it.token).put("u", it.uid))
        }
        prefs.edit().putString("links", array.toString()).apply()
    }
}
