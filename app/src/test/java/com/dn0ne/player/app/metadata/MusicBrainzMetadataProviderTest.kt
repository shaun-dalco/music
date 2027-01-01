package com.dn0ne.player.app.metadata

import com.dn0ne.player.app.data.remote.metadata.MusicBrainzMetadataProvider
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.respondJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class MusicBrainzMetadataProviderTest {
    private fun provider(engine: MockEngine) = MusicBrainzMetadataProvider(
        client = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        },
        userAgent = "test"
    )

    @Test
    fun `recordings are read with every release`() = runTest {
        val engine = MockEngine {
            respondJson(
                """{"count":1,"recordings":[{"id":"r1","score":100,"title":"Karma Police","length":264066,
                "artist-credit":[{"name":"Radiohead","artist":{"id":"a"}}],"first-release-date":"1997-05-21",
                "tags":[{"count":1,"name":"uk"},{"count":9,"name":"rock"},{"count":5,"name":"alternative rock"},{"count":4,"name":"art rock"}],
                "releases":[
                  {"id":"b1","title":"OK Computer","status":"Official","date":"1997-05-21",
                   "release-group":{"primary-type":"Album"},
                   "media":[{"position":1,"track":[{"number":"6","title":"Karma Police"}],"track-offset":5}]},
                  {"id":"b2","title":"Hits","status":"Bootleg","artist-credit":[{"name":"Various Artists"}],
                   "release-group":{"primary-type":"Album","secondary-types":["Compilation"]},
                   "media":[{"track":[{"number":"B2"}],"track-offset":7}]},
                  {"id":"b3","title":"Bare"}]}]}"""
            )
        }

        val (album, hits, bare) =
            (provider(engine).searchMetadata("a OR b", 264_000) as Result.Success).data

        assertEquals("(a OR b) AND dur:[259000 TO 269000]", engine.requestHistory.single().url.parameters["query"])
        assertEquals("Radiohead", album.albumArtist)
        assertEquals("6", album.trackNumber)
        assertEquals("1997", album.year)
        assertEquals(listOf("rock", "alternative rock", "art rock"), album.genres)
        assertEquals(264_066L, album.durationMs)
        assertEquals("Various Artists", hits.albumArtist)
        assertEquals("8", hits.trackNumber)
        assertEquals(true, album.releaseRank > hits.releaseRank)
        assertNull(bare.trackNumber)
    }

    @Test
    fun `a busy server is asked again`() = runTest {
        var requests = 0
        val engine = MockEngine {
            if (++requests == 1) respondError(HttpStatusCode.ServiceUnavailable)
            else respondJson("""{"recordings":[]}""")
        }
        assertEquals(emptyList<Any>(), (provider(engine).searchMetadata("a", 0) as Result.Success).data)
        assertEquals(2, requests)
    }

    @Test
    fun `a dropped connection is an error and not a crash`() = runTest {
        val engine = MockEngine { throw IOException("reset") }
        assertEquals(
            DataError.Network.Unknown,
            (provider(engine).searchMetadata("a", 0) as Result.Error).error
        )
    }
}
