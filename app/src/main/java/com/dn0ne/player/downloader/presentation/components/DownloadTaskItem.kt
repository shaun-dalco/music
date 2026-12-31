package com.dn0ne.player.downloader.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.dn0ne.player.R
import com.dn0ne.player.downloader.domain.DownloadState
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.FailureReason
import com.dn0ne.player.downloader.domain.SavedFile

@Composable
fun DownloadTaskItem(
    task: DownloadTask,
    onCancelClick: () -> Unit,
    onRetryClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onChooseItemsClick: () -> Unit,
    onPlayClick: (SavedFile) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = task.state

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeDefaults.Large)
            .background(color = MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp)
    ) {
        MediaThumbnail(
            url = task.thumbnailUrl,
            icon = if (task.options.type == DownloadType.Video) {
                Icons.Rounded.Videocam
            } else Icons.Rounded.MusicNote
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val details = listOfNotNull(
                task.uploader,
                task.duration.takeIf { it > 0 }?.toDurationText()
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TaskStatus(state = state)
        }

        when {
            state is DownloadState.Completed -> {
                state.files.firstOrNull()?.let { file ->
                    TaskButton(Icons.Rounded.PlayArrow, R.string.downloader_play) {
                        onPlayClick(file)
                    }
                }
            }

            state is DownloadState.Failed && state.reason == FailureReason.Playlist -> {
                TaskButton(
                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                    R.string.downloader_choose_items,
                    onChooseItemsClick
                )
            }

            state.isRestartable -> {
                TaskButton(Icons.Rounded.Refresh, R.string.downloader_retry, onRetryClick)
            }
        }
        when {
            // Takes a moment and can't be interrupted
            state is DownloadState.Saving -> {}
            state.isActive -> TaskButton(Icons.Rounded.Close, R.string.cancel, onCancelClick)
            else -> TaskButton(Icons.Rounded.Close, R.string.downloader_remove, onRemoveClick)
        }
    }
}

@Composable
private fun TaskStatus(state: DownloadState) {
    val text = when (state) {
        DownloadState.Queued -> stringResource(R.string.downloader_queued)
        DownloadState.FetchingInfo -> stringResource(R.string.downloader_fetching)
        is DownloadState.Downloading -> state.progress?.let { "${(it * 100).toInt()}%" }
            ?: stringResource(R.string.downloader_preparing)

        DownloadState.Saving -> stringResource(R.string.downloader_saving)
        is DownloadState.Completed -> stringResource(
            if (state.wasAlreadyDownloaded) {
                R.string.downloader_already_downloaded
            } else R.string.downloader_completed
        )

        DownloadState.Canceled -> stringResource(R.string.downloader_canceled)
        is DownloadState.Failed -> when (state.reason) {
            FailureReason.Playlist -> stringResource(R.string.downloader_error_playlist)
            FailureReason.Live -> stringResource(R.string.downloader_error_live)
            FailureReason.NoStorage -> stringResource(R.string.downloader_error_storage)
            FailureReason.Other -> state.message.ifBlank { stringResource(R.string.downloader_error) }
        }
    }

    if (state.isRunning) {
        Spacer(modifier = Modifier.height(6.dp))
        val progress = (state as? DownloadState.Downloading)?.progress
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
    // Selectable so that an error can be copied
    SelectionContainer {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (state is DownloadState.Failed) {
                MaterialTheme.colorScheme.error
            } else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TaskButton(icon: ImageVector, description: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(imageVector = icon, contentDescription = stringResource(description))
    }
}

@Composable
fun MediaThumbnail(url: String?, icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(56.dp)
            .clip(ShapeDefaults.Medium)
            .background(color = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url.replaceFirst("http://", "https://"),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

fun Int.toDurationText(): String {
    val hours = this / 3600
    val minutes = this % 3600 / 60
    val seconds = this % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else "%d:%02d".format(minutes, seconds)
}
