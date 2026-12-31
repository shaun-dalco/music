package com.dn0ne.player.findmusic.data.provider

import android.util.Log
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Docs: https://developer.jamendo.com/v3.0/tracks */
class JamendoMusicProvider(
    private val client: HttpClient,
    private val clientId: String,
    private val downloadsEnabled: Boolean
) : MusicProvider {
    override val id = "jamendo"
    override val name = "Jamendo"
    override val isConfigured = clientId.isNotBlank()

    override suspend fun search(
        query: SearchQuery,
        page: Int
    ): Result<SearchPage, DataError.Network> {
        val result = when (query.field) {
            SearchField.All -> getTracks(page, "search" to query.text)
            SearchField.Title -> getTracks(page, "namesearch" to query.text)
            // Tags are single words, such as "hiphop"
            SearchField.Genre -> getTracks(
                page,
                "tags" to query.text.lowercase().filter { it.isLetterOrDigit() }
            )
            SearchField.Artist -> getTracks(page, "artist_name" to query.text)
            SearchField.Album -> getTracks(page, "album_name" to query.text)
        }

        // The docs don't say whether these two match parts of a name, so when they
        // find nothing, look through the free text search instead.
        val isNameField = query.field == SearchField.Artist || query.field == SearchField.Album
        if (isNameField && page == 0 && result is Result.Success && result.data.tracks.isEmpty()) {
            return when (val fallback = getTracks(page = 0, "search" to query.text)) {
                is Result.Error -> fallback
                is Result.Success -> Result.Success(
                    SearchPage(
                        tracks = fallback.data.tracks.filter {
                            val name = if (query.field == SearchField.Artist) it.artist else it.album
                            name.orEmpty().containsAllWordsOf(query.text)
                        },
                        hasMore = false
                    )
                )
            }
        }

        return result
    }

    private suspend fun getTracks(
        page: Int,
        filter: Pair<String, String>
    ): Result<SearchPage, DataError.Network> {
        val response = client.getJson<JamendoResponse>("$ENDPOINT/tracks/") {
            parameter("client_id", clientId)
            parameter("format", "json")
            parameter("limit", PAGE_SIZE)
            parameter("offset", page * PAGE_SIZE)
            // Singles are left out by default
            parameter("type", "single albumtrack")
            parameter("include", "musicinfo")
            parameter("imagesize", 600)
            parameter("audioformat", "mp32")
            parameter("audiodlformat", "mp32")
            parameter(filter.first, filter.second)
        }

        return when (response) {
            is Result.Error -> Result.Error(response.error)
            is Result.Success -> {
                val headers = response.data.headers
                // Jamendo reports errors in the body of a 200 response
                if (headers.code != 0) {
                    Log.d("Jamendo", "Error ${headers.code}: ${headers.errorMessage}")
                    return Result.Error(headers.toNetworkError())
                }

                Result.Success(
                    SearchPage(
                        tracks = response.data.results.mapNotNull { it.toOnlineTrack() },
                        hasMore = response.data.results.size >= PAGE_SIZE
                    )
                )
            }
        }
    }

    private fun JamendoTrack.toOnlineTrack(): OnlineTrack? {
        if (!isDownloadAllowed || downloadUrl.isBlank() || streamUrl.isBlank()) return null

        return OnlineTrack(
            providerId = this@JamendoMusicProvider.id,
            id = id,
            title = name.decodeHtmlEntities(),
            artist = artistName.decodeHtmlEntities(),
            album = albumName?.decodeHtmlEntities()?.ifBlank { null },
            genre = musicInfo?.tags?.genres?.firstOrNull()
                ?.replaceFirstChar { it.uppercase() },
            year = releaseDate?.take(4)?.ifBlank { null },
            trackNumber = position?.takeIf { it > 0 }?.toString(),
            durationSeconds = duration,
            artworkUrl = image.ifBlank { albumImage }.ifBlank { null },
            quality = AudioQuality(format = "MP3", isVariableBitrate = true),
            previewUrl = streamUrl,
            downloadUrl = downloadUrl.takeIf { downloadsEnabled },
            pageUrl = shareUrl.ifBlank { "https://www.jamendo.com/track/$id" },
            licenseUrl = licenseUrl?.ifBlank { null }
        )
    }

    private fun JamendoHeaders.toNetworkError(): DataError.Network = when (code) {
        3, 4, 8 -> DataError.Network.BadRequest
        5, 11, 12 -> DataError.Network.Unauthorized
        6 -> DataError.Network.ServiceUnavailable
        else -> DataError.Network.Unknown
    }

    private companion object {
        const val ENDPOINT = "https://api.jamendo.com/v3.0"
        const val PAGE_SIZE = 50
    }
}

/** Jamendo escapes names for HTML. */
private fun String.decodeHtmlEntities(): String =
    replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

@Serializable
private data class JamendoResponse(
    val headers: JamendoHeaders,
    val results: List<JamendoTrack> = emptyList()
)

@Serializable
private data class JamendoHeaders(
    val code: Int,
    @SerialName("error_message")
    val errorMessage: String = ""
)

@Serializable
private data class JamendoTrack(
    val id: String,
    val name: String,
    val duration: Int,
    @SerialName("artist_name")
    val artistName: String,
    @SerialName("album_name")
    val albumName: String? = null,
    val position: Int? = null,
    @SerialName("releasedate")
    val releaseDate: String? = null,
    val image: String = "",
    @SerialName("album_image")
    val albumImage: String = "",
    @SerialName("audio")
    val streamUrl: String = "",
    @SerialName("audiodownload")
    val downloadUrl: String = "",
    @SerialName("audiodownload_allowed")
    val isDownloadAllowed: Boolean = false,
    @SerialName("shareurl")
    val shareUrl: String = "",
    @SerialName("license_ccurl")
    val licenseUrl: String? = null,
    @SerialName("musicinfo")
    val musicInfo: JamendoMusicInfo? = null
)

@Serializable
private data class JamendoMusicInfo(val tags: JamendoTags? = null)

@Serializable
private data class JamendoTags(val genres: List<String> = emptyList())
