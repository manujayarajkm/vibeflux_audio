package com.manujayaraj.vibeflux.data

import android.content.Context
import android.net.Uri
import com.manujayaraj.vibeflux.models.MediaFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class TrackCacheRepository(private val context: Context) {
    private val cacheFile = File(context.filesDir, "cached_audio_tracks.json")

    suspend fun getCachedTracksAsync(): List<MediaFileItem> = withContext(Dispatchers.IO) {
        getCachedTracks()
    }

    suspend fun saveTracksAsync(tracks: List<MediaFileItem>) = withContext(Dispatchers.IO) {
        saveTracks(tracks)
    }

    fun getCachedTracks(): List<MediaFileItem> {
        if (!cacheFile.exists()) return emptyList()
        val list = mutableListOf<MediaFileItem>()
        val seenKeys = mutableSetOf<String>()
        try {
            val jsonStr = cacheFile.readText()
            val jsonArray = JSONArray(jsonStr)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val title = obj.optString("title", obj.getString("name")).trim()
                val artist = obj.optString("artist", "Unknown Artist").trim()
                val name = obj.getString("name").trim()
                val key = "${title.lowercase()}_${artist.lowercase()}"
                val nameKey = name.lowercase()

                if (seenKeys.add(key) && seenKeys.add(nameKey)) {
                    list.add(
                        MediaFileItem(
                            name = name,
                            uri = Uri.parse(obj.getString("uri")),
                            mimeType = obj.getString("mimeType"),
                            isVideo = false,
                            title = title,
                            artist = artist,
                            album = obj.optString("album", "Unknown Album"),
                            genre = obj.optString("genre", "General"),
                            durationMs = obj.optLong("durationMs", 0L),
                            folderPath = obj.optString("folderPath", ""),
                            dateAddedMs = if (obj.has("dateAddedMs")) {
                                obj.optLong("dateAddedMs", 0L)
                            } else {
                                val legacySec = obj.optLong("dateAdded", 0L)
                                if (legacySec > 0L) legacySec * 1000L else 0L
                            }
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    fun saveTracks(tracks: List<MediaFileItem>) {
        try {
            val jsonArray = JSONArray()
            val seenKeys = mutableSetOf<String>()
            for (t in tracks) {
                val key = "${t.title.trim().lowercase()}_${t.artist.trim().lowercase()}"
                val nameKey = t.name.trim().lowercase()
                if (seenKeys.add(key) && seenKeys.add(nameKey)) {
                    val obj = JSONObject().apply {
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
                    }
                    jsonArray.put(obj)
                }
            }
            writeAtomic(cacheFile, jsonArray.toString())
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