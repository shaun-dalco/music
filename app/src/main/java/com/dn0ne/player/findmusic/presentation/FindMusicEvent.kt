package com.dn0ne.player.findmusic.presentation

import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField

sealed interface FindMusicEvent {
    data class OnSearch(val text: String) : FindMusicEvent
    data class OnSearchFieldChange(val field: SearchField) : FindMusicEvent
    data object OnLoadMoreClick : FindMusicEvent
    data class OnPreviewClick(val track: OnlineTrack) : FindMusicEvent
    data class OnDownloadClick(val tracks: List<OnlineTrack>) : FindMusicEvent
    data class OnCancelDownloadClick(val track: OnlineTrack) : FindMusicEvent
    data class OnSelectionToggle(val track: OnlineTrack) : FindMusicEvent
    data object OnSelectAllClick : FindMusicEvent
    data object OnClearSelection : FindMusicEvent

    data object OnScreenShown : FindMusicEvent
    data object OnScreenHidden : FindMusicEvent
}
