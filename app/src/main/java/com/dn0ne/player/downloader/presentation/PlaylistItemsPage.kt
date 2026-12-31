package com.dn0ne.player.downloader.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.topbar.LazyColumnWithCollapsibleTopBar
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.presentation.components.DownloaderTopBar
import com.dn0ne.player.downloader.presentation.components.MediaThumbnail
import com.dn0ne.player.downloader.presentation.components.toDurationText

@Composable
fun PlaylistItemsPage(
    info: MediaInfo,
    onDownloadClick: (indices: Set<Int>) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Entries without a link are private or deleted
    val entries = remember(info) {
        info.entries.orEmpty().withIndex().filter { it.value?.link != null }
    }
    val allIndices = remember(entries) { entries.map { it.index }.toSet() }
    var selected by remember(entries) { mutableStateOf(allIndices) }
    var collapseFraction by remember { mutableFloatStateOf(0f) }

    LazyColumnWithCollapsibleTopBar(
        topBarContent = {
            DownloaderTopBar(
                title = info.title ?: stringResource(R.string.downloader_choose_items),
                collapseFraction = collapseFraction,
                onBackClick = onBackClick
            ) {
                val isAllSelected = selected.size == allIndices.size
                IconButton(onClick = { selected = if (isAllSelected) emptySet() else allIndices }) {
                    Icon(
                        imageVector = if (isAllSelected) {
                            Icons.Rounded.Deselect
                        } else Icons.Rounded.SelectAll,
                        contentDescription = stringResource(
                            if (isAllSelected) {
                                R.string.downloader_select_none
                            } else R.string.select_all
                        )
                    )
                }
            }
        },
        collapseFraction = { collapseFraction = it },
        contentPadding = PaddingValues(horizontal = 16.dp),
        contentVerticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.safeDrawingPadding()
    ) {
        item(key = "download") {
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.downloader_no_formats),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Button(
                    onClick = { onDownloadClick(selected) },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.downloader_download_count, selected.size, selected.size
                        )
                    )
                }
            }
        }

        items(items = entries, key = { it.index }) { (index, entry) ->
            if (entry == null) return@items
            val isSelected = index in selected
            val onToggle = { selected = if (isSelected) selected - index else selected + index }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ShapeDefaults.Large)
                    .clickable(onClick = onToggle)
                    .padding(vertical = 4.dp)
            ) {
                Checkbox(checked = isSelected, onCheckedChange = { onToggle() })
                MediaThumbnail(
                    url = entry.thumbnails?.lastOrNull()?.url,
                    icon = Icons.Rounded.MusicNote
                )
                Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = entry.title ?: entry.link.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            entry.uploader ?: entry.channel,
                            entry.duration?.toInt()?.takeIf { it > 0 }?.toDurationText()
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
