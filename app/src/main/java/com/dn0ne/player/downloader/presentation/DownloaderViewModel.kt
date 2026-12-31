package com.dn0ne.player.downloader.presentation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarController
import com.dn0ne.player.app.presentation.components.snackbar.SnackbarEvent
import com.dn0ne.player.downloader.data.DownloadException
import com.dn0ne.player.downloader.data.DownloadQueue
import com.dn0ne.player.downloader.data.DownloaderConfig
import com.dn0ne.player.downloader.data.DownloaderSettings
import com.dn0ne.player.downloader.data.YtDlpEngine
import com.dn0ne.player.downloader.domain.DownloadOptions
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.PlaylistPosition
import com.dn0ne.player.downloader.domain.findUrls
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class DownloaderViewModel(
    private val queue: DownloadQueue,
    private val engine: YtDlpEngine,
    private val settings: DownloaderSettings
) : ViewModel() {
    private val _state = MutableStateFlow(DownloaderSheetState())
    val state = _state.asStateFlow()

    val tasks = queue.tasks
    val config = settings.config
    val isWaitingForNetwork = queue.isWaitingForNetwork.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = false
    )

    private val _version = MutableStateFlow<String?>(null)
    val version = _version.asStateFlow()

    private val _isUpdating = MutableStateFlow(false)
    val isUpdating = _isUpdating.asStateFlow()

    private var loadingJob: Job? = null

    fun open(sharedText: String? = null) {
        _state.update {
            if (sharedText == null) {
                it.copy(isShown = true)
            } else {
                loadingJob?.cancel()
                DownloaderSheetState(
                    isShown = true,
                    input = sharedText.findUrls().joinToString("\n").ifEmpty { sharedText }
                )
            }
        }
    }

    fun close() {
        cancelLoading()
        _state.update { it.copy(isShown = false, page = DownloaderPage.Main, loadingError = null) }
    }

    fun back() {
        if (_state.value.page == DownloaderPage.Main) close() else {
            _state.update { it.copy(page = DownloaderPage.Main) }
        }
    }

    fun openSettings() {
        _state.update { it.copy(page = DownloaderPage.Settings) }
        viewModelScope.launch { _version.value = engine.version() }
    }

    fun changeInput(value: String) {
        _state.update { it.copy(input = value, isInputInvalid = false, loadingError = null) }
    }

    fun changeOptions(transform: (DownloadOptions) -> DownloadOptions) {
        settings.update { it.copy(defaultOptions = transform(it.defaultOptions)) }
    }

    fun changeConfig(transform: (DownloaderConfig) -> DownloaderConfig) = settings.update(transform)

    fun downloadInput() {
        val urls = requireUrls() ?: return
        queue.enqueue(urls.map { newTask(it, settings.config.value.defaultOptions) })
        clearInput()
    }

    fun chooseFormat() {
        val url = requireUrls()?.first() ?: return
        load(url, isPlaylist = false)
    }

    fun choosePlaylistItems(url: String? = null) {
        load(url ?: requireUrls()?.first() ?: return, isPlaylist = true)
    }

    fun cancelLoading() {
        loadingJob?.cancel()
        _state.update { it.copy(isLoading = false) }
    }

    fun downloadFormat(formatId: String, type: DownloadType, title: String) {
        val page = _state.value.page as? DownloaderPage.Formats ?: return
        val options = settings.config.value.defaultOptions.copy(
            type = type,
            formatId = formatId,
            customTitle = title.trim().takeIf { it.isNotEmpty() && it != page.info.title }
        )
        queue.enqueue(
            listOf(
                newTask(page.url, options).copy(
                    title = options.customTitle ?: page.info.title ?: page.url,
                    uploader = page.info.author,
                    thumbnailUrl = page.info.thumbnail,
                    duration = page.info.duration?.toInt() ?: 0
                )
            )
        )
        clearInput()
    }

    /** @param indices positions in the list of entries, from 0 */
    fun downloadPlaylistItems(indices: Set<Int>) {
        val page = _state.value.page as? DownloaderPage.Playlist ?: return
        val options = settings.config.value.defaultOptions
        queue.enqueue(
            page.info.entries.orEmpty().mapIndexedNotNull { index, entry ->
                val url = entry?.link
                if (index !in indices || url == null) return@mapIndexedNotNull null

                newTask(url, options).copy(
                    title = entry.title ?: url,
                    uploader = entry.uploader ?: entry.channel,
                    thumbnailUrl = entry.thumbnails?.lastOrNull()?.url,
                    duration = entry.duration?.toInt() ?: 0,
                    playlist = PlaylistPosition(
                        title = page.info.title.orEmpty(),
                        index = index + 1
                    )
                )
            }
        )
        clearInput()
    }

    fun cancel(task: DownloadTask) = queue.cancel(task.id)

    fun retry(task: DownloadTask) = queue.retry(task.id)

    fun remove(task: DownloadTask) = queue.remove(task.id)

    fun removeFinished() = queue.removeFinished()

    fun updateYtDlp() {
        if (_isUpdating.value) return
        _isUpdating.value = true
        viewModelScope.launch {
            val result = engine.update()
            _version.value = engine.version()
            _isUpdating.value = false
            showMessage(
                when (result) {
                    YtDlpEngine.UpdateResult.Updated -> R.string.downloader_updated
                    YtDlpEngine.UpdateResult.UpToDate -> R.string.downloader_up_to_date
                    YtDlpEngine.UpdateResult.Busy -> R.string.downloader_update_busy
                    YtDlpEngine.UpdateResult.Failed -> R.string.downloader_update_failed
                }
            )
        }
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            val isImported = engine.importCookies(uri)
            if (isImported) settings.update { it.copy(useCookies = true) }
            showMessage(
                if (isImported) {
                    R.string.downloader_cookies_imported
                } else R.string.downloader_cookies_invalid
            )
        }
    }

    fun deleteCookies() {
        settings.update { it.copy(useCookies = false) }
        viewModelScope.launch { engine.deleteCookies() }
    }

    fun showMessage(@StringRes message: Int) {
        viewModelScope.launch { SnackbarController.sendEvent(SnackbarEvent(message = message)) }
    }

    private fun load(url: String, isPlaylist: Boolean) {
        loadingJob?.cancel()
        _state.update { it.copy(isLoading = true, loadingError = null) }
        loadingJob = viewModelScope.launch {
            try {
                val info = engine.fetchInfo(url, isPlaylist)
                _state.update {
                    it.copy(
                        isLoading = false,
                        page = if (info.isPlaylist) {
                            DownloaderPage.Playlist(url, info)
                        } else DownloaderPage.Formats(url, info)
                    )
                }
            } catch (e: DownloadException) {
                _state.update { it.copy(isLoading = false, loadingError = e.message.orEmpty()) }
            }
        }
    }

    private fun requireUrls(): List<String>? {
        val urls = _state.value.input.findUrls()
        if (urls.isEmpty()) {
            _state.update { it.copy(isInputInvalid = true) }
            return null
        }
        return urls
    }

    private fun clearInput() {
        _state.update { it.copy(page = DownloaderPage.Main, input = "", loadingError = null) }
    }

    private fun newTask(url: String, options: DownloadOptions) = DownloadTask(
        id = UUID.randomUUID().toString(),
        url = url,
        options = options
    )
}
