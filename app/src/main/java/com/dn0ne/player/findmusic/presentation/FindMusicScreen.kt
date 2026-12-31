package com.dn0ne.player.findmusic.presentation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dn0ne.player.R
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarController
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarEvent
import com.dn0ne.player.app.presentation.components.trackinfo.SearchField as SearchTextField
import com.dn0ne.player.findmusic.data.ProviderError
import com.dn0ne.player.findmusic.data.provider.MusicProvider
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.presentation.components.OnlineTrackItem
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/** @param onPreviewStart called before a preview plays, to pause the main player */
@Composable
fun FindMusicScreen(
    onPreviewStart: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FindMusicViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val preview by viewModel.previewState.collectAsStateWithLifecycle()

    LifecycleStartEffect(Unit) {
        viewModel.onEvent(FindMusicEvent.OnScreenShown)
        onStopOrDispose {
            viewModel.onEvent(FindMusicEvent.OnScreenHidden)
        }
    }

    val download = rememberDownloadWithPermission { tracks ->
        viewModel.onEvent(FindMusicEvent.OnDownloadClick(tracks))
    }

    FindMusicContent(
        state = state,
        preview = preview,
        unconfiguredProviderNames = viewModel.unconfiguredProviderNames,
        providersWithTerms = viewModel.providersWithTerms,
        onDownload = download,
        onEvent = { event ->
            if (event is FindMusicEvent.OnPreviewClick) onPreviewStart()
            viewModel.onEvent(event)
        },
        modifier = modifier
    )
}

