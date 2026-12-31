package com.dn0ne.player.downloader.presentation

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.topbar.LazyColumnWithCollapsibleTopBar
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.MediaFormat
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.presentation.components.DownloaderTextField
import com.dn0ne.player.downloader.presentation.components.DownloaderTopBar
import kotlin.math.roundToInt

@Composable
fun FormatsPage(
    info: MediaInfo,
    onFormatClick: (formatId: String, type: DownloadType, title: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var collapseFraction by remember { mutableFloatStateOf(0f) }
    var title by rememberSaveable { mutableStateOf(info.title.orEmpty()) }
    val audioTitle = stringResource(R.string.audio)
    val videoTitle = stringResource(R.string.downloader_video)

    LazyColumnWithCollapsibleTopBar(
        topBarContent = {
            DownloaderTopBar(
                title = stringResource(R.string.downloader_choose_format),
                collapseFraction = collapseFraction,
                onBackClick = onBackClick
            )
        },
        collapseFraction = { collapseFraction = it },
        contentPadding = PaddingValues(horizontal = 16.dp),
        contentVerticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.safeDrawingPadding()
    ) {
        item(key = "title") {
            DownloaderTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = stringResource(R.string.title),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (info.audioFormats.isEmpty() && info.videoFormats.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.downloader_no_formats),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        formats(audioTitle, info.audioFormats) {
            onFormatClick(it.formatId, DownloadType.Audio, title)
        }
        formats(videoTitle, info.videoFormats) {
            onFormatClick(it.formatId, DownloadType.Video, title)
        }
    }
}

private fun LazyListScope.formats(
    title: String,
    formats: List<MediaFormat>,
    onClick: (MediaFormat) -> Unit
) {
    if (formats.isEmpty()) return
    item(key = title) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
    items(items = formats) { format ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeDefaults.Large)
                .clickable { onClick(format) }
                .background(color = MaterialTheme.colorScheme.surfaceContainer)
                .padding(16.dp)
        ) {
            val context = LocalContext.current
            val resolution = format.height?.let { height ->
                "${height.roundToInt()}p" +
                        (format.fps?.roundToInt()?.takeIf { it > 30 }?.toString() ?: "")
            }
            val bitrate = (format.abr?.takeIf { !format.hasVideo && it > 0 } ?: format.tbr)
                ?.takeIf { it > 0 }
                ?.let { stringResource(R.string.downloader_kbps, it.roundToInt()) }

            Text(
                text = listOfNotNull(resolution, format.ext?.uppercase(), bitrate)
                    .joinToString(" • ").ifEmpty { format.formatId },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = listOfNotNull(
                    format.vcodec?.takeIf { it != "none" },
                    format.acodec?.takeIf { it != "none" },
                    format.size?.let { Formatter.formatShortFileSize(context, it.toLong()) },
                    format.note
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
