package com.dn0ne.player.app.data.remote.metadata

import android.util.Log
import com.dn0ne.player.app.domain.metadata.MetadataSearchResult
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.appendPathSegments
import io.ktor.http.headers
import io.ktor.serialization.JsonConvertException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

class MusicBrainzMetadataProvider(
    private val client: HttpClient,
    private val userAgent: String
) : MetadataProvider {
    private val logTag = "MBMetadataProvider"
    private val musicBrainzEndpoint = "https://musicbrainz.org/ws/2"

    override suspend fun searchMetadata(
        query: String,
        trackDuration: Long
    ): Result<List<MetadataSearchResult>, DataError> {
        // MusicBrainz turns requests away for a moment when it is busy
        repeat(BUSY_RETRIES) {
            val result = requestMetadata(query, trackDuration)
            if (result != busy) return result
            delay(BUSY_RETRY_DELAY_MS)
        }
        return requestMetadata(query, trackDuration)
    }

    private suspend fun requestMetadata(
        query: String,
        trackDuration: Long
    ): Result<List<MetadataSearchResult>, DataError> {
        delay(1100)
        val query = if (trackDuration > 0) {
            "($query) AND dur:[${(trackDuration - 5000).coerceAtLeast(0)} TO ${trackDuration + 5000}]"
        } else query

        val response = try {
            client.get(musicBrainzEndpoint) {
                url {
                    appendPathSegments("recording")
                    parameters.append("fmt", "json")
                    parameters.append("query", query)
                    parameters.append("limit", MAX_RECORDINGS)
                }
                headers {
                    append(HttpHeaders.Accept, ContentType.Application.Json.toString())
                    append(HttpHeaders.UserAgent, userAgent)
                }
            }
        } catch (e: UnresolvedAddressException) {
            Log.i(logTag, e.message.toString())
            return Result.Error(DataError.Network.NoInternet)
        } catch (_: HttpRequestTimeoutException) {
            return Result.Error(DataError.Network.RequestTimeout)
        } catch (_: IOException) {
            return Result.Error(DataError.Network.Unknown)
        }

        when (response.status) {
            HttpStatusCode.OK -> {
                try {
                    val searchResult: SearchResultDto = response.body()
                    return Result.Success(
                        data = searchResult.toMetadataSearchResultList()
                    )
                } catch (e: JsonConvertException) {
                    Log.d(logTag, e.message, e)
                    return Result.Error(DataError.Network.ParseError)
                }
            }

            HttpStatusCode.BadRequest -> {
                return Result.Error(DataError.Network.BadRequest)
            }

            HttpStatusCode.Unauthorized -> {
                return Result.Error(DataError.Network.Unauthorized)
            }

            HttpStatusCode.Forbidden -> {
                return Result.Error(DataError.Network.Forbidden)
            }

            HttpStatusCode.NotFound -> {
                return Result.Error(DataError.Network.NotFound)
            }

            HttpStatusCode.RequestTimeout -> {
                return Result.Error(DataError.Network.RequestTimeout)
            }

            HttpStatusCode.InternalServerError -> {
                return Result.Error(DataError.Network.InternalServerError)
            }

            HttpStatusCode.ServiceUnavailable -> {
                return Result.Error(DataError.Network.ServiceUnavailable)
            }

            else -> {
                return Result.Error(DataError.Network.Unknown)
            }
        }
    }

    override suspend fun getCoverArtBytes(searchResult: MetadataSearchResult): Result<ByteArray, DataError> {
        delay(1100)
        val response = try {
            client.get(COVER_ART_ARCHIVE_ENDPOINT) {
                url {
                    appendPathSegments(
                        "release",
                        searchResult.albumId,
                        "front"
                    )
                }
                headers {
                    append(HttpHeaders.UserAgent, userAgent)
                }
            }
        } catch (e: UnresolvedAddressException) {
            Log.d(logTag, e.message.toString())
            return Result.Error(DataError.Network.NoInternet)
        } catch (_: HttpRequestTimeoutException) {
            return Result.Error(DataError.Network.RequestTimeout)
        } catch (_: IOException) {
            return Result.Error(DataError.Network.Unknown)
        }

        when (response.status) {
            HttpStatusCode.OK -> {
                try {
                    val bytes = response.body<ByteArray>()
                    return Result.Success(bytes)
                } catch (e: Exception) {
                    Log.d(logTag, e.message, e)
                    return Result.Error(DataError.Network.ParseError)
                }
            }

            HttpStatusCode.TemporaryRedirect -> {
                return Result.Error(DataError.Network.Unknown)
                Log.d(logTag, "Redirected: ${response.bodyAsText()}")
            }

            HttpStatusCode.BadRequest -> {
                return Result.Error(DataError.Network.BadRequest)
            }

            HttpStatusCode.NotFound -> {
                return Result.Error(DataError.Network.NotFound)
            }

            HttpStatusCode.ServiceUnavailable -> {
                return Result.Error(DataError.Network.ServiceUnavailable)
            }

            else -> return Result.Error(DataError.Network.Unknown)
        }
    }
}

