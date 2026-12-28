package com.ironlogic.veyra.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.util.FolderPath
import org.json.JSONArray
import org.json.JSONObject

data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val trackNo: Int = 0,
    /** A .lrc file found next to the song (only in folders you added yourself). */
    val lyricsUri: Uri? = null,
) {
    fun thumbKey(): String = "a_${id}_${sizeBytes}_$dateAddedSec"
}

data class Playlist(val id: Long, val name: String, val trackIds: List<Long>)

object MusicLibrary {

    fun load(context: Context, allAudio: Boolean, extraFolders: Set<String>): List<Track> {
        val media = loadMediaStore(context, allAudio)
        if (extraFolders.isEmpty()) return media
        val known = media.mapTo(HashSet()) { it.sizeBytes }
        val files = extraFolders.flatMap { LibraryLoader.walkTree(context, Uri.parse(it)) }
            .filter { it.mime.startsWith("audio/") }
        val lyrics = files.filter { it.sidecar != null }.associate { it.sizeBytes to it.sidecar }
        val extra = files.filter { it.sizeBytes !in known }.map {
            Track(
                id = it.uri.toString().hashCode().toLong(),
                uri = it.uri,
                title = it.name.substringBeforeLast('.'),
                artist = "Unknown artist",
                album = it.folder.substringAfterLast('/'),
                albumId = -1L,
                folder = it.folder,
                durationMs = 0L,
                sizeBytes = it.sizeBytes,
                dateAddedSec = it.modifiedSec,
                lyricsUri = it.sidecar,
            )
        }
        return media.map { t -> lyrics[t.sizeBytes]?.let { t.copy(lyricsUri = it) } ?: t } +
            extra.distinctBy { it.id }
    }

    private fun loadMediaStore(context: Context, allAudio: Boolean): List<Track> {
        val collection: Uri = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val pathColumn = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.TRACK,
            pathColumn,
        )
        // "Music only" hides ringtones, recordings and app sounds.
        val where = if (allAudio) null else "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val result = ArrayList<Track>()
        try {
            context.contentResolver.query(collection, projection, where, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val path = c.getString(9)
                    result += Track(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        title = c.getString(1) ?: "Song $id",
                        artist = c.getString(2)?.takeIf { it != MediaStore.UNKNOWN_STRING } ?: "Unknown artist",
                        album = c.getString(3) ?: "Unknown album",
                        albumId = c.getLong(4),
                        folder = if (Build.VERSION.SDK_INT >= 29) {
                            FolderPath.normalize(path)
                        } else {
                            FolderPath.fromAbsoluteFilePath(path)
                        },
                        durationMs = c.getLong(5),
                        sizeBytes = c.getLong(6),
                        dateAddedSec = c.getLong(7),
                        trackNo = c.getInt(8) % 1000,
                    )
                }
            }
        } catch (_: SecurityException) {
            // No audio permission yet.
        }
        return result
    }
}

/** The music library as the screens see it: songs, likes, playlists and history. */
class MusicShelf(private val store: MusicStore) {
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var loading by mutableStateOf(false)
    var liked by mutableStateOf(store.liked())
        private set
    var playlists by mutableStateOf(store.playlists())
        private set

    fun show(found: List<Track>) {
        tracks = found.map { t ->
            store.edited(t.id)?.let { (title, artist) -> t.copy(title = title, artist = artist) } ?: t
        }
    }

    /** Takes a deleted song off the list at once. */
    fun drop(trackId: Long) {
        tracks = tracks.filter { it.id != trackId }
    }

    fun toggleLike(track: Track) {
        liked = if (track.id in liked) liked - track.id else liked + track.id
        store.setLiked(liked)
    }

    fun likedTracks(): List<Track> = tracks.filter { it.id in liked }

    fun recentTracks(): List<Track> {
        val byId = tracks.associateBy { it.id }
        return store.recent().mapNotNull { byId[it] }
    }

