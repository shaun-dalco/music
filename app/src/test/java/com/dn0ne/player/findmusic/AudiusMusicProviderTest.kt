package com.dn0ne.player.findmusic

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.provider.AudiusMusicProvider
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiusMusicProviderTest {
    private fun provider(engine: MockEngine, downloadsEnabled: Boolean = true) =
        AudiusMusicProvider(testClient(engine), "Music", "key", downloadsEnabled)

    /** @param extra adds fields, or replaces the ones a free track has */
    private fun track(id: String, title: String = "Song", extra: String = ""): String {
        val fields = Json.parseToJsonElement(
            """
            {"id":"$id","title":"$title","duration":200,"permalink":"/artist/$id",
             "user":{"name":"Artist"},"genre":"House","release_date":"2023-05-01T00:00:00Z",
             "artwork":{"150x150":"s","480x480":"m","1000x1000":"l"},
             "is_downloadable":true,"is_download_gated":false,"is_stream_gated":false,
             "access":{"stream":true,"download":true}}
            """
        ).jsonObject
        return JsonObject(fields + Json.parseToJsonElement("{$extra}").jsonObject).toString()
    }

    @Test
    fun `leaves out every track that isn't free to download`() = runTest {
        val engine = jsonEngine(
            """{"data":[
                ${track("free")},
                ${track("off", extra = "\"is_downloadable\":false")},
                ${track("null", extra = "\"is_downloadable\":null")},
                ${track("download-gated", extra = "\"is_download_gated\":true")},
                ${track("stream-gated", extra = "\"is_stream_gated\":true")},
                ${track("no-access", extra = "\"access\":{\"stream\":true,\"download\":false}")},
                ${track("unlisted", extra = "\"is_unlisted\":true")},
                ${track("deleted", extra = "\"is_delete\":true")},
                ${track("aiff", extra = "\"is_original_available\":true,\"orig_filename\":\"a.aiff\"")},
                {"id":"silent","title":"No flags","duration":1,"permalink":"/a/b","user":{"name":"A"}}
            ]}"""
        )

        val page = provider(engine).search(SearchQuery("song"), 0).success()

        assertEquals(listOf("free"), page.tracks.map { it.id })
        val url = engine.requestHistory.single().url
        assertEquals("/v1/tracks/search", url.encodedPath)
        assertEquals("true", url.parameters["only_downloadable"])
        assertEquals("Music", url.parameters["app_name"])
        assertEquals("key", url.parameters["api_key"])
    }

    @Test
    fun `reads track details`() = runTest {
        val engine = jsonEngine(
            """{"data":[
                ${track("a")},
                ${track("b", extra = "\"is_original_available\":true,\"orig_filename\":\"b.wav\"")}
            ]}"""
        )

        val (mp3, original) = provider(engine).search(SearchQuery("song"), 0).success().tracks

        assertEquals("audius:a", mp3.key)
        assertEquals("2023", mp3.year)
        assertEquals("l", mp3.artworkUrl)
        assertEquals("https://audius.co/artist/a", mp3.pageUrl)
        assertEquals(320, mp3.quality.bitrateKbps)
        assertEquals(
            "https://api.audius.co/v1/tracks/a/download?app_name=Music&api_key=key",
            mp3.downloadUrl
        )
        assertEquals("WAV", original.quality.format)
        assertTrue(original.quality.isOriginal)
    }

    @Test
    fun `keeps the preview but not the download when downloads are off`() = runTest {
        val engine = jsonEngine("""{"data":[${track("a")}]}""")
        val track = provider(engine, downloadsEnabled = false)
            .search(SearchQuery("song"), 0).success().tracks.single()

        assertNull(track.downloadUrl)
        assertTrue(track.previewUrl.contains("/tracks/a/stream"))
    }

    @Test
    fun `title search drops tracks that only match in another field`() = runTest {
        val engine = jsonEngine(
            """{"data":[${track("a", title = "Blue Sky")}, ${track("b", title = "Red")}]}"""
        )
        val page = provider(engine)
            .search(SearchQuery("sky blue", SearchField.Title), 0).success()

        assertEquals(listOf("a"), page.tracks.map { it.id })
    }

    @Test
    fun `genre search uses the name Audius knows`() = runTest {
        mapOf(
            "hip hop" to "Hip-Hop/Rap",
            "drum and bass" to "Drum & Bass",
            "lofi" to "Lo-Fi",
            "house" to "House"
        ).forEach { (text, genre) ->
            val engine = jsonEngine("""{"data":[]}""")
            provider(engine).search(SearchQuery(text, SearchField.Genre), 0).success()
            assertEquals(genre, engine.requestHistory.single().url.parameters["genre"])
        }
    }

    @Test
    fun `album search opens albums and skips playlists`() = runTest {
        val engine = jsonEngine { path ->
            when (path) {
                "/v1/playlists/search" -> """{"data":[
                    {"id":"1","playlist_name":"Night Album","is_album":true},
                    {"id":"2","playlist_name":"Night Playlist","is_album":false}
                ]}"""

                "/v1/playlists/1/tracks" -> """{"data":[
                    ${track("locked", extra = "\"is_downloadable\":false")}, ${track("a")}
                ]}"""

                else -> error(path)
            }
        }

        val track = provider(engine)
            .search(SearchQuery("night", SearchField.Album), 0).success().tracks.single()

        assertEquals("a", track.id)
        assertEquals("Night Album", track.album)
        assertEquals("2", track.trackNumber)
    }

    @Test
    fun `reports rate limits`() = runTest {
        val engine = MockEngine { respondError(HttpStatusCode.TooManyRequests) }
        val result = provider(engine).search(SearchQuery("song"), 0)

        assertEquals(DataError.Network.ServiceUnavailable, (result as Result.Error).error)
    }
}
