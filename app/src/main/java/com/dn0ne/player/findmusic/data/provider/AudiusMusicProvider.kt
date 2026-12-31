package com.dn0ne.player.findmusic.data.provider

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.parameter
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Docs: https://docs.audius.co/api
 *
 * @param apiKey optional. Never pass the bearer token here, it must not leave a server.
 */
class AudiusMusicProvider(
    private val client: HttpClient,
    private val appName: String,
    private val apiKey: String,
    private val downloadsEnabled: Boolean
) : MusicProvider {
    override val id = "audius"
    override val name = "Audius"
    override val isConfigured = true

    override suspend fun search(
        query: SearchQuery,
        page: Int
    ): Result<SearchPage, DataError.Network> = when (query.field) {
        SearchField.All -> searchTracks(page) { parameter("query", query.text) }

        // Track search looks at every field, so keep only the matches in the asked one
        SearchField.Title -> searchTracks(
            page = page,
            filter = { it.title.containsAllWordsOf(query.text) }
        ) { parameter("query", query.text) }

        SearchField.Artist -> searchTracks(
            page = page,
            filter = { it.artist.containsAllWordsOf(query.text) }
        ) { parameter("query", query.text) }

        SearchField.Genre -> {
            val genre = findGenre(query.text)
            if (genre != null) {
                searchTracks(page) {
                    parameter("genre", genre)
                    parameter("sort_method", "popular")
                }
            } else {
                Result.Success(SearchPage(tracks = emptyList(), hasMore = false))
            }
        }

        SearchField.Album -> searchAlbums(query.text, page)
    }

    private suspend fun searchTracks(
        page: Int,
        filter: (OnlineTrack) -> Boolean = { true },
        parameters: HttpRequestBuilder.() -> Unit
    ): Result<SearchPage, DataError.Network> {
        val response = client.getJson<AudiusResponse<AudiusTrack>>("$ENDPOINT/tracks/search") {
            appParameters()
            // The API ignores its own only_downloadable parameter, but not this one
            parameter("has_downloads", "true")
            parameter("limit", PAGE_SIZE)
            parameter("offset", page * PAGE_SIZE)
            parameters()
        }

        return when (response) {
            is Result.Error -> Result.Error(response.error)
            is Result.Success -> Result.Success(
                SearchPage(
                    tracks = response.data.data.mapNotNull { it.toOnlineTrack() }.filter(filter),
                    hasMore = response.data.data.size >= PAGE_SIZE
                )
            )
        }
    }

    /** Audius has no album filter for tracks, so this finds albums and opens the best matches. */
    private suspend fun searchAlbums(
        text: String,
        page: Int
    ): Result<SearchPage, DataError.Network> {
        val response = client.getJson<AudiusSearchResponse>("$ENDPOINT/search/full") {
            appParameters()
            parameter("query", text)
            parameter("kind", "albums")
            parameter("limit", ALBUM_SEARCH_PAGE_SIZE)
            parameter("offset", page * ALBUM_SEARCH_PAGE_SIZE)
        }
        if (response is Result.Error) return Result.Error(response.error)

        val found = (response as Result.Success).data.data.albums
        val albums = found.filter { it.name.containsAllWordsOf(text) }

        val results = coroutineScope {
            albums.map { album ->
                async {
                    album to client.getJson<AudiusResponse<AudiusTrack>>(
                        "$ENDPOINT/playlists/${album.id}/tracks"
                    ) { appParameters() }
                }
            }.awaitAll()
        }

        val tracks = results.flatMap { (album, result) ->
            when (result) {
                is Result.Error -> emptyList()
                is Result.Success -> result.data.data.mapIndexedNotNull { index, track ->
                    track.toOnlineTrack()?.copy(
                        album = album.name,
                        trackNumber = (index + 1).toString()
                    )
                }
            }
        }

        val firstError = results.firstNotNullOfOrNull { it.second as? Result.Error }
        if (firstError != null && results.all { it.second is Result.Error }) {
            return Result.Error(firstError.error)
        }

        return Result.Success(
            SearchPage(
                tracks = tracks,
                hasMore = found.size >= ALBUM_SEARCH_PAGE_SIZE
            )
        )
    }

    private fun HttpRequestBuilder.appParameters() {
        parameter("app_name", appName)
        if (apiKey.isNotBlank()) parameter("api_key", apiKey)
    }

    private fun trackFileUrl(trackId: String, action: String): String =
        URLBuilder(ENDPOINT).apply {
            appendPathSegments("tracks", trackId, action)
            parameters.append("app_name", appName)
            if (apiKey.isNotBlank()) parameters.append("api_key", apiKey)
        }.buildString()

    private fun AudiusTrack.toOnlineTrack(): OnlineTrack? {
        val isFreeToDownload = isDownloadable &&
                !isDownloadGated &&
                !isStreamGated &&
                access?.download != false &&
                access?.stream != false
        val isPublic = isAvailable && isStreamable && !isDeleted && !isUnlisted
        if (!isFreeToDownload || !isPublic) return null

        val originalExtension = originalFileName
            ?.substringAfterLast('.', "")
            ?.lowercase()
            ?.takeIf { isOriginalAvailable && it.length in 2..4 }
        if (originalExtension in UNPLAYABLE_EXTENSIONS) return null

        return OnlineTrack(
            providerId = this@AudiusMusicProvider.id,
            id = id,
            title = title.trim(),
            artist = user.name.trim(),
            album = albumBacklink?.name,
            genre = genre?.ifBlank { null },
            year = (releaseDate ?: createdAt)?.let { YEAR.find(it)?.value },
            durationSeconds = duration,
            artworkUrl = artwork?.run { large ?: medium ?: small },
            quality = if (isOriginalAvailable) {
                AudioQuality(format = originalExtension?.uppercase(), isOriginal = true)
            } else {
                AudioQuality(format = "MP3", bitrateKbps = 320)
            },
            previewUrl = trackFileUrl(id, "stream"),
            downloadUrl = trackFileUrl(id, "download").takeIf { downloadsEnabled },
            pageUrl = "https://audius.co$permalink",
            licenseUrl = license?.takeIf { it.isNotBlank() }
        )
    }

    private fun findGenre(text: String): String? {
        val key = text.genreKey()
        if (key.isEmpty()) return null
        return GENRES.firstOrNull { it.genreKey() == key }
            ?: GENRES.firstOrNull { it.genreKey().contains(key) }
    }

    private fun String.genreKey(): String =
        lowercase().replace(" and ", "").replace("&", "").filter { it.isLetterOrDigit() }

    private companion object {
        const val ENDPOINT = "https://api.audius.co/v1"
        // Many tracks ask for something in return, such as a follow, and get left out
        const val PAGE_SIZE = 100
        const val ALBUM_SEARCH_PAGE_SIZE = 10

        val YEAR = Regex("\\b(19|20)\\d{2}\\b")

        /** Formats that artists upload but Android can't play. */
        val UNPLAYABLE_EXTENSIONS = setOf("aif", "aiff", "wma")

        /** Audius accepts only these exact names. */
        val GENRES = listOf(
            "Electronic", "Rock", "Metal", "Alternative", "Hip-Hop/Rap", "Experimental", "Punk",
            "Folk", "Pop", "Ambient", "Soundtrack", "World", "Jazz", "Acoustic", "Funk",
            "R&B/Soul", "Devotional", "Classical", "Reggae", "Podcasts", "Country",
            "Spoken Word", "Comedy", "Blues", "Kids", "Audiobooks", "Latin", "Lo-Fi",
            "Hyperpop", "Dancehall", "Techno", "Trap", "House", "Tech House", "Deep House",
            "Disco", "Electro", "Jungle", "Progressive House", "Hardstyle", "Glitch Hop",
            "Trance", "Future Bass", "Future House", "Tropical House", "Downtempo",
            "Drum & Bass", "Dubstep", "Jersey Club", "Vaporwave", "Moombahton"
        )
    }
}

