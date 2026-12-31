package com.dn0ne.player.app.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface PlayerRoutes {
    @Serializable
    data object Home : PlayerRoutes

    @Serializable
    data object Main : PlayerRoutes

    @Serializable
    data object FindMusic : PlayerRoutes

    @Serializable
    data object Downloader : PlayerRoutes

    @Serializable
    data object Playlist : PlayerRoutes

    @Serializable
    data object MutablePlaylist : PlayerRoutes
}
