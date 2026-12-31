package com.dn0ne.player.app.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.dn0ne.player.R

/**
 * Sections shown in the navigation bar, in display order.
 *
 * To add a section, add its route to [PlayerRoutes], an entry here, and a matching
 * `composable` to the NavHost in PlayerScreen.
 */
enum class TopLevelDestination(
    val route: PlayerRoutes,
    @StringRes val labelResId: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    Home(
        route = PlayerRoutes.Home,
        labelResId = R.string.home,
        icon = Icons.Outlined.Home,
        selectedIcon = Icons.Rounded.Home
    ),
    Library(
        route = PlayerRoutes.Main,
        labelResId = R.string.library,
        icon = Icons.Outlined.LibraryMusic,
        selectedIcon = Icons.Rounded.LibraryMusic
    ),
    FindMusic(
        route = PlayerRoutes.FindMusic,
        labelResId = R.string.find_music,
        icon = Icons.Outlined.TravelExplore,
        selectedIcon = Icons.Rounded.TravelExplore
    ),
    Downloader(
        route = PlayerRoutes.Downloader,
        labelResId = R.string.downloader,
        icon = Icons.Outlined.Download,
        selectedIcon = Icons.Rounded.Download
    );

    companion object {
        fun of(destination: NavDestination?): TopLevelDestination? =
            entries.firstOrNull { destination?.hasRoute(it.route::class) == true }
    }
}

/**
 * Switches to [target], keeping the scroll position and selected tab of the section being left.
 * Pages opened inside a section are closed first, because they all share one selected playlist.
 */
fun NavController.navigateToTopLevel(target: TopLevelDestination) {
    popToTopLevel()
    if (TopLevelDestination.of(currentDestination) == target) return

    navigate(target.route) {
        popUpTo(TopLevelDestination.Home.route) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/** Opens an album, artist, genre, folder or playlist page on top of the current section. */
fun NavController.openCollection(route: PlayerRoutes) {
    popToTopLevel()
    navigate(route)
}

private fun NavController.popToTopLevel() {
    while (TopLevelDestination.of(currentDestination) == null) {
        if (!popBackStack()) return
    }
}