@Serializable
private data class AudiusResponse<T>(val data: List<T> = emptyList())

@Serializable
private data class AudiusSearchResponse(val data: AudiusSearchResults)

@Serializable
private data class AudiusSearchResults(val albums: List<AudiusAlbum> = emptyList())

@Serializable
private data class AudiusAlbum(
    val id: String,
    @SerialName("playlist_name")
    val name: String = ""
)

@Serializable
private data class AudiusTrack(
    val id: String,
    val title: String,
    val user: AudiusUser,
    val duration: Int,
    val permalink: String,
    val genre: String? = null,
    val artwork: AudiusArtwork? = null,
    val license: String? = null,
    @SerialName("album_backlink")
    val albumBacklink: AudiusAlbumBacklink? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("orig_filename")
    val originalFileName: String? = null,
    @SerialName("is_original_available")
    val isOriginalAvailable: Boolean = false,
    // Anything the API leaves out must not count as permission
    @SerialName("is_downloadable")
    val isDownloadable: Boolean = false,
    @SerialName("is_download_gated")
    val isDownloadGated: Boolean = false,
    @SerialName("is_stream_gated")
    val isStreamGated: Boolean = false,
    val access: AudiusAccess? = null,
    @SerialName("is_available")
    val isAvailable: Boolean = true,
    @SerialName("is_streamable")
    val isStreamable: Boolean = true,
    @SerialName("is_delete")
    val isDeleted: Boolean = false,
    @SerialName("is_unlisted")
    val isUnlisted: Boolean = false
)

@Serializable
private data class AudiusUser(val name: String)

@Serializable
private data class AudiusAccess(val stream: Boolean = true, val download: Boolean = true)

@Serializable
private data class AudiusAlbumBacklink(
    @SerialName("playlist_name")
    val name: String? = null
)

@Serializable
private data class AudiusArtwork(
    @SerialName("150x150")
    val small: String? = null,
    @SerialName("480x480")
    val medium: String? = null,
    @SerialName("1000x1000")
    val large: String? = null
)
