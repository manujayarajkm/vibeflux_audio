package com.manujayaraj.vibeflux.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import com.manujayaraj.vibeflux.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ArtworkExtractor {

    // In-memory LRU Bitmap Cache (allocates 1/8th of max available runtime memory)
    private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSize = (maxMemory / 8).coerceAtLeast(4096) // Min 4MB, typical 16-32MB
    private val memoryCache = object : LruCache<String, Bitmap>(cacheSize) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    private val extractorScope = CoroutineScope(Dispatchers.Main + Job())

    fun getArtworkBitmap(context: Context, uri: Uri): Bitmap? {
        val cacheKey = uri.toString()
        memoryCache.get(cacheKey)?.let { return it }

        val bitmap = extractBitmapInternal(context, uri)
        if (bitmap != null) {
            memoryCache.put(cacheKey, bitmap)
        }
        return bitmap
    }

    fun loadArtworkAsync(
        imageView: ImageView,
        uri: Uri?,
        fallbackResId: Int = R.drawable.ic_default_album_art
    ) {
        if (uri == null) {
            imageView.setImageResource(fallbackResId)
            imageView.tag = null
            return
        }

        val cacheKey = uri.toString()
        imageView.tag = cacheKey

        val cached = memoryCache.get(cacheKey)
        if (cached != null) {
            imageView.setImageBitmap(cached)
            return
        }

        imageView.setImageResource(fallbackResId)

        extractorScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                extractBitmapInternal(imageView.context.applicationContext, uri)
            }

            if (bitmap != null) {
                memoryCache.put(cacheKey, bitmap)
                if (imageView.tag == cacheKey) {
                    imageView.setImageBitmap(bitmap)
                }
            } else {
                if (imageView.tag == cacheKey) {
                    imageView.setImageResource(fallbackResId)
                }
            }
        }
    }

    private fun extractBitmapInternal(context: Context, uri: Uri): Bitmap? {
        // Method 1: ContentResolver.loadThumbnail for MediaStore URIs (Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return context.contentResolver.loadThumbnail(uri, Size(512, 512), null)
            } catch (_: Exception) {}
        }

        // Method 2: MediaMetadataRetriever
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val artBytes = retriever.embeddedPicture
            if (artBytes != null) {
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size, options)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    fun clearCache() {
        memoryCache.evictAll()
    }
}