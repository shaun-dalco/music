package com.dn0ne.player.findmusic.presentation

import com.dn0ne.player.findmusic.data.ProviderError
import com.dn0ne.player.findmusic.domain.DownloadState
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField

data class FindMusicState(
    val searchField: SearchField = SearchField.All,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val canLoadMore: Boolean = false,
    val errors: List<ProviderError> = emptyList(),
    val results: List<TrackItem> = emptyList(),
    val downloads: List<TrackItem> = emptyList(),
    val selectedKeys: Set<String> = emptySet()
) {
    val activeDownloadCount: Int get() = downloads.count { it.download?.isActive == true }
}

/** @property download null if the track was never downloaded */
data class TrackItem(
    val track: OnlineTrack,
    val providerName: String,
    val download: DownloadState?,
    val isInLibrary: Boolean
) {
    val isDownloaded: Boolean get() = isInLibrary || download is DownloadState.Completed

    val canDownload: Boolean
        get() = track.downloadUrl != null && !isDownloaded && download?.isActive != true
}
