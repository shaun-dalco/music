package com.dn0ne.player.findmusic

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.provider.JamendoMusicProvider
import com.dn0ne.player.findmusic.domain.SearchField
import com.dn0ne.player.findmusic.domain.SearchQuery
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JamendoMusicProviderTest {
    private fun provider(engine: MockEngine) =
        JamendoMusicProvider(testClient(engine), "client", downloadsEnabled = true)

    private fun response(vararg tracks: String) =
        """{"headers":{"status":"success","code":0,"error_message":"","warnings":"",
            "results_count":${tracks.size}},"results":[${tracks.joinToString()}]}"""

    private fun track(id: String, isAllowed: Boolean = true, artist: String = "Artist") = """
        {"id":"$id","name":"Rock &amp; Roll","duration":180,"artist_id":"7",
         "artist_name":"$artist","album_name":"Album","album_id":"9","position":3,
         "license_ccurl":"http://creativecommons.org/licenses/by-nc-nd/3.0/",
         "releasedate":"2019-02-03","album_image":"album.jpg","image":"track.jpg",
         "audio":"stream","audiodownload":"${if (isAllowed) "file" else ""}",
         "shareurl":"https://www.jamendo.com/track/$id","audiodownload_allowed":$isAllowed,
         "musicinfo":{"tags":{"genres":["rock","pop"],"instruments":[],"vartags":[]}}}
    """

    @Test
    fun `leaves out tracks whose artist doesn't allow downloads`() = runTest {
        val engine = jsonEngine(response(track("1"), track("2", isAllowed = false)))

        val track = provider(engine).search(SearchQuery("rock"), 0).success().tracks.single()

        assertEquals("jamendo:1", track.key)
        assertEquals("Rock & Roll", track.title)
        assertEquals("Rock", track.genre)
        assertEquals("2019", track.year)
        assertEquals("3", track.trackNumber)
        assertEquals("https://www.jamendo.com/track/1", track.pageUrl)

        val parameters = engine.requestHistory.single().url.parameters
        assertEquals("client", parameters["client_id"])
        assertEquals("rock", parameters["search"])
        assertEquals("single albumtrack", parameters["type"])
    }

    @Test
    fun `each field uses its own filter`() = runTest {
        mapOf(
            SearchField.Title to "namesearch",
            SearchField.Artist to "artist_name",
            SearchField.Album to "album_name",
            SearchField.Genre to "tags"
        ).forEach { (field, parameter) ->
            val engine = jsonEngine(response(track("1")))
            provider(engine).search(SearchQuery("Hip Hop", field), 0).success()
            val expected = if (field == SearchField.Genre) "hiphop" else "Hip Hop"
            assertEquals(expected, engine.requestHistory.single().url.parameters[parameter])
        }
    }

    @Test
    fun `artist search falls back to free text when nothing matches exactly`() = runTest {
        val engine = MockEngine { request ->
            respondJson(
                if ("artist_name" in request.url.parameters) response()
                else response(track("1", artist = "The Blue Band"), track("2", artist = "Other"))
            )
        }

        val page = provider(engine).search(SearchQuery("blue", SearchField.Artist), 0).success()

        assertEquals(listOf("1"), page.tracks.map { it.id })
    }

    @Test
    fun `reports errors that arrive with status 200`() = runTest {
        val engine = jsonEngine(
            """{"headers":{"status":"failed","code":5,"error_message":"Invalid client",
                "warnings":"","results_count":0},"results":[]}"""
        )
        val result = provider(engine).search(SearchQuery("rock"), 0)

        assertEquals(DataError.Network.Unauthorized, (result as Result.Error).error)
    }

    @Test
    fun `is off without a client id`() {
        val client = testClient(jsonEngine(""))
        assertFalse(JamendoMusicProvider(client, "", true).isConfigured)
        assertTrue(JamendoMusicProvider(client, "id", true).isConfigured)
    }
}
