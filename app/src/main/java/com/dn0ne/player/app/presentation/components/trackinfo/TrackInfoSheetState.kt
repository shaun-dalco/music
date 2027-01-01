package com.dn0ne.player.app.presentation.components.trackinfo

import com.dn0ne.player.app.domain.track.Track

data class TrackInfoSheetState(
    val isShown: Boolean = false,
    val track: Track? = null,
    /** Opens the sheet on the metadata search instead of the track's info. */
    val startsWithSearch: Boolean = false,
    val showRisksOfMetadataEditingDialog: Boolean = true,
    val isCoverArtEditable: Boolean = true,
    val infoSearchSheetState: InfoSearchSheetState = InfoSearchSheetState(),
    val changesSheetState: ChangesSheetState = ChangesSheetState(),
    val manualInfoEditSheetState: ManualInfoEditSheetState = ManualInfoEditSheetState(),
    val lyricsControlSheetState: LyricsControlSheetState = LyricsControlSheetState()
)
