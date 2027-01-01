package com.dn0ne.player.findmusic.presentation.components

import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.CoverArt
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarController
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarEvent
import com.dn0ne.player.findmusic.data.provider.YouTubeMusicProvider
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.DownloadError
import com.dn0ne.player.findmusic.domain.DownloadState
import com.dn0ne.player.findmusic.presentation.PreviewState
import com.dn0ne.player.findmusic.presentation.TrackItem
import kotlinx.coroutines.launch

/** Tapping the row previews the track or opens its page, or selects it in selection mode. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnlineTrackItem(
    item: TrackItem,
    preview: PreviewState?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = item.track
    Row(
        modifier = modifier
            .clip(ShapeDefaults.Medium)
            .combinedClickable(
                onLongClick = onLongClick,
                onClick = onClick
            )
            .background(
                color = when {
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    preview != null -> MaterialTheme.colorScheme.surfaceContainerLow
                    else -> Color.Transparent
                }
            )
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreviewArtwork(
            artworkUrl = track.artworkUrl,
            opensPageOn = item.providerName.takeIf { track.previewUrl == null },
            preview = preview,
            isSelected = isSelected
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (track.providerId == YouTubeMusicProvider.ID) {
                    Icon(
                        painter = painterResource(R.drawable.ic_youtube),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(18.dp)
                    )
                }
                StatusLine(item = item, hasPreviewFailed = preview?.hasFailed == true)
            }
        }

        DownloadButton(
            item = item,
            onDownloadClick = onDownloadClick,
            onCancelClick = onCancelClick
        )
        PageMenu(item = item)
    }
}

@Composable
private fun PreviewArtwork(
    artworkUrl: String?,
    opensPageOn: String?,
    preview: PreviewState?,
    isSelected: Boolean
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(60.dp)
            .clip(ShapeDefaults.Small)
    ) {
        CoverArt(
            uri = artworkUrl?.let { Uri.parse(it) } ?: Uri.EMPTY,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(ShapeDefaults.ExtraLarge)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = .8f))
        ) {
            when {
                isSelected -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.selected)
                )

                preview?.isLoading == true -> CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )

                preview?.isPlaying == true -> Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = stringResource(R.string.pause_preview)
                )

                opensPageOn != null -> Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.open_on_provider, opensPageOn),
                    modifier = Modifier.size(20.dp)
                )

                else -> Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.play_preview)
                )
            }
        }
    }
}

@Composable
private fun StatusLine(item: TrackItem, hasPreviewFailed: Boolean) {
    val download = item.download
    val failure = when {
        download is DownloadState.Failed -> stringResource(download.error.messageId)
        hasPreviewFailed -> stringResource(R.string.preview_failed)
        else -> null
    }

    Text(
        text = failure ?: when (download) {
            DownloadState.Queued -> stringResource(R.string.download_queued)
            DownloadState.WaitingToRetry -> stringResource(R.string.download_waiting_to_retry)
            is DownloadState.Running -> download.progress?.let {
                stringResource(R.string.downloading_percent, (it * 100).toInt())
            } ?: stringResource(R.string.downloading)

            else -> listOfNotNull(
                item.track.durationSeconds.takeIf { it > 0 }
                    ?.let { DateUtils.formatElapsedTime(it.toLong()) },
                item.track.quality.label(),
                item.providerName
            ).joinToString(" • ")
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (failure != null) {
            MaterialTheme.colorScheme.error
        } else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun AudioQuality.label(): String? = when {
    isOriginal && format != null -> stringResource(R.string.quality_original_format, format)
    isOriginal -> stringResource(R.string.quality_original)
    bitrateKbps != null -> stringResource(R.string.quality_bitrate, format.orEmpty(), bitrateKbps)
    isVariableBitrate -> stringResource(R.string.quality_vbr, format.orEmpty())
    else -> format
}

private val DownloadError.messageId: Int
    get() = when (this) {
        DownloadError.Network -> R.string.download_error_network
        DownloadError.NotAvailable -> R.string.download_error_not_available
        DownloadError.UnsupportedFormat -> R.string.download_error_unsupported_format
        DownloadError.NoSpace -> R.string.download_error_no_space
        DownloadError.FailedToSave -> R.string.download_error_failed_to_save
    }

@Composable
private fun DownloadButton(
    item: TrackItem,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val download = item.download
    when {
        item.isDownloaded -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.in_your_library),
                tint = MaterialTheme.colorScheme.primary
            )
        }

        download?.isActive == true -> Box(contentAlignment = Alignment.Center) {
            val progress = (download as? DownloadState.Running)?.progress
            if (progress != null) {
                CircularProgressIndicator(
                    progress = { progress },
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(36.dp)
                )
            } else {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = onCancelClick) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cancel_download),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        item.canDownload -> IconButton(onClick = onDownloadClick) {
            if (download is DownloadState.Failed) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.retry_download)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.download)
                )
            }
        }
    }
}

/** Copies the track's link, and opens its page and licence, which the providers' terms ask for. */
@Composable
private fun PageMenu(item: TrackItem) {
    val uriHandler = LocalUriHandler.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    var isExpanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { isExpanded = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.track_menu_button)
            )
        }

        DropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            shape = ShapeDefaults.Medium
        ) {
            val links = listOfNotNull(
                stringResource(R.string.open_on_provider, item.providerName) to item.track.pageUrl,
                item.track.licenseUrl
                    ?.takeIf { it.startsWith("http") }
                    ?.let { stringResource(R.string.view_licence) to it }
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.copy_link)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null
                    )
                },
                onClick = {
                    isExpanded = false
                    clipboardManager.setText(AnnotatedString(item.track.pageUrl))
                    // Newer versions of Android show what was copied themselves
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        coroutineScope.launch {
                            SnackbarController.sendEvent(
                                SnackbarEvent(message = R.string.link_copied)
                            )
                        }
                    }
                }
            )
            links.forEach { (label, url) ->
                DropdownMenuItem(
                    text = { Text(text = label) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        isExpanded = false
                        uriHandler.openUri(url)
                    }
                )
            }
        }
    }
}
