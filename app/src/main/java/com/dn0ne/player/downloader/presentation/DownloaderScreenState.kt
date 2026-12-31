package com.dn0ne.player.downloader.presentation

import com.dn0ne.player.downloader.domain.MediaInfo

data class DownloaderScreenState(
    /** Set when something outside the section, such as a shared link, asks to show it */
    val isOpenRequested: Boolean = false,
    val page: DownloaderPage = DownloaderPage.Main,
    val input: String = "",
    val isInputInvalid: Boolean = false,
    val isLoading: Boolean = false,
    val loadingError: String? = null
)

sealed interface DownloaderPage {
    data object Main : DownloaderPage
    data object Settings : DownloaderPage
    data class Formats(val url: String, val info: MediaInfo) : DownloaderPage
    data class Playlist(val url: String, val info: MediaInfo) : DownloaderPage
}
