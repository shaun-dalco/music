package com.dn0ne.player.findmusic

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.provider.AndroidAppIdentity
import com.dn0ne.player.findmusic.data.provider.YouTubeMusicProvider
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicProviderTest {
    private fun provider(engine: MockEngine, apiKey: String = "key") = YouTubeMusicProvider(
        testClient(engine), apiKey, AndroidAppIdentity("com.example", "AB12")
    )

    private fun video(id: String, duration: String = "PT3M20S") = """
        {"id":"$id","snippet":{"title":"It's $id","channelTitle":"Artist - Topic",
         "thumbnails":{"default":{"url":"d"},"medium":{"url":"m"}}},
         "contentDetails":{"duration":"$duration"}}
    """

    private val engine = MockEngine { request ->
        val isSecondPage = request.url.parameters["pageToken"] == "next"
        respondJson(
            when {
                request.url.encodedPath.endsWith("/videos") ->
                    """{"items":[${video("b", "P0D")},${video("a")},${video("c")}]}"""

                isSecondPage -> """{"items":[{"id":{"videoId":"c"}}]}"""

                else -> """{"nextPageToken":"next","items":[
                    {"id":{"videoId":"a"}},{"id":{"videoId":"b"}},{"id":{"videoId":"removed"}}
                ]}"""
            }
        )
    }

    @Test
    fun `keeps YouTube's order and never offers a preview or download`() = runTest {
        val page = provider(engine).search(SearchQuery("song"), 0).success()

        assertEquals(listOf("a", "b"), page.tracks.map { it.id })
        assertTrue(page.tracks.all { it.previewUrl == null && it.downloadUrl == null })

        val track = page.tracks.first()
        assertEquals("It's a", track.title)
        assertEquals("Artist - Topic", track.artist)
        assertEquals(200, track.durationSeconds)
        assertEquals("m", track.artworkUrl)
        assertEquals("https://music.youtube.com/watch?v=a", track.pageUrl)
        assertNull(track.quality.format)
        assertEquals("a live stream has no length", 0, page.tracks.last().durationSeconds)
    }

    @Test
    fun `searches music and identifies the app`() = runTest {
        provider(engine).search(SearchQuery(" song "), 0).success()

        val request = engine.requestHistory.first()
        assertEquals("/youtube/v3/search", request.url.encodedPath)
        assertEquals("song", request.url.parameters["q"])
        assertEquals("video", request.url.parameters["type"])
        assertEquals("10", request.url.parameters["videoCategoryId"])
        assertNull("the key must stay out of the address", request.url.parameters["key"])
        assertEquals("key", request.headers["X-Goog-Api-Key"])
        assertEquals("com.example", request.headers["X-Android-Package"])
        assertEquals("AB12", request.headers["X-Android-Cert"])
    }

    @Test
    fun `loads more pages and doesn't spend a search on a repeated one`() = runTest {
        val provider = provider(engine)

        assertTrue(provider.search(SearchQuery("song"), 0).success().hasMore)
        val second = provider.search(SearchQuery("song"), 1).success()
        assertEquals(listOf("c"), second.tracks.map { it.id })
        assertFalse(second.hasMore)

        provider.search(SearchQuery("song"), 0).success()
        assertEquals(2, engine.requestHistory.count { it.url.encodedPath.endsWith("/search") })
    }

    @Test
    fun `tells a used up limit from a wrong key`() = runTest {
        suspend fun errorOf(status: HttpStatusCode, reason: String) =
            (provider(MockEngine { respondError(status, """{"reason":"$reason"}""") })
                .search(SearchQuery("song"), 0) as Result.Error).error

        assertEquals(
            DataError.Network.QuotaExceeded,
            errorOf(HttpStatusCode.Forbidden, "quotaExceeded")
        )
        assertEquals(
            DataError.Network.QuotaExceeded,
            errorOf(HttpStatusCode.TooManyRequests, "RATE_LIMIT_EXCEEDED")
        )
        assertEquals(
            DataError.Network.Unauthorized,
            errorOf(HttpStatusCode.BadRequest, "API_KEY_INVALID")
        )
        assertEquals(DataError.Network.Forbidden, errorOf(HttpStatusCode.Forbidden, "forbidden"))
    }

    @Test
    fun `is off without a key`() {
        assertFalse(provider(engine, apiKey = "").isConfigured)
    }
}
