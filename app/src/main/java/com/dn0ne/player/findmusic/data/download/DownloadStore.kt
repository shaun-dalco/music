package com.dn0ne.player.findmusic.data.download

import android.content.Context
import com.dn0ne.player.findmusic.domain.OnlineTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** @property uri where the track was saved, or null until the download is complete */
@Serializable
data class DownloadEntry(
    val track: OnlineTrack,
    val uri: String? = null
)

/** Remembers what was downloaded, to list it and to avoid downloading it again. */
class DownloadStore(context: Context) {
    private val sharedPreferences =
        context.getSharedPreferences("find-music-downloads", Context.MODE_PRIVATE)
    private val entriesKey = "entries"
    private val json = Json { ignoreUnknownKeys = true }

    private val _entries = MutableStateFlow(read())

    /** Newest first. */
    val entries = _entries.asStateFlow()

    fun find(key: String): DownloadEntry? = _entries.value.firstOrNull { it.track.key == key }

    fun put(vararg entries: DownloadEntry) = update { current ->
        val keys = entries.map { it.track.key }.toSet()
        entries.toList() + current.filterNot { it.track.key in keys }
    }

    fun markCompleted(key: String, uri: String) = update { current ->
        current.map { if (it.track.key == key) it.copy(uri = uri) else it }
    }

    fun remove(keys: Set<String>) = update { current ->
        current.filterNot { it.track.key in keys }
    }

    @Synchronized
    private fun update(transform: (List<DownloadEntry>) -> List<DownloadEntry>) {
        val updated = transform(_entries.value)
        _entries.value = updated
        with(sharedPreferences.edit()) {
            putString(entriesKey, json.encodeToString(updated))
            apply()
        }
    }

    private fun read(): List<DownloadEntry> = try {
        sharedPreferences.getString(entriesKey, null)
            ?.let { json.decodeFromString<List<DownloadEntry>>(it) }
            .orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}