@Composable
fun FindMusicContent(
    state: FindMusicState,
    preview: PreviewState,
    unconfiguredProviderNames: List<String>,
    providersWithTerms: List<MusicProvider>,
    onDownload: (List<OnlineTrack>) -> Unit,
    onEvent: (FindMusicEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    val isInSelectionMode = state.selectedKeys.isNotEmpty()
    val uriHandler = LocalUriHandler.current

    BackHandler(enabled = showDownloads) { showDownloads = false }
    BackHandler(enabled = isInSelectionMode) { onEvent(FindMusicEvent.OnClearSelection) }

    Column(modifier = modifier.safeDrawingPadding()) {
        if (isInSelectionMode) {
            SelectionBar(
                selectedCount = state.selectedKeys.size,
                onCloseClick = { onEvent(FindMusicEvent.OnClearSelection) },
                onSelectAllClick = { onEvent(FindMusicEvent.OnSelectAllClick) },
                onDownloadClick = {
                    onDownload(
                        state.results
                            .filter { it.track.key in state.selectedKeys }
                            .map { it.track }
                    )
                }
            )
        } else {
            TopBar(
                showDownloads = showDownloads,
                activeDownloadCount = state.activeDownloadCount,
                onBackClick = { showDownloads = false },
                onDownloadsClick = { showDownloads = true }
            )
        }

        if (!showDownloads) {
            SearchTextField(
                onSearch = { onEvent(FindMusicEvent.OnSearch(it)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            SearchFieldChips(
                selected = state.searchField,
                onSelect = { onEvent(FindMusicEvent.OnSearchFieldChange(it)) }
            )
        }

        if (state.isLoading && !showDownloads) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val items = if (showDownloads) state.downloads else state.results
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // The mini player floats over the end of the list
            contentPadding = PaddingValues(start = 16.dp, end = 8.dp, bottom = 200.dp)
        ) {
            if (!showDownloads) {
                items(state.errors) { ErrorText(it) }

                if (!state.hasSearched) {
                    item { Introduction(unconfiguredProviderNames, providersWithTerms) }
                }

                if (items.isNotEmpty()) {
                    item {
                        ResultsHeader(
                            count = items.size,
                            downloadable = items.filter { it.canDownload }.map { it.track },
                            onDownloadAllClick = onDownload
                        )
                    }
                }
            }

            val isEmpty = items.isEmpty() && when {
                showDownloads -> true
                else -> state.hasSearched && !state.isLoading && state.errors.isEmpty()
            }
            if (isEmpty) {
                item {
                    MessageText(
                        stringResource(
                            if (showDownloads) R.string.no_downloads_yet
                            else R.string.no_online_tracks_found
                        )
                    )
                }
            }

            items(items = items, key = { it.track.key }) { item ->
                OnlineTrackItem(
                    item = item,
                    preview = preview.takeIf { it.trackKey == item.track.key },
                    isSelected = item.track.key in state.selectedKeys,
                    onClick = {
                        when {
                            isInSelectionMode -> if (item.canDownload) {
                                onEvent(FindMusicEvent.OnSelectionToggle(item.track))
                            }

                            item.track.previewUrl != null ->
                                onEvent(FindMusicEvent.OnPreviewClick(item.track))

                            else -> uriHandler.openUri(item.track.pageUrl)
                        }
                    },
                    onLongClick = {
                        if (item.canDownload && !showDownloads) {
                            onEvent(FindMusicEvent.OnSelectionToggle(item.track))
                        }
                    },
                    onDownloadClick = { onDownload(listOf(item.track)) },
                    onCancelClick = { onEvent(FindMusicEvent.OnCancelDownloadClick(item.track)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                )
            }

            if (state.canLoadMore && !showDownloads) {
                item {
                    TextButton(
                        onClick = { onEvent(FindMusicEvent.OnLoadMoreClick) },
                        enabled = !state.isLoadingMore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(
                                if (state.isLoadingMore) R.string.loading else R.string.load_more
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    showDownloads: Boolean,
    activeDownloadCount: Int,
    onBackClick: () -> Unit,
    onDownloadsClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 12.dp)
    ) {
        if (showDownloads) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = stringResource(R.string.back)
                )
            }
        }

        Text(
            text = stringResource(if (showDownloads) R.string.downloads else R.string.find_music),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.Center)
        )

        if (!showDownloads) {
            IconButton(
                onClick = onDownloadsClick,
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                BadgedBox(
                    badge = {
                        if (activeDownloadCount > 0) {
                            Badge { Text(text = activeDownloadCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = stringResource(R.string.downloads)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(
    selectedCount: Int,
    onCloseClick: () -> Unit,
    onSelectAllClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 12.dp)
    ) {
        IconButton(onClick = onCloseClick) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.back)
            )
        }
        Text(
            text = selectedCount.toString(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSelectAllClick) {
            Icon(
                imageVector = Icons.Rounded.SelectAll,
                contentDescription = stringResource(R.string.select_all)
            )
        }
        IconButton(onClick = onDownloadClick) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = stringResource(R.string.download_selected)
            )
        }
    }
}

@Composable
private fun SearchFieldChips(
    selected: SearchField,
    onSelect: (SearchField) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        SearchField.entries.forEach { field ->
            FilterChip(
                selected = field == selected,
                onClick = { onSelect(field) },
                label = {
                    Text(
                        text = stringResource(
                            when (field) {
                                SearchField.All -> R.string.search_everything
                                SearchField.Title -> R.string.title
                                SearchField.Artist -> R.string.artist
                                SearchField.Album -> R.string.album
                                SearchField.Genre -> R.string.genre
                            }
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun ResultsHeader(
    count: Int,
    downloadable: List<OnlineTrack>,
    onDownloadAllClick: (List<OnlineTrack>) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp)
    ) {
        Text(
            text = pluralStringResource(R.plurals.online_tracks, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (downloadable.size > 1) {
            TextButton(onClick = { onDownloadAllClick(downloadable) }) {
                Icon(imageVector = Icons.Rounded.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.download_all, downloadable.size))
            }
        }
    }
}

@Composable
private fun Introduction(
    unconfiguredProviderNames: List<String>,
    providersWithTerms: List<MusicProvider>
) {
    Column {
        MessageText(stringResource(R.string.find_music_explain))
        unconfiguredProviderNames.forEach {
            MessageText(stringResource(R.string.provider_needs_key, it))
        }
        providersWithTerms.forEach { ProviderTermsText(it) }
    }
}

@Composable
private fun ProviderTermsText(provider: MusicProvider) {
    val terms = provider.terms ?: return
    val uriHandler = LocalUriHandler.current

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        MessageText(stringResource(R.string.provider_terms_explain, provider.name))
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { uriHandler.openUri(terms.termsUrl) }) {
                Text(text = stringResource(R.string.provider_terms))
            }
            TextButton(onClick = { uriHandler.openUri(terms.privacyPolicyUrl) }) {
                Text(text = stringResource(R.string.provider_privacy_policy))
            }
        }
    }
}

@Composable
private fun ErrorText(error: ProviderError) {
    Text(
        text = stringResource(
            when (error.error) {
                DataError.Network.NoInternet -> R.string.provider_no_internet
                DataError.Network.Unauthorized,
                DataError.Network.Forbidden -> R.string.provider_rejected_key

                DataError.Network.QuotaExceeded -> R.string.provider_daily_limit
                DataError.Network.ServiceUnavailable -> R.string.provider_busy
                else -> R.string.provider_failed
            },
            error.provider.name
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(8.dp)
    )
}

@Composable
private fun MessageText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    )
}

/**
 * Asks for what a download needs first: storage access up to Android 9, and notifications from
 * Android 13. Downloads work without notifications, so refusing those doesn't stop them.
 */
@Composable
private fun rememberDownloadWithPermission(
    onDownload: (List<OnlineTrack>) -> Unit
): (List<OnlineTrack>) -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var pendingTracks by remember { mutableStateOf(emptyList<OnlineTrack>()) }
    var hasAskedForNotifications by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onDownload(pendingTracks)
        } else {
            coroutineScope.launch {
                SnackbarController.sendEvent(
                    SnackbarEvent(message = R.string.download_needs_storage)
                )
            }
        }
        pendingTracks = emptyList()
    }

    return { tracks ->
        val permission = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                Manifest.permission.WRITE_EXTERNAL_STORAGE

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasAskedForNotifications ->
                Manifest.permission.POST_NOTIFICATIONS

            else -> null
        }

        if (permission == null || context.isGranted(permission)) {
            onDownload(tracks)
        } else {
            hasAskedForNotifications = true
            pendingTracks = tracks
            launcher.launch(permission)
        }
    }
}

private fun Context.isGranted(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
