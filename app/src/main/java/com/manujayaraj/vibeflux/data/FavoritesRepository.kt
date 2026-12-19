package com.manujayaraj.vibeflux.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

object FavoritesRepository {

    private const val FILE_NAME = "favorites.json"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _favoritesFlow = MutableStateFlow<Set<String>>(emptySet())
    val favoritesFlow: StateFlow<Set<String>> = _favoritesFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            initialized = true
            ioScope.launch {
                val loaded = loadFromDisk(appCtx)
                _favoritesFlow.value = loaded
            }
        }
    }

    fun isFavorite(context: Context, uri: String): Boolean {
        if (!initialized) init(context)
        return _favoritesFlow.value.contains(uri)
    }

    fun isFavorite(uri: String): Boolean {
        return _favoritesFlow.value.contains(uri)
    }

    fun toggleFavorite(context: Context, uri: String): Boolean {
        if (!initialized) init(context)
        val current = _favoritesFlow.value.toMutableSet()
        val nowFavorite = if (current.contains(uri)) {
            current.remove(uri)
            false
        } else {
            current.add(uri)
            true
        }
        val snapshot = current.toSet()
        _favoritesFlow.value = snapshot
        val appCtx = context.applicationContext
        ioScope.launch {
            saveToDisk(appCtx, snapshot)
        }
        return nowFavorite
    }

    private fun loadFromDisk(context: Context): Set<String> {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptySet()
            val array = JSONArray(file.readText())
            val set = LinkedHashSet<String>(array.length())
            for (i in 0 until array.length()) {
                val uri = array.optString(i, "")
                if (uri.isNotBlank()) set.add(uri)
            }
            set
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun saveToDisk(context: Context, uris: Set<String>) {
        try {
            val file = File(context.filesDir, FILE_NAME)
            val array = JSONArray()
            uris.forEach { array.put(it) }
            file.writeText(array.toString())
        } catch (_: Exception) {
        }
    }
}