    fun mostPlayed(): List<Track> =
        tracks.map { it to store.playCount(it.id) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(50)
            .map { it.first }

    fun tracksOf(playlist: Playlist): List<Track> {
        val byId = tracks.associateBy { it.id }
        return playlist.trackIds.mapNotNull { byId[it] }
    }

    fun createPlaylist(name: String, first: Track? = null) {
        val clean = name.trim().ifEmpty { "My playlist" }
        update(playlists + Playlist(System.currentTimeMillis(), clean, listOfNotNull(first?.id)))
    }

    fun renamePlaylist(id: Long, name: String) {
        if (name.isBlank()) return
        update(playlists.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    fun deletePlaylist(id: Long) = update(playlists.filter { it.id != id })

    fun addToPlaylist(id: Long, track: Track) =
        update(playlists.map {
            if (it.id == id && track.id !in it.trackIds) it.copy(trackIds = it.trackIds + track.id) else it
        })

    fun removeFromPlaylist(id: Long, trackId: Long) =
        update(playlists.map { if (it.id == id) it.copy(trackIds = it.trackIds - trackId) else it })

    fun edit(track: Track, title: String, artist: String): Track {
        val changed = track.copy(
            title = title.trim().ifEmpty { track.title },
            artist = artist.trim().ifEmpty { track.artist },
        )
        store.setEdited(track.id, changed.title, changed.artist)
        tracks = tracks.map { if (it.id == track.id) changed else it }
        return changed
    }

    private fun update(list: List<Playlist>) {
        playlists = list
        store.savePlaylists(list)
    }
}

/** Liked songs, playlists, play history, lyric choices, renamed tags and the last queue. */
class MusicStore(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_music", Context.MODE_PRIVATE)

    fun liked(): Set<Long> =
        prefs.getStringSet("liked", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    fun setLiked(ids: Set<Long>) =
        prefs.edit().putStringSet("liked", ids.map { it.toString() }.toSet()).apply()

    fun playlists(): List<Playlist> = try {
        val array = JSONArray(prefs.getString("playlists", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Playlist(o.getLong("id"), o.getString("name"), longs(o.getJSONArray("tracks")))
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun savePlaylists(list: List<Playlist>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject().put("id", it.id).put("name", it.name).put("tracks", JSONArray(it.trackIds)),
            )
        }
        prefs.edit().putString("playlists", array.toString()).apply()
    }

    /** Song ids, most recently played first. */
    fun recent(): List<Long> = longs(prefs.getString("recent", "[]"))

    fun playCount(id: Long): Int = prefs.getInt("count_$id", 0)

    fun recordPlay(id: Long) {
        val recent = (listOf(id) + recent().filter { it != id }).take(50)
        prefs.edit()
            .putString("recent", JSONArray(recent).toString())
            .putInt("count_$id", playCount(id) + 1)
            .apply()
    }

    fun lyricsUri(id: Long): String? = prefs.getString("lyrics_$id", null)
    fun setLyricsUri(id: Long, uri: String) = prefs.edit().putString("lyrics_$id", uri).apply()
    fun onlineLyrics(id: Long): String? = prefs.getString("lrc_text_$id", null)
    fun setOnlineLyrics(id: Long, text: String) = prefs.edit().putString("lrc_text_$id", text).apply()

    /** Title and artist the user typed; the file itself is never changed. */
    fun edited(id: Long): Pair<String, String>? {
        val title = prefs.getString("title_$id", null) ?: return null
        return title to (prefs.getString("artist_$id", null) ?: "Unknown artist")
    }

    fun setEdited(id: Long, title: String, artist: String) =
        prefs.edit().putString("title_$id", title).putString("artist_$id", artist).apply()

    fun saveSession(ids: List<Long>, index: Int, positionMs: Long) {
        prefs.edit()
            .putString("queue", JSONArray(ids).toString())
            .putInt("queue_index", index)
            .putLong("queue_position", positionMs)
            .apply()
    }

    fun sessionIds(): List<Long> = longs(prefs.getString("queue", "[]"))
    fun sessionIndex(): Int = prefs.getInt("queue_index", 0)
    fun sessionPosition(): Long = prefs.getLong("queue_position", 0L)

    private fun longs(json: String?): List<Long> = try {
        longs(JSONArray(json))
    } catch (_: Exception) {
        emptyList()
    }

    private fun longs(array: JSONArray): List<Long> = (0 until array.length()).map { array.getLong(it) }
}
