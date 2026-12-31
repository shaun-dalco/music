package com.dn0ne.player.downloader.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.topbar.LazyColumnWithCollapsibleTopBar
import com.dn0ne.player.downloader.domain.DownloadState
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.SavedFile
import com.dn0ne.player.downloader.presentation.components.DownloadTaskItem
import com.dn0ne.player.downloader.presentation.components.DownloaderTextField
import com.dn0ne.player.downloader.presentation.components.DownloaderTopBar

@Composable
fun DownloaderMainPage(
    viewModel: DownloaderViewModel,
    withPermission: (action: () -> Unit) -> Unit,
    onPlayClick: (SavedFile) -> Unit,
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.tasks.collectAsState()
    val isWaitingForNetwork by viewModel.isWaitingForNetwork.collectAsState()
    val sortedTasks by remember {
        derivedStateOf {
            // What is in progress goes first, in the order of the queue, then the most recent
            val (active, finished) = tasks.partition { it.state.isActive }
            active + finished.asReversed()
        }
    }
    var collapseFraction by remember { mutableFloatStateOf(0f) }

    LazyColumnWithCollapsibleTopBar(
        topBarContent = {
            DownloaderTopBar(
                title = stringResource(R.string.downloader),
                collapseFraction = collapseFraction,
                onBackClick = null
            ) {
                IconButton(onClick = viewModel::openSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings)
                    )
                }
            }
        },
        // Lower than elsewhere, so that the queue fits on the screen below the options
        maxTopBarHeight = 120.dp,
        maxTopBarHeightLandscape = 90.dp,
        collapseFraction = { collapseFraction = it },
        contentPadding = PaddingValues(horizontal = 16.dp),
        contentVerticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.safeDrawingPadding()
    ) {
        item(key = "input") {
            DownloaderInput(viewModel = viewModel, withPermission = withPermission)
        }

        if (isWaitingForNetwork) {
            item(key = "network") {
                Text(
                    text = stringResource(R.string.downloader_waiting_for_wifi),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        items(items = sortedTasks, key = { it.id }) { task ->
            DownloadTaskItem(
                task = task,
                onCancelClick = { viewModel.cancel(task) },
                onRetryClick = { withPermission { viewModel.retry(task) } },
                onRemoveClick = { viewModel.remove(task) },
                onChooseItemsClick = { viewModel.choosePlaylistItems(task.url) },
                onPlayClick = onPlayClick,
                modifier = Modifier.animateItem()
            )
        }

        if (sortedTasks.any { it.state is DownloadState.Completed }) {
            item(key = "clear") {
                TextButton(
                    onClick = viewModel::removeFinished,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.downloader_clear_finished))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloaderInput(
    viewModel: DownloaderViewModel,
    withPermission: (action: () -> Unit) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val config by viewModel.config.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DownloaderTextField(
                value = state.input,
                onValueChange = viewModel::changeInput,
                placeholder = stringResource(R.string.downloader_link),
                singleLine = false,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    viewModel.changeInput(
                        if (state.input.isEmpty()) {
                            clipboardManager.getText()?.text.orEmpty()
                        } else ""
                    )
                }
            ) {
                Icon(
                    imageVector = if (state.input.isEmpty()) {
                        Icons.Rounded.ContentPaste
                    } else Icons.Rounded.Close,
                    contentDescription = stringResource(
                        if (state.input.isEmpty()) {
                            R.string.downloader_paste
                        } else R.string.downloader_clear
                    )
                )
            }
        }

        val error = if (state.isInputInvalid) {
            stringResource(R.string.downloader_invalid_link)
        } else state.loadingError?.ifBlank { stringResource(R.string.downloader_error) }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DownloadType.entries.forEach { type ->
                FilterChip(
                    selected = config.defaultOptions.type == type,
                    onClick = { viewModel.changeOptions { it.copy(type = type) } },
                    label = {
                        Text(
                            text = stringResource(
                                when (type) {
                                    DownloadType.Audio -> R.string.audio
                                    DownloadType.Video -> R.string.downloader_video
                                }
                            )
                        )
                    }
                )
            }
        }

        if (state.isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text(
                    text = stringResource(R.string.downloader_fetching),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = viewModel::cancelLoading) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        withPermission(viewModel::downloadInput)
                    }
                ) {
                    Text(text = stringResource(R.string.downloader_download))
                }
                FilledTonalButton(
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.chooseFormat()
                    }
                ) {
                    Text(text = stringResource(R.string.downloader_choose_format))
                }
                FilledTonalButton(
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.choosePlaylistItems()
                    }
                ) {
                    Text(text = stringResource(R.string.downloader_choose_items))
                }
            }
        }

        Text(
            text = stringResource(R.string.downloader_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