@Serializable
private data class SearchResultDto(
    val recordings: List<Recording>
)

private fun SearchResultDto.toMetadataSearchResultList(): List<MetadataSearchResult> =
    recordings.flatMap { recording ->
        val artist = recording.artistCredit.joined()
        // Tags are added by anyone, so only the ones most people agree on are useful
        val genres = recording.tags
            ?.sortedByDescending { it.count }
            ?.take(MAX_GENRES)
            ?.map { it.name }
            ?.takeIf { it.isNotEmpty() }

        recording.releases.orEmpty().map { release ->
            val medium = release.media?.firstOrNull()
            val track = medium?.track?.firstOrNull()
            MetadataSearchResult(
                id = recording.id,
                title = recording.title,
                artist = artist,
                albumId = release.id,
                album = release.title,
                // MusicBrainz can leave it out when it is the same as the recording's
                albumArtist = release.artistCredit?.joined() ?: artist,
                // Vinyl and cassette sides are numbered like "A1", which tags can't hold
                trackNumber = track?.number?.takeIf { number -> number.all { it.isDigit() } }
                    ?: medium?.trackOffset?.let { "${it + 1}" },
                year = recording.firstReleaseDate?.take(4)?.takeIf { it.length == 4 },
                genres = genres,
                description = recording.disambiguation,
                albumDescription = release.disambiguation,
                durationMs = recording.length,
                releaseDate = release.date?.takeIf { it.isNotBlank() },
                releaseRank = release.rank,
                releaseCount = recording.releases.orEmpty().size,
                coverArtPreviewUrl = "$COVER_ART_ARCHIVE_ENDPOINT/release/${release.id}/front-250"
            )
        }
    }

private const val MAX_GENRES = 3
private const val MAX_RECORDINGS = "100"
private const val BUSY_RETRIES = 2
private const val BUSY_RETRY_DELAY_MS = 2_000L
private val busy =
    Result.Error<List<MetadataSearchResult>, DataError>(DataError.Network.ServiceUnavailable)
private const val COVER_ART_ARCHIVE_ENDPOINT = "https://coverartarchive.org"

private fun List<Artist>.joined(): String =
    joinToString(separator = "") { it.name + (it.joinphrase ?: "") }

private val Release.rank: Int
    get() {
        val official = if (status == null || status == "Official") 4 else 0
        val original = if (releaseGroup?.secondaryTypes.isNullOrEmpty()) 2 else 0
        val album = if (releaseGroup?.primaryType == "Album") 1 else 0
        return official + original + album
    }

@Serializable
private data class Recording(
    val id: String,
    val title: String,
    @SerialName("artist-credit")
    val artistCredit: List<Artist> = emptyList(),
    val length: Long? = null,
    val disambiguation: String? = null,
    @SerialName("first-release-date")
    val firstReleaseDate: String? = null,
    val releases: List<Release>? = null,
    val tags: List<Tag>? = null
)

@Serializable
private data class Artist(
    val name: String,
    val joinphrase: String? = null
)

@Serializable
private data class Release(
    val id: String,
    val title: String,
    val status: String? = null,
    val date: String? = null,
    @SerialName("release-group")
    val releaseGroup: ReleaseGroup? = null,
    @SerialName("artist-credit")
    val artistCredit: List<Artist>? = null,
    val media: List<Media>? = null,
    val disambiguation: String? = null
)

@Serializable
private data class ReleaseGroup(
    @SerialName("primary-type")
    val primaryType: String? = null,
    @SerialName("secondary-types")
    val secondaryTypes: List<String>? = null
)

@Serializable
private data class Media(
    val track: List<MediaTrack>? = null,
    @SerialName("track-offset")
    val trackOffset: Int? = null
)

@Serializable
private data class MediaTrack(
    val number: String? = null
)

@Serializable
private data class Tag(
    val name: String,
    val count: Int = 0
)
