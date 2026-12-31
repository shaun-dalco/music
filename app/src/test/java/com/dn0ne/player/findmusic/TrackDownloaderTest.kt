package com.dn0ne.player.findmusic

import com.dn0ne.player.findmusic.data.download.Artwork
import com.dn0ne.player.findmusic.data.download.AudioFormat
import com.dn0ne.player.findmusic.data.download.DownloadException
import com.dn0ne.player.findmusic.data.download.TrackDownloader
import com.dn0ne.player.findmusic.domain.DownloadError
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackDownloaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val cover = resource("cover.png")

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/audio/$name")!!.use { it.readBytes() }

    private fun downloader(audio: ByteArray) = TrackDownloader(
        client = testClient(MockEngine { request ->
            val content = if (request.url.encodedPath == "/cover.png") cover else audio
            respond(content, headers = headersOf(HttpHeaders.ContentLength, "${content.size}"))
        }),
        decodeArtwork = { Artwork(it, "image/png", width = 8, height = 8) }
    )

    private val track = onlineTrack(artworkUrl = "https://example.com/cover.png")

    @Test
    fun `tags every format it can save`() = runTest {
        listOf(
            "silence.mp3" to AudioFormat.Mp3,
            "silence.flac" to AudioFormat.Flac,
            "silence.ogg" to AudioFormat.Ogg,
            "silence.wav" to AudioFormat.Wav,
            "silence.m4a" to AudioFormat.M4a
        ).forEach { (name, format) ->
            val progress = mutableListOf<Float?>()
            val result = downloader(resource(name))
                .download(track, folder.newFolder(name)) { progress += it }

            assertEquals(name, format, result.format)
            assertEquals(name, 1f, progress.last())

            val tag = AudioFileIO.read(result.file).tag
            assertEquals(name, "Title", tag.getFirst(FieldKey.TITLE))
            assertEquals(name, "Artist", tag.getFirst(FieldKey.ARTIST))
            assertEquals(name, "Album", tag.getFirst(FieldKey.ALBUM))
            assertEquals(name, "4", tag.getFirst(FieldKey.TRACK))
            assertTrue(name, tag.getFirst(FieldKey.COMMENT).contains(track.pageUrl))
            assertArrayEquals(name, cover, tag.firstArtwork.binaryData)
        }
    }

    @Test
    fun `keeps a file it can't tag unchanged`() = runTest {
        val broken = "ID3 but not really".toByteArray()
        val result = downloader(broken).download(track, folder.root) {}

        assertArrayEquals(broken, result.file.readBytes())
    }

    @Test
    fun `refuses a page sent instead of audio`() = runTest {
        val error = failure { downloader("<html></html>".toByteArray()).download(track, folder.root) {} }

        assertEquals(DownloadError.UnsupportedFormat, error.error)
        assertFalse(error.canRetry)
    }

    @Test
    fun `retries only temporary failures`() = runTest {
        mapOf(
            HttpStatusCode.ServiceUnavailable to (DownloadError.Network to true),
            HttpStatusCode.TooManyRequests to (DownloadError.Network to true),
            HttpStatusCode.NotFound to (DownloadError.NotAvailable to false),
            HttpStatusCode.Forbidden to (DownloadError.NotAvailable to false)
        ).forEach { (status, expected) ->
            val downloader = TrackDownloader(testClient(MockEngine { respondError(status) }))
            val error = failure { downloader.download(track, folder.root) {} }
            assertEquals(expected, error.error to error.canRetry)
        }
    }

    private inline fun failure(block: () -> Unit): DownloadException = try {
        block()
        throw AssertionError("Expected a failure")
    } catch (e: DownloadException) {
        e
    }
}
