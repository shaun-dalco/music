package com.dn0ne.player.findmusic.domain

data class Download(
    val track: OnlineTrack,
    val state: DownloadState
)

sealed interface DownloadState {
    data object Queued : DownloadState
    data object WaitingToRetry : DownloadState

    /** @property progress from 0 to 1, or null while the size is unknown */
    data class Running(val progress: Float?) : DownloadState
    data object Completed : DownloadState
    data class Failed(val error: DownloadError) : DownloadState

    val isActive: Boolean get() = this is Queued || this is WaitingToRetry || this is Running
}

enum class DownloadError {
    Network,

    /** The provider no longer offers the file for download. */
    NotAvailable,
    UnsupportedFormat,
    NoSpace,
    FailedToSave
}
