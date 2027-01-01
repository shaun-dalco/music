package com.dn0ne.player.app.presentation.components.trackinfo

import com.dn0ne.player.app.domain.metadata.MetadataSearchResult

data class InfoSearchSheetState(
    val isLoading: Boolean = false,
    /** What the search box starts with, such as "Artist - Title". */
    val initialQuery: String = "",
    val isNothingFound: Boolean = false,
    val searchResults: List<MetadataSearchResult> = emptyList()
)