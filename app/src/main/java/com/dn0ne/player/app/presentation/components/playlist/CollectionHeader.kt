package com.dn0ne.player.app.presentation.components.playlist

import android.net.Uri
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.domain.track.Playlist
import com.dn0ne.player.app.presentation.components.CoverArt

/**
 * Header of an album, artist, genre, folder or playlist page: cover art next to the name and
 * track count, which gives way to just the name when the top bar is collapsed.
 */
@Composable
fun BoxScope.CollectionHeader(
    playlist: Playlist,
    collapseFraction: Float
) {
    val name = playlist.name ?: stringResource(R.string.unknown)

    if (collapseFraction <= .3f) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 108.dp)
                .alpha(1f - collapseFraction / .3f)
        )
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 64.dp)
                .alpha((collapseFraction - .3f) / .7f)
        ) {
            val coverArtUris = playlist.trackList.map { it.coverArtUri }.distinct().take(4)
            val artModifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
            if (coverArtUris.size > 1) {
                FourArtsPreview(coverArtPreviewUris = coverArtUris, modifier = artModifier)
            } else {
                CoverArt(
                    uri = coverArtUris.firstOrNull() ?: Uri.EMPTY,
                    modifier = artModifier.clip(ShapeDefaults.Large)
                )
            }

            Spacer(modifier = Modifier.width(20.dp))

            Column {
                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.track_count_label,
                        playlist.trackList.size,
                        playlist.trackList.size
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
