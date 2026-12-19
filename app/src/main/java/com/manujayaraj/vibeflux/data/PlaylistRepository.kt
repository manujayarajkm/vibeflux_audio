package com.manujayaraj.vibeflux.data

import android.content.Context
import com.manujayaraj.vibeflux.models.MediaFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class Playlist(
    val id: String,
    var name: String,
    val tracks: MutableList<MediaFileItem> = mutableListOf(),
    val isSystem: Boolean = false
)

class PlaylistRepository(private val context: Context) {
    private val playlistFile = File(context.filesDir, "user_playlists.json")

    suspend fun getAllPlaylistsAsync(): MutableList<Playlist> = withContext(Dispatchers.IO) {
        getAllPlaylists()
    }

    suspend fun createPlaylistAsync(name: String): Playlist = withContext(Dispatchers.IO) {
        createPlaylist(name)
    }

    suspend fun addTrackToPlaylistAsync(playlistId: String, track: MediaFileItem): Boolean =
        withContext(Dispatchers.IO) { addTrackToPlaylist(playlistId, track) }

    fun getAllPlaylists(): MutableList<Playlist> {
        if (!playlistFile.exists()) return mutableListOf()
        val list = mutableListOf<Playlist>()
        try {
            val jsonArray = JSONArray(playlistFile.readText())
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getString("id")
                val name = obj.getString("name")
                val tracksArray = obj.getJSONArray("tracks")
                val tracks = mutableListOf<MediaFileItem>()
                for (j in 0 until tracksArray.length()) {
                    val tObj = tracksArray.getJSONObject(j)
                    tracks.add(
                        MediaFileItem(
                            name = tObj.getString("name"),
                            uri = android.net.Uri.parse(tObj.getString("uri")),
                            mimeType = tObj.optString("mimeType", "audio/mpeg"),
                            title = tObj.optString("title", tObj.getString("name")),
                            artist = tObj.optString("artist", "Unknown Artist"),
                            album = tObj.optString("album", "Unknown Album"),
                            genre = tObj.optString("genre", "General"),
                            durationMs = tObj.optLong("durationMs", 0L),
                            folderPath = tObj.optString("folderPath", ""),
                            dateAddedMs = tObj.optLong("dateAddedMs", 0L)
                        )
                    )
                }
                list.add(Playlist(id, name, tracks))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    fun createPlaylist(name: String): Playlist {
        val playlists = getAllPlaylists()
        val newPlaylist = Playlist(id = System.currentTimeMillis().toString(), name = name)
        playlists.add(0, newPlaylist)
        saveAll(playlists)
        return newPlaylist
    }

    fun renamePlaylist(playlistId: String, newName: String): Boolean {
        val playlists = getAllPlaylists()
        val target = playlists.find { it.id == playlistId } ?: return false
        target.name = newName
        saveAll(playlists)
        return true
    }

    fun deletePlaylist(playlistId: String): Boolean {
        val playlists = getAllPlaylists()
        val removed = playlists.removeAll { it.id == playlistId }
        if (removed) {
            saveAll(playlists)
            return true
        }
        return false
    }

    fun addTrackToPlaylist(playlistId: String, track: MediaFileItem): Boolean {
        val playlists = getAllPlaylists()
        val target = playlists.find { it.id == playlistId } ?: return false
        val trackUriStr = track.uri.toString()

        if (target.tracks.none { it.uri.toString() == trackUriStr }) {
            target.tracks.add(track)
            saveAll(playlists)
            return true
        }
        return false
    }

    fun removeTrackFromPlaylist(playlistId: String, trackUri: android.net.Uri): Boolean {
        val playlists = getAllPlaylists()
        val target = playlists.find { it.id == playlistId } ?: return false
        val uriStr = trackUri.toString()

        val removed = target.tracks.removeAll { it.uri.toString() == uriStr }
        if (removed) {
            saveAll(playlists)
            return true
        }
        return false
    }

    fun moveTrackToPlaylist(fromPlaylistId: String, toPlaylistId: String, track: MediaFileItem): Boolean {
        val playlists = getAllPlaylists()
        val fromTarget = playlists.find { it.id == fromPlaylistId } ?: return false
        val toTarget = playlists.find { it.id == toPlaylistId } ?: return false
        val trackUriStr = track.uri.toString()

        fromTarget.tracks.removeAll { it.uri.toString() == trackUriStr }
        if (toTarget.tracks.none { it.uri.toString() == trackUriStr }) {
            toTarget.tracks.add(track)
        }
        saveAll(playlists)
        return true
    }

    private fun saveAll(playlists: List<Playlist>) {
        try {
            val jsonArray = JSONArray()
            for (pl in playlists) {
                val pObj = JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    val tArray = JSONArray()
                    for (t in pl.tracks) {
                        tArray.put(JSONObject().apply {
                            put("name", t.name)
                            put("uri", t.uri.toString())
                            put("mimeType", t.mimeType)
                            put("title", t.title)
                            put("artist", t.artist)
                            put("album", t.album)
                            put("genre", t.genre)
                            put("durationMs", t.durationMs)
                            put("folderPath", t.folderPath)
                            put("dateAddedMs", t.dateAddedMs)
                        })
                    }
                    put("tracks", tArray)
                }
                jsonArray.put(pObj)
            }
            writeAtomic(playlistFile, jsonArray.toString())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun writeAtomic(target: File, content: String) {
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        tempFile.writeText(content)
        try {
            Files.move(
                tempFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            if (!tempFile.renameTo(target)) {
                target.writeText(content)
                tempFile.delete()
            }
        }
    }
}