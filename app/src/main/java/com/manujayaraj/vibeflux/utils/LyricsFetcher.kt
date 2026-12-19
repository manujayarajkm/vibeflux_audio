package com.manujayaraj.vibeflux.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern
import kotlin.coroutines.coroutineContext

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

data class LyricsResult(
    val syncedLyrics: List<LyricLine>,
    val plainLyrics: String?,
    val source: String
)

sealed class LyricsResponse {
    data class Success(val result: LyricsResult) : LyricsResponse()
    object NoInternet : LyricsResponse()
    object NotFound : LyricsResponse()
}

object LyricsFetcher {

    private const val TAG = "VibeFluxLyrics"

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeCall = AtomicReference<Call?>(null)

    fun cancelInFlight() {
        activeCall.getAndSet(null)?.cancel()
    }

    private fun executeTrackedCall(request: Request): Response {
        val call = client.newCall(request)
        activeCall.getAndSet(call)?.cancel()
        return try {
            call.execute()
        } finally {
            activeCall.compareAndSet(call, null)
        }
    }

    private val lrcPattern = Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:[\\.:](\\d{2,3}))?\\](.*)")

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchLyricsWithStatus(
        context: Context,
        trackTitle: String,
        artistName: String,
        trackUri: Uri? = null
    ): LyricsResponse = withContext(Dispatchers.IO) {
        cancelInFlight()
        val (parsedArtist, parsedTitle) = sanitizeTrackAndArtist(trackTitle, artistName)

        Log.d(TAG, "Fetching lyrics for Title: '$parsedTitle', Artist: '$parsedArtist'")

        // 0. Check Embedded Audio Tags (USLT / LYRICS) first
        if (trackUri != null) {
            extractEmbeddedLyrics(context, trackUri)?.let { embedded ->
                Log.d(TAG, "Found embedded lyrics in audio tags")
                return@withContext LyricsResponse.Success(embedded)
            }
        }

        // 1. Check Local Cache First (Instant Load even with no internet)
        readFromCache(context, parsedTitle, parsedArtist)?.let {
            Log.d(TAG, "Found in Local Cache (parsed)")
            return@withContext LyricsResponse.Success(it)
        }
        if (parsedTitle != trackTitle.trim() || parsedArtist != artistName.trim()) {
            readFromCache(context, trackTitle.trim(), artistName.trim())?.let {
                Log.d(TAG, "Found in Local Cache (raw)")
                return@withContext LyricsResponse.Success(it)
            }
        }

        // 2. If not in local cache, verify active internet connection
        if (!isNetworkAvailable(context)) {
            Log.d(TAG, "No active internet connection and not in local cache")
            return@withContext LyricsResponse.NoInternet
        }

        // 3. Search Internet Providers
        coroutineContext.ensureActive()
        var result = fetchFromLrclibGet(parsedTitle, parsedArtist)

        if (result == null) {
            coroutineContext.ensureActive()
            val query = if (parsedArtist.isNotBlank()) "$parsedTitle $parsedArtist" else parsedTitle
            result = fetchFromLrclibSearch(query)
        }

        if (result == null) {
            coroutineContext.ensureActive()
            result = fetchFromNetease(parsedTitle, parsedArtist)
        }

        if (result == null) {
            coroutineContext.ensureActive()
            result = fetchFromLyricsOvh(parsedTitle, parsedArtist)
        }

        if (result == null && parsedArtist.isNotBlank()) {
            coroutineContext.ensureActive()
            result = fetchFromLrclibSearch(parsedTitle)
        }

        // 4. If found, download/persist to local cache for offline serving next time
        if (result != null) {
            saveToCache(context, parsedTitle, parsedArtist, result)
            if (parsedTitle != trackTitle.trim() || parsedArtist != artistName.trim()) {
                saveToCache(context, trackTitle.trim(), artistName.trim(), result)
            }
            return@withContext LyricsResponse.Success(result)
        } else {
            Log.w(TAG, "No lyrics found across all providers for: $parsedTitle")
            return@withContext LyricsResponse.NotFound
        }
    }

    suspend fun fetchLyrics(context: Context, trackTitle: String, artistName: String): LyricsResult? {
        return when (val response = fetchLyricsWithStatus(context, trackTitle, artistName)) {
            is LyricsResponse.Success -> response.result
            else -> null
        }
    }

    // ==========================================
    // CACHING ENGINE
    // ==========================================
    private fun getCacheDir(context: Context): File {
        val dir = File(context.filesDir, "lyrics_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun generateCacheKey(title: String, artist: String): String {
        val raw = "${title.trim().lowercase()}_${artist.trim().lowercase()}"
        val bytes = MessageDigest.getInstance("MD5").digest(raw.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) } + ".json"
    }

    private fun readFromCache(context: Context, title: String, artist: String): LyricsResult? {
        try {
            val file = File(getCacheDir(context), generateCacheKey(title, artist))
            if (!file.exists()) return null

            val json = JSONObject(file.readText())
            val source = json.optString("source", "Local Cache")
            val plainLyrics = json.optString("plainLyrics", "").takeIf { it.isNotBlank() }

            val syncedArray = json.optJSONArray("syncedLyrics")
            val syncedLyrics = mutableListOf<LyricLine>()

            if (syncedArray != null) {
                for (i in 0 until syncedArray.length()) {
                    val item = syncedArray.getJSONObject(i)
                    syncedLyrics.add(LyricLine(item.getLong("time"), item.getString("text")))
                }
            }

            if (syncedLyrics.isEmpty() && plainLyrics.isNullOrBlank()) return null

            return LyricsResult(syncedLyrics, plainLyrics, source)
        } catch (e: Exception) {
            Log.e(TAG, "Cache read error: ${e.message}")
            return null
        }
    }

    private fun saveToCache(context: Context, title: String, artist: String, result: LyricsResult) {
        try {
            val file = File(getCacheDir(context), generateCacheKey(title, artist))
            val json = JSONObject()
            json.put("source", "Local Cache")
            json.put("plainLyrics", result.plainLyrics ?: "")

            val syncedArray = JSONArray()
            result.syncedLyrics.forEach { line ->
                val item = JSONObject()
                item.put("time", line.timestampMs)
                item.put("text", line.text)
                syncedArray.put(item)
            }
            json.put("syncedLyrics", syncedArray)

            file.writeText(json.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Cache write error: ${e.message}")
        }
    }

    // ==========================================
    // 1. LRCLIB EXACT
    // ==========================================
    private fun fetchFromLrclibGet(title: String, artist: String): LyricsResult? {
        if (title.isBlank()) return null
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrlOrNull()?.newBuilder() ?: return null
        urlBuilder.addQueryParameter("track_name", title)
        if (artist.isNotBlank()) urlBuilder.addQueryParameter("artist_name", artist)

        val request = Request.Builder().url(urlBuilder.build()).header("User-Agent", "VibeFlux/1.0").build()

        return try {
            executeTrackedCall(request).use { response ->
                if (!response.isSuccessful) return null
                val json = JSONObject(response.body?.string() ?: return null)
                val synced = json.optString("syncedLyrics", "")
                val plain = json.optString("plainLyrics", "")

                when {
                    synced.isNotBlank() -> LyricsResult(parseLrc(synced), plain, "LRCLIB")
                    plain.isNotBlank() -> LyricsResult(emptyList(), plain, "LRCLIB")
                    else -> null
                }
            }
        } catch (e: Exception) { null }
    }

    // ==========================================
    // 2. LRCLIB FUZZY SEARCH
    // ==========================================
    private fun fetchFromLrclibSearch(query: String): LyricsResult? {
        if (query.isBlank()) return null
        val url = "https://lrclib.net/api/search?q=${URLEncoder.encode(query, "UTF-8")}"
        val request = Request.Builder().url(url).header("User-Agent", "VibeFlux/1.0").build()

        return try {
            executeTrackedCall(request).use { response ->
                if (!response.isSuccessful) return null
                val arr = JSONArray(response.body?.string() ?: return null)
                if (arr.length() == 0) return null

                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val synced = item.optString("syncedLyrics", "")
                    val plain = item.optString("plainLyrics", "")

                    if (synced.isNotBlank()) return LyricsResult(parseLrc(synced), plain, "LRCLIB Search")
                    if (plain.isNotBlank()) return LyricsResult(emptyList(), plain, "LRCLIB Search")
                }
                null
            }
        } catch (e: Exception) { null }
    }

    // ==========================================
    // 3. NETEASE CLOUD MUSIC API (Synced LRC)
    // ==========================================
    private fun fetchFromNetease(title: String, artist: String): LyricsResult? {
        val keyword = if (artist.isNotBlank()) "$title $artist" else title
        val searchUrl = "https://music.163.com/api/search/get/web?csrf_token=hlpretag=&hlposttag=&s=${URLEncoder.encode(keyword, "UTF-8")}&type=1&offset=0&total=true&limit=1"

        return try {
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0")
                .header("Referer", "https://music.163.com/")
                .build()

            var songId = -1L
            executeTrackedCall(searchReq).use { res ->
                if (!res.isSuccessful) return null
                val json = JSONObject(res.body?.string() ?: return null)
                val songs = json.optJSONObject("result")?.optJSONArray("songs")
                if (songs != null && songs.length() > 0) {
                    songId = songs.getJSONObject(0).optLong("id", -1L)
                }
            }

            if (songId == -1L) return null

            val lyricUrl = "https://music.163.com/api/song/lyric?os=pc&id=$songId&lv=-1&kv=-1&tv=-1"
            val lyricReq = Request.Builder().url(lyricUrl).header("Referer", "https://music.163.com/").build()

            executeTrackedCall(lyricReq).use { res ->
                if (!res.isSuccessful) return null
                val json = JSONObject(res.body?.string() ?: return null)
                val lrcText = json.optJSONObject("lrc")?.optString("lyric", "").orEmpty()

                if (lrcText.isNotBlank()) {
                    val parsed = parseLrc(lrcText)
                    if (parsed.isNotEmpty()) LyricsResult(parsed, null, "Netease") else LyricsResult(emptyList(), lrcText, "Netease")
                } else null
            }
        } catch (e: Exception) { null }
    }

    // ==========================================
    // 4. LYRICS.OVH (Plain Text Fallback)
    // ==========================================
    private fun fetchFromLyricsOvh(title: String, artist: String): LyricsResult? {
        if (artist.isBlank() || title.isBlank()) return null
        val encodedArtist = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
        val encodedTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val url = "https://api.lyrics.ovh/v1/$encodedArtist/$encodedTitle"

        val request = Request.Builder().url(url).header("User-Agent", "VibeFlux/1.0").build()

        return try {
            executeTrackedCall(request).use { response ->
                if (!response.isSuccessful) return null
                val json = JSONObject(response.body?.string() ?: return null)
                val lyrics = json.optString("lyrics", "").trim()
                if (lyrics.isNotBlank()) LyricsResult(emptyList(), lyrics, "Lyrics.ovh") else null
            }
        } catch (_: Exception) { null }
    }

    // ==========================================
    // PARSER & SMART TITLE SANITIZER
    // ==========================================
    private fun parseLrc(lrcContent: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        lrcContent.lines().forEach { line ->
            val trimmed = line.trim()
            val matcher = lrcPattern.matcher(trimmed)
            if (matcher.matches()) {
                val min = matcher.group(1)?.toLongOrNull() ?: 0L
                val sec = matcher.group(2)?.toLongOrNull() ?: 0L
                val fracStr = matcher.group(3) ?: "00"
                val frac = when (fracStr.length) {
                    1 -> fracStr.toLong() * 100
                    2 -> fracStr.toLong() * 10
                    else -> fracStr.take(3).toLong()
                }
                val text = matcher.group(4)?.trim().orEmpty()
                val totalMs = (min * 60 * 1000) + (sec * 1000) + frac
                if (text.isNotEmpty() && !text.startsWith("[") && !text.endsWith("]")) {
                    lines.add(LyricLine(totalMs, text))
                }
            }
        }
        return lines.sortedBy { it.timestampMs }
    }

    private fun sanitizeTrackAndArtist(rawTitle: String, rawArtist: String): Pair<String, String> {
        var title = rawTitle.trim()
        var artist = if (rawArtist.equals("Unknown Artist", ignoreCase = true) || rawArtist.equals("<unknown>", ignoreCase = true)) "" else rawArtist.trim()

        title = title.replace(Regex("(?i)\\.(mp3|flac|m4a|wav|aac|ogg)$"), "")

        if (title.contains(" - ")) {
            val parts = title.split(" - ", limit = 2)
            if (artist.isEmpty()) artist = parts[0].trim()
            title = parts[1].trim()
        }

        title = title
            .replace(Regex("(?i)\\[.*?(official|audio|video|lyrics|hd|4k|hq|remastered|version|visualizer|live).*?\\]"), "")
            .replace(Regex("(?i)\\(.*?(official|audio|video|lyrics|hd|4k|hq|remastered|version|visualizer|live).*?\\)"), "")
            .replace(Regex("(?i)\\b(128|192|256|320)\\s*kbps\\b"), "")
            .replace(Regex("(?i)\\b(feat\\.?|ft\\.?)\\s+[^,\\(\\)\\[\\]]+"), "")
            .replace("_", " ")
            .trim()

        return Pair(artist, title)
    }

    // ==========================================
    // EMBEDDED AUDIO TAGS (USLT / LYRICS)
    // ==========================================
    fun extractEmbeddedLyrics(context: Context, uri: Uri): LyricsResult? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val maxRead = 262_144
                val buffer = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val r = input.read(buffer, total, maxRead - total)
                    if (r <= 0) break
                    total += r
                }
                buffer.copyOf(total)
            } ?: return null

            val rawText = parseId3v2Uslt(bytes) ?: parseVorbisLyricsTag(bytes) ?: return null
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return null

            val synced = parseLrc(trimmed)
            if (synced.isNotEmpty()) {
                LyricsResult(synced, trimmed, "Embedded")
            } else {
                LyricsResult(emptyList(), trimmed, "Embedded")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseId3v2Uslt(data: ByteArray): String? {
        if (data.size < 10) return null
        if (data[0] != 'I'.code.toByte() || data[1] != 'D'.code.toByte() || data[2] != '3'.code.toByte()) {
            return null
        }
        val majorVersion = data[3].toInt() and 0xFF
        val tagSize = ((data[6].toInt() and 0x7F) shl 21) or
            ((data[7].toInt() and 0x7F) shl 14) or
            ((data[8].toInt() and 0x7F) shl 7) or
            (data[9].toInt() and 0x7F)
        val limit = (10 + tagSize).coerceAtMost(data.size)
        var pos = 10

        while (pos + 10 <= limit) {
            val frameId = String(data, pos, 4, Charsets.ISO_8859_1)
            if (frameId[0] == '\u0000') break
            val frameSize = if (majorVersion >= 4) {
                ((data[pos + 4].toInt() and 0x7F) shl 21) or
                    ((data[pos + 5].toInt() and 0x7F) shl 14) or
                    ((data[pos + 6].toInt() and 0x7F) shl 7) or
                    (data[pos + 7].toInt() and 0x7F)
            } else {
                ((data[pos + 4].toInt() and 0xFF) shl 24) or
                    ((data[pos + 5].toInt() and 0xFF) shl 16) or
                    ((data[pos + 6].toInt() and 0xFF) shl 8) or
                    (data[pos + 7].toInt() and 0xFF)
            }
            pos += 10
            if (frameSize <= 0 || pos + frameSize > limit) break

            if (frameId == "USLT" && frameSize > 4) {
                val encoding = data[pos].toInt() and 0xFF
                val charset: Charset = when (encoding) {
                    1 -> Charsets.UTF_16
                    2 -> Charsets.UTF_16BE
                    3 -> Charsets.UTF_8
                    else -> Charsets.ISO_8859_1
                }
                // Skip 1 byte encoding + 3 bytes language, then skip content descriptor up to null terminator
                var textStart = pos + 4
                val frameEnd = pos + frameSize
                if (encoding == 1 || encoding == 2) {
                    while (textStart + 1 < frameEnd && !(data[textStart] == 0.toByte() && data[textStart + 1] == 0.toByte())) {
                        textStart += 2
                    }
                    textStart = (textStart + 2).coerceAtMost(frameEnd)
                } else {
                    while (textStart < frameEnd && data[textStart] != 0.toByte()) {
                        textStart++
                    }
                    textStart = (textStart + 1).coerceAtMost(frameEnd)
                }
                if (textStart < frameEnd) {
                    return String(data, textStart, frameEnd - textStart, charset)
                }
            }
            pos += frameSize
        }
        return null
    }

    private fun parseVorbisLyricsTag(data: ByteArray): String? {
        val markers = listOf("LYRICS=", "UNSYNCEDLYRICS=")
        val text = String(data, Charsets.UTF_8)
        for (marker in markers) {
            val idx = text.indexOf(marker, ignoreCase = true)
            if (idx >= 4) {
                // Vorbis comment length (4-byte little-endian) sits immediately before marker
                val len = (data[idx - 4].toInt() and 0xFF) or
                    ((data[idx - 3].toInt() and 0xFF) shl 8) or
                    ((data[idx - 2].toInt() and 0xFF) shl 16) or
                    ((data[idx - 1].toInt() and 0xFF) shl 24)
                if (len in (marker.length + 1)..65_536 && idx + len <= data.size) {
                    val fullTag = String(data, idx, len, Charsets.UTF_8)
                    return fullTag.substringAfter('=')
                }
            }
        }
        return null
    }
}