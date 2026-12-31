package com.dn0ne.player.downloader.data

import android.content.Context
import com.dn0ne.player.downloader.domain.DownloadOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Applied to every yt-dlp call at the moment it is made, unlike [DownloadOptions] */
@Serializable
data class DownloaderConfig(
    val defaultOptions: DownloadOptions = DownloadOptions(),
    val unmeteredOnly: Boolean = false,
    val concurrentFragments: Int = 4,
    /** In KiB per second, 0 for no limit */
    val rateLimit: Int = 0,
    val proxy: String = "",
    val forceIpv4: Boolean = false,
    val useCookies: Boolean = false,
    val extraArguments: String = "",
    val autoUpdate: Boolean = true,
    val useNightlyBuilds: Boolean = false,
    val lastUpdateCheck: Long = 0L
)

class DownloaderSettings(context: Context) {
    private val sharedPreferences =
        context.getSharedPreferences("downloader-settings", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val configKey = "config"

    private val _config = MutableStateFlow(
        sharedPreferences.getString(configKey, null)?.let {
            runCatching { json.decodeFromString<DownloaderConfig>(it) }.getOrNull()
        } ?: DownloaderConfig()
    )
    val config = _config.asStateFlow()

    fun update(transform: (DownloaderConfig) -> DownloaderConfig) {
        val config = _config.updateAndGet(transform)
        with(sharedPreferences.edit()) {
            putString(configKey, json.encodeToString(config))
            apply()
        }
    }
}
