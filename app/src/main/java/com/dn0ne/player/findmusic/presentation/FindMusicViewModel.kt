package com.dn0ne.player.findmusic.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dn0ne.player.app.data.repository.TrackRepository
import com.dn0ne.player.findmusic.data.MusicSearchRepository
import com.dn0ne.player.findmusic.data.MusicSearchResults
import com.dn0ne.player.findmusic.data.ProviderError
import com.dn0ne.player.findmusic.data.download.DownloadManager
import com.dn0ne.player.findmusic.data.download.fingerprint
import com.dn0ne.player.findmusic.domain.Download
import com.dn0ne.player.findmusic.domain.DownloadState
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.domain.SearchQuery
import com.dn0ne.player.findmusic.domain.TrackFingerprint
import com.dn0ne.player.findmusic.domain.fingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FindMusicViewModel(
    private val searchRepository: MusicSearchRepository,
    private val downloadManager: DownloadManager,
    private val trackRepository: TrackRepository,
    private val previewPlayer: PreviewPlayer
) : ViewModel() {
    private data class Search(
        val query: SearchQuery = SearchQuery(""),
        val isLoading: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasSearched: Boolean = false,
        val page: Int = 0,
        val providersWithMore: Set<String> = emptySet(),
        val errors: List<ProviderError> = emptyList(),
        val tracks: List<OnlineTrack> = emptyList()
    )

    private val _search = MutableStateFlow(Search())
    private val _selectedKeys = MutableStateFlow(emptySet<String>())
    private val _library = MutableStateFlow(emptyList<TrackFingerprint>())

    /** Found once per result, because comparing with the whole library is slow. */
    private val libraryKeys = combine(
        _search.map { it.tracks }.distinctUntilChanged(),
        _library
    ) { tracks, library ->
        tracks.filter { track ->
            val fingerprint = track.fingerprint
            library.any { it.matches(fingerprint) }
        }.map { it.key }.toSet()
    }

    val state = combine(
        _search,
        libraryKeys,
        downloadManager.downloads,
        _selectedKeys
    ) { search, libraryKeys, downloads, selectedKeys ->
        val downloadByKey = downloads.associateBy { it.track.key }
        FindMusicState(
            searchField = search.query.field,
            isLoading = search.isLoading,
            isLoadingMore = search.isLoadingMore,
            hasSearched = search.hasSearched,
            canLoadMore = search.providersWithMore.isNotEmpty(),
            errors = search.errors,
            results = search.tracks.map {
                it.toItem(downloadByKey[it.key], isInLibrary = it.key in libraryKeys)
            },
            downloads = downloads.map { it.track.toItem(it, isInLibrary = false) },
            selectedKeys = selectedKeys
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = FindMusicState()
    )

    val previewState = previewPlayer.state

    val unconfiguredProviderNames = searchRepository.unconfiguredProviders.map { it.name }

    val providersWithTerms = searchRepository.providersWithTerms

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            downloadManager.downloads
                .map { downloads -> downloads.count { it.state is DownloadState.Completed } }
                .distinctUntilChanged()
                .collect { loadLibrary() }
        }
    }

    fun onEvent(event: FindMusicEvent) {
        when (event) {
            is FindMusicEvent.OnSearch -> search(_search.value.query.copy(text = event.text))

            is FindMusicEvent.OnSearchFieldChange -> {
                val query = _search.value.query.copy(field = event.field)
                if (query.text.isBlank()) {
                    _search.update { it.copy(query = query) }
                } else search(query)
            }

            FindMusicEvent.OnLoadMoreClick -> loadMore()
            is FindMusicEvent.OnPreviewClick -> previewPlayer.toggle(event.track)

            is FindMusicEvent.OnDownloadClick -> {
                _selectedKeys.value = emptySet()
                viewModelScope.launch { downloadManager.download(event.tracks) }
            }

            is FindMusicEvent.OnCancelDownloadClick -> downloadManager.cancel(event.track)

            is FindMusicEvent.OnSelectionToggle -> _selectedKeys.update {
                if (event.track.key in it) it - event.track.key else it + event.track.key
            }

            FindMusicEvent.OnSelectAllClick -> _selectedKeys.value =
                state.value.results.filter { it.canDownload }.map { it.track.key }.toSet()

            FindMusicEvent.OnClearSelection -> _selectedKeys.value = emptySet()

            FindMusicEvent.OnScreenShown -> viewModelScope.launch {
                downloadManager.forgetDeletedFiles()
                loadLibrary()
            }

            FindMusicEvent.OnScreenHidden -> previewPlayer.pause()
        }
    }

    private fun search(query: SearchQuery) {
        searchJob?.cancel()
        previewPlayer.release()
        _selectedKeys.value = emptySet()
        _search.value = Search(query = query, isLoading = true, hasSearched = true)

        searchJob = viewModelScope.launch {
            val results = searchRepository.search(query, page = 0)
            _search.update { it.withResults(results, page = 0) }
        }
    }

    private fun loadMore() {
        val current = _search.value
        if (current.isLoading || current.isLoadingMore || current.providersWithMore.isEmpty()) return

        _search.update { it.copy(isLoadingMore = true) }
        searchJob = viewModelScope.launch {
            val page = current.page + 1
            val results = searchRepository.search(current.query, page, current.providersWithMore)
            _search.update { search ->
                // Everything failed, so let the same page be asked for again
                if (results.errors.size == current.providersWithMore.size) {
                    search.copy(isLoadingMore = false, errors = results.errors)
                } else search.withResults(results, page)
            }
        }
    }

    private fun Search.withResults(results: MusicSearchResults, page: Int) = copy(
        isLoading = false,
        isLoadingMore = false,
        page = page,
        providersWithMore = results.providersWithMore,
        errors = results.errors,
        tracks = (tracks + results.tracks).distinctBy { it.key }
    )

    private fun OnlineTrack.toItem(download: Download?, isInLibrary: Boolean) = TrackItem(
        track = this,
        providerName = searchRepository.providerName(providerId),
        download = download?.state,
        isInLibrary = isInLibrary
    )

    private fun loadLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            _library.value = trackRepository.getTracks().map { it.fingerprint }
        }
    }

    override fun onCleared() {
        previewPlayer.release()
    }
}
