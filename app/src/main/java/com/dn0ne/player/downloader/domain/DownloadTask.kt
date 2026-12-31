package com.dn0ne.player.downloader.domain

import kotlinx.serialization.Serializable

@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val options: DownloadOptions,
    val playlist: PlaylistPosition? = null,
    val title: String = url,
    val uploader: String? = null,
    val thumbnailUrl: String? = null,
    val duration: Int = 0,
    /** Identifies the media regardless of the url it was found by */
    val mediaKey: String? = null,
    val state: DownloadState = DownloadState.Queued
)

@Serializable
data class PlaylistPosition(
    val title: String,
    val index: Int
)

@Serializable
data class SavedFile(
    val uri: String,
    val name: String,
    val isVideo: Boolean
)

enum class FailureReason { Playlist, Live, NoStorage, Other }

@Serializable
sealed interface DownloadState {
    @Serializable
    data object Queued : DownloadState

    @Serializable
    data object FetchingInfo : DownloadState

    /** @param progress from 0 to 1, null while it is unknown */
    @Serializable
    data class Downloading(val progress: Float? = null, val details: String = "") : DownloadState

    @Serializable
    data object Saving : DownloadState

    @Serializable
    data class Completed(
        val files: List<SavedFile>,
        val wasAlreadyDownloaded: Boolean = false
    ) : DownloadState

    @Serializable
    data class Failed(
        val reason: FailureReason = FailureReason.Other,
        val message: String = ""
    ) : DownloadState

    @Serializable
    data object Canceled : DownloadState

    val isRunning: Boolean
        get() = this is FetchingInfo || this is Downloading || this is Saving

    val isActive: Boolean
        get() = isRunning || this is Queued

    val isRestartable: Boolean
        get() = this is Failed || this is Canceled
}
