package com.dn0ne.player.app.presentation.components.home

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.domain.track.Playlist
import com.dn0ne.player.app.domain.track.Track
import com.dn0ne.player.app.presentation.components.CoverArt
import com.dn0ne.player.app.presentation.components.NothingYet
import com.dn0ne.player.app.presentation.components.playlist.FourArtsPreview
import com.dn0ne.player.app.presentation.components.topbar.Tab

private const val MaxItemsInRow = 12

@Composable
fun HomeScreen(
    trackList: List<Track>,
    playlists: List<Playlist>,
    albumPlaylists: List<Playlist>,
    artistPlaylists: List<Playlist>,
    onPlayAllClick: () -> Unit,
    onShuffleAllClick: () -> Unit,
    onTrackClick: (Track, Playlist) -> Unit,
    onPlaylistSelection: (Playlist) -> Unit,
    onAlbumPlaylistSelection: (Playlist) -> Unit,
    onArtistPlaylistSelection: (Playlist) -> Unit,
    onSeeAllClick: (Tab) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val recentlyAdded = remember(trackList) {
        Playlist(
            name = null,
            trackList = trackList.sortedByDescending { it.dateModified }.take(MaxItemsInRow)
        )
    }
    val albums = remember(albumPlaylists) { albumPlaylists.mostTracksFirst() }
    val artists = remember(artistPlaylists) { artistPlaylists.mostTracksFirst() }

    LazyColumn(
        contentPadding = PaddingValues(top = 24.dp, bottom = 200.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.tracks_on_device,
                            trackList.size,
                            trackList.size
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (trackList.isEmpty()) {
            item { NothingYet() }
        } else {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Button(
                        onClick = onPlayAllClick,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        ButtonContent(Icons.Rounded.PlayArrow, stringResource(R.string.play_all))
                    }
                    FilledTonalButton(
                        onClick = onShuffleAllClick,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        ButtonContent(Icons.Rounded.Shuffle, stringResource(R.string.shuffle_all))
                    }
                }
            }

            item {
                HomeSection(
                    title = stringResource(R.string.recently_added),
                    onSeeAllClick = { onSeeAllClick(Tab.Tracks) }
                ) {
                    items(items = recentlyAdded.trackList, key = { it.uri.toString() }) { track ->
                        HomeCard(
                            title = track.title ?: stringResource(R.string.unknown_title),
                            subtitle = track.artist ?: stringResource(R.string.unknown_artist),
                            coverArtUris = listOf(track.coverArtUri),
                            onClick = { onTrackClick(track, recentlyAdded) }
                        )
                    }
                }
            }
        }

        if (playlists.isNotEmpty()) {
            item {
                HomeSection(
                    title = stringResource(R.string.playlists),
                    onSeeAllClick = { onSeeAllClick(Tab.Playlists) }
                ) {
                    items(items = playlists.take(MaxItemsInRow)) { playlist ->
                        HomeCard(
                            title = playlist.name ?: stringResource(R.string.unknown),
                            subtitle = trackCount(playlist),
                            coverArtUris = playlist.trackList.take(4).map { it.coverArtUri },
                            onClick = { onPlaylistSelection(playlist) }
                        )
                    }
                }
            }
        }

        if (albums.isNotEmpty()) {
            item {
                HomeSection(
                    title = stringResource(R.string.albums),
                    onSeeAllClick = { onSeeAllClick(Tab.Albums) }
                ) {
                    items(items = albums) { album ->
                        HomeCard(
                            title = album.name ?: stringResource(R.string.unknown_album),
                            subtitle = trackCount(album),
                            coverArtUris = album.trackList.take(1).map { it.coverArtUri },
                            onClick = { onAlbumPlaylistSelection(album) }
                        )
                    }
                }
            }
        }

        if (artists.isNotEmpty()) {
            item {
                HomeSection(
                    title = stringResource(R.string.artists),
                    onSeeAllClick = { onSeeAllClick(Tab.Artists) }
                ) {
                    items(items = artists) { artist ->
                        HomeCard(
                            title = artist.name ?: stringResource(R.string.unknown_artist),
                            subtitle = trackCount(artist),
                            coverArtUris = artist.trackList.take(1).map { it.coverArtUri },
                            artShape = CircleShape,
                            textAlign = TextAlign.Center,
                            onClick = { onArtistPlaylistSelection(artist) }
                        )
                    }
                }
            }
        }
    }
}

/** Leaves out the group of untagged tracks, which would otherwise often come first. */
private fun List<Playlist>.mostTracksFirst(): List<Playlist> =
    filter { it.name != null }
        .sortedByDescending { it.trackList.size }
        .take(MaxItemsInRow)

@Composable
private fun trackCount(playlist: Playlist): String = pluralStringResource(
    R.plurals.track_count_label,
    playlist.trackList.size,
    playlist.trackList.size
)

@Composable
private fun ButtonContent(icon: ImageVector, text: String) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(ButtonDefaults.IconSize)
    )
    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
    Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun HomeSection(
    title: String,
    onSeeAllClick: () -> Unit,
    content: LazyListScope.() -> Unit
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSeeAllClick) {
                Text(text = stringResource(R.string.see_all))
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            content = content
        )
    }
}

@Composable
private fun HomeCard(
    title: String,
    subtitle: String,
    coverArtUris: List<Uri>,
    onClick: () -> Unit,
    artShape: Shape = ShapeDefaults.Large,
    textAlign: TextAlign = TextAlign.Start
) {
    Column(
        modifier = Modifier
            .clip(ShapeDefaults.Large)
            .clickable(onClick = onClick)
            .padding(8.dp)
            .width(132.dp)
    ) {
        if (coverArtUris.size > 1) {
            FourArtsPreview(
                coverArtPreviewUris = coverArtUris,
                containerShape = artShape,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            CoverArt(
                uri = coverArtUris.firstOrNull() ?: Uri.EMPTY,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(artShape)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
