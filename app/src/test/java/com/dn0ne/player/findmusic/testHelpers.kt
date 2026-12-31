package com.dn0ne.player.findmusic

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.provider.SearchPage
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.OnlineTrack
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf

fun testClient(engine: MockEngine) = HttpClient(engine) { install(HttpTimeout) }

fun jsonEngine(json: String) = MockEngine { respondJson(json) }

fun jsonEngine(respond: (path: String) -> String) =
    MockEngine { request -> respondJson(respond(request.url.encodedPath)) }

fun MockRequestHandleScope.respondJson(json: String): HttpResponseData =
    respond(json, headers = headersOf(HttpHeaders.ContentType, "application/json"))

fun Result<SearchPage, DataError.Network>.success(): SearchPage = when (this) {
    is Result.Success -> data
    is Result.Error -> throw AssertionError("Search failed: $error")
}

fun onlineTrack(
    id: String = "1",
    providerId: String = "test",
    title: String = "Title",
    artist: String = "Artist",
    durationSeconds: Int = 200,
    artworkUrl: String? = null
) = OnlineTrack(
    providerId = providerId,
    id = id,
    title = title,
    artist = artist,
    album = "Album",
    genre = "Rock",
    year = "2020",
    trackNumber = "4",
    durationSeconds = durationSeconds,
    artworkUrl = artworkUrl,
    quality = AudioQuality("MP3"),
    previewUrl = "https://example.com/stream",
    downloadUrl = "https://example.com/download",
    pageUrl = "https://example.com/page",
    licenseUrl = "https://creativecommons.org/licenses/by/4.0/"
)
