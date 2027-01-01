package com.dn0ne.player.findmusic.data.provider

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * Finds music on YouTube and links to it in YouTube Music. YouTube's terms forbid downloading,
 * and playing sound without the video, so these tracks have no preview or download.
 *
 * YouTube Music has no API of its own, so this searches YouTube's music category.
 *
 * Docs: https://developers.google.com/youtube/v3/docs/search/list
 *
 * @param androidApp lets Google check that a key restricted to this app is used by it
 */
class YouTubeMusicProvider(
    private val client: HttpClient,
    private val apiKey: String,
    private val androidApp: AndroidAppIdentity?
) : MusicProvider {
    override val id = ID
    override val name = "YouTube Music"
    override val isConfigured = apiKey.isNotBlank()
    override val terms = ProviderTerms(
        termsUrl = "https://www.youtube.com/t/terms",
        privacyPolicyUrl = "https://policies.google.com/privacy"
    )

    private class CachedPage(val page: SearchPage, val nextPageToken: String?)

    /**
     * Pages found since the app started. Google allows a project only 100 searches a day, and
     * a page can only be asked for with the token from the page before it.
     */
    private val cache = object : LinkedHashMap<Pair<String, Int>, CachedPage>() {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Int>, CachedPage>) =
            size > MAX_CACHED_PAGES
    }

    /** The API can't search one field, and its terms forbid filtering what it finds. */
    override suspend fun search(
        query: SearchQuery,
        page: Int
    ): Result<SearchPage, DataError.Network> {
        val text = query.text.trim()
        cached(text, page)?.let { return Result.Success(it.page) }

        val pageToken = if (page == 0) null else {
            cached(text, page - 1)?.nextPageToken
                ?: return Result.Success(SearchPage(tracks = emptyList(), hasMore = false))
        }

        val found = when (
            val response = get<YouTubeSearchResponse>("search") {
                parameter("part", "id")
                parameter("type", "video")
                parameter("videoCategoryId", MUSIC_CATEGORY)
                parameter("maxResults", PAGE_SIZE)
                parameter("q", text)
                if (pageToken != null) parameter("pageToken", pageToken)
            }
        ) {
            is Result.Error -> return Result.Error(response.error)
            is Result.Success -> response.data
        }

        // Search results have no length, and their titles are escaped for HTML
        val ids = found.items.mapNotNull { it.id.videoId }
        val videos = if (ids.isEmpty()) emptyMap() else when (
            val response = get<YouTubeVideosResponse>("videos") {
                parameter("part", "snippet,contentDetails")
                parameter("id", ids.joinToString(","))
                parameter("maxResults", PAGE_SIZE)
            }
        ) {
            is Result.Error -> return Result.Error(response.error)
            is Result.Success -> response.data.items.associateBy { it.id }
        }

        val result = SearchPage(
            tracks = ids.mapNotNull { videos[it]?.toOnlineTrack() },
            hasMore = found.nextPageToken != null
        )
        synchronized(cache) {
            cache[text to page] = CachedPage(result, found.nextPageToken)
        }
        return Result.Success(result)
    }

    private fun cached(text: String, page: Int): CachedPage? =
        synchronized(cache) { cache[text to page] }

    private suspend inline fun <reified T> get(
        path: String,
        crossinline parameters: HttpRequestBuilder.() -> Unit
    ): Result<T, DataError.Network> = client.getJson("$ENDPOINT/$path", ::readError) {
        header("X-Goog-Api-Key", apiKey)
        androidApp?.let {
            header("X-Android-Package", it.packageName)
            header("X-Android-Cert", it.certificateSha1)
        }
        parameters()
    }

    /** The status alone can't tell a wrong key from a used up daily limit. */
    private fun readError(status: HttpStatusCode, body: String): DataError.Network = when {
        "quotaExceeded" in body ||
                "rateLimitExceeded" in body ||
                status == HttpStatusCode.TooManyRequests -> DataError.Network.QuotaExceeded

        "API_KEY_INVALID" in body -> DataError.Network.Unauthorized
        else -> status.toNetworkError()
    }

    private fun YouTubeVideo.toOnlineTrack() = OnlineTrack(
        providerId = this@YouTubeMusicProvider.id,
        id = id,
        title = snippet.title,
        artist = snippet.channelTitle,
        durationSeconds = Duration.parseIsoStringOrNull(contentDetails.duration)
            ?.inWholeSeconds?.toInt() ?: 0,
        artworkUrl = snippet.thumbnails.run { medium ?: high ?: default }?.url,
        quality = AudioQuality(format = null),
        previewUrl = null,
        downloadUrl = null,
        pageUrl = "https://music.youtube.com/watch?v=$id"
    )

    companion object {
        const val ID = "youtube-music"

        private const val ENDPOINT = "https://www.googleapis.com/youtube/v3"
        private const val MUSIC_CATEGORY = "10"
        // The most the API allows, because a larger page doesn't use more of the daily limit
        private const val PAGE_SIZE = 50
        private const val MAX_CACHED_PAGES = 50
    }
}

@Serializable
private data class YouTubeSearchResponse(
    val nextPageToken: String? = null,
    val items: List<YouTubeSearchResult> = emptyList()
)

@Serializable
private data class YouTubeSearchResult(val id: YouTubeResultId)

@Serializable
private data class YouTubeResultId(val videoId: String? = null)

@Serializable
private data class YouTubeVideosResponse(val items: List<YouTubeVideo> = emptyList())

@Serializable
private data class YouTubeVideo(
    val id: String,
    val snippet: YouTubeSnippet,
    val contentDetails: YouTubeContentDetails = YouTubeContentDetails()
)

@Serializable
private data class YouTubeSnippet(
    val title: String,
    val channelTitle: String = "",
    val thumbnails: YouTubeThumbnails = YouTubeThumbnails()
)

@Serializable
private data class YouTubeThumbnails(
    val default: YouTubeThumbnail? = null,
    val medium: YouTubeThumbnail? = null,
    val high: YouTubeThumbnail? = null
)

@Serializable
private data class YouTubeThumbnail(val url: String)

/** @property duration an ISO 8601 duration, such as PT3M20S. Live streams have none. */
@Serializable
private data class YouTubeContentDetails(val duration: String = "")
