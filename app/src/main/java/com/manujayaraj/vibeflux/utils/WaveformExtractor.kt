package com.manujayaraj.vibeflux.utils

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object WaveformExtractor {

    private const val MAX_CACHE_ENTRIES = 64
    private const val CACHE_DIR_NAME = "waveform_peaks"
    private const val CODEC_TIMEOUT_US = 5_000L

    private val memoryCache = LruCache<String, FloatArray>(MAX_CACHE_ENTRIES)

    suspend fun extractPeaks(
        context: Context,
        uri: Uri,
        barCount: Int = 72
    ): FloatArray = withContext(Dispatchers.IO) {
        val safeBarCount = barCount.coerceAtLeast(16)
        val cacheKey = "${uri}_$safeBarCount"

        memoryCache.get(cacheKey)?.let { return@withContext it }

        readFromDiskCache(context, cacheKey, safeBarCount)?.let { diskPeaks ->
            memoryCache.put(cacheKey, diskPeaks)
            return@withContext diskPeaks
        }

        val decoded = decodeSampledPeaks(context, uri, safeBarCount)
        val result = decoded ?: seededFallback(uri.toString().hashCode().toLong(), safeBarCount)

        if (decoded != null) {
            memoryCache.put(cacheKey, result)
            writeToDiskCache(context, cacheKey, result)
        }
        result
    }

    private fun decodeSampledPeaks(context: Context, uri: Uri, barCount: Int): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || audioFormat == null) return null

            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            if (durationUs <= 0L) return null

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            val rawPeaks = FloatArray(barCount)
            var validSamples = 0

            for (barIdx in 0 until barCount) {
                val targetUs = (durationUs * barIdx) / barCount
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var rmsSum = 0.0
                var sampleCount = 0
                var attempts = 0

                while (attempts < 6 && sampleCount == 0) {
                    attempts++
                    val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val readSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (readSize > 0) {
                            codec.queueInputBuffer(inIdx, 0, readSize, extractor.sampleTime, 0)
                            extractor.advance()
                        } else {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val n = shortBuf.remaining()
                            val step = (n / 64).coerceAtLeast(1)
                            var idx = 0
                            while (idx < n) {
                                val s = shortBuf.get(idx).toDouble() / 32768.0
                                rmsSum += s * s
                                sampleCount++
                                idx += step
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }

                if (sampleCount > 0) {
                    rawPeaks[barIdx] = sqrt(rmsSum / sampleCount).toFloat()
                    validSamples++
                }
            }

            if (validSamples == 0) return null

            val maxPeak = rawPeaks.maxOrNull()?.takeIf { it > 0.001f } ?: return null
            return FloatArray(barCount) { i ->
                (rawPeaks[i] / maxPeak).coerceIn(0f, 1f)
            }
        } catch (_: Exception) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun seededFallback(seed: Long, barCount: Int): FloatArray {
        val random = Random(seed)
        return FloatArray(barCount) { i ->
            val base = (sin(i * 0.25 + abs(seed % 10)) * 0.35 + 0.55).toFloat()
            val noise = random.nextFloat() * 0.3f
            (base + noise).coerceIn(0.18f, 1.0f)
        }
    }

    private fun diskCacheFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(dir, "$hex.peaks")
    }

    private fun readFromDiskCache(context: Context, key: String, barCount: Int): FloatArray? {
        return try {
            val file = diskCacheFile(context, key)
            if (!file.exists()) return null
            DataInputStream(file.inputStream().buffered()).use { dis ->
                val count = dis.readInt()
                if (count != barCount) return null
                FloatArray(count) { dis.readFloat().coerceIn(0f, 1f) }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeToDiskCache(context: Context, key: String, peaks: FloatArray) {
        try {
            val file = diskCacheFile(context, key)
            DataOutputStream(file.outputStream().buffered()).use { dos ->
                dos.writeInt(peaks.size)
                for (p in peaks) dos.writeFloat(p)
            }
        } catch (_: Exception) {
        }
    }
}
