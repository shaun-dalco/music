package com.dn0ne.player.findmusic

import android.Manifest
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dn0ne.player.app.data.repository.TrackRepository
import com.dn0ne.player.core.data.Settings
import com.dn0ne.player.findmusic.data.download.DownloadManager
import com.dn0ne.player.findmusic.data.download.DownloadStore
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.DownloadError
import com.dn0ne.player.findmusic.domain.DownloadState
import com.dn0ne.player.findmusic.domain.OnlineTrack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** Runs real downloads, from a server inside the test to the device's Music folder. */
@RunWith(AndroidJUnit4::class)
class DownloadManagerTest {
    private val koin = GlobalContext.get()
    private val manager: DownloadManager = koin.get()
    private val store: DownloadStore = koin.get()
    private val library: TrackRepository = koin.get()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val resolver = instrumentation.targetContext.contentResolver
    private val server = TestServer()
    private val tracks = mutableListOf<OnlineTrack>()

    @Before
    fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        // The test files last half a second
        koin.get<Settings>().ignoreShortTracks = false
    }

    @After
    fun tearDown() {
        tracks.mapNotNull { savedUri(it) }.distinctBy { it.mediaId }.forEach {
            resolver.delete(it, null, null)
        }
        tracks.forEach { manager.cancel(it) }
        server.close()
        koin.get<Settings>().ignoreShortTracks = true
    }

    private fun track(path: String, title: String = "Song ${UUID.randomUUID()}") = OnlineTrack(
        providerId = "test",
        id = UUID.randomUUID().toString(),
        title = title,
        artist = "Test Artist",
        album = "Test Album",
        durationSeconds = 0,
        quality = AudioQuality("MP3"),
        previewUrl = server.url(path),
        downloadUrl = server.url(path),
        pageUrl = "https://example.com"
    ).also { tracks += it }

    private fun savedUri(track: OnlineTrack): Uri? = store.find(track.key)?.uri?.let(Uri::parse)

    /** One file can have several addresses, because its volume has two names. */
    private val Uri.mediaId: Long get() = ContentUris.parseId(this)

    private fun awaitState(track: OnlineTrack, matches: (DownloadState) -> Boolean) = runBlocking {
        withTimeout(90_000) {
            manager.downloads
                .mapNotNull { downloads -> downloads.find { it.track.key == track.key }?.state }
                .first(matches)
        }
    }

    private fun awaitEnd(track: OnlineTrack) = awaitState(track) { !it.isActive }

    @Test
    fun savesTaggedFilesToTheMusicFolderAndTheLibrary() {
        val downloads = listOf("mp3", "flac", "ogg", "wav", "m4a").associateWith {
            track("/silence.$it")
        }
        runBlocking { manager.download(downloads.values.toList()) }

        downloads.forEach { (extension, track) ->
            assertEquals(extension, DownloadState.Completed, awaitEnd(track))

            val uri = savedUri(track)!!
            resolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE),
                null, null, null
            )!!.use {
                assertTrue(it.moveToFirst())
                assertTrue(it.getString(0), it.getString(0).contains("/Music/Find Music/"))
                assertTrue(it.getString(0), it.getString(0).endsWith(".$extension"))
            }
            val saved = library.getTracks().find { it.uri.mediaId == uri.mediaId }
            assertNotNull(extension, saved)
            // Android doesn't read tags from WAV files on every version
            if (extension != "wav") {
                assertEquals(extension, track.title, saved!!.title)
                assertEquals(extension, "Test Album", saved.album)
            }
        }
    }

    @Test
    fun downloadsTheSameSongOnlyOnce() {
        val first = track("/silence.mp3")
        val sameSong = track("/silence.mp3", title = first.title)

        runBlocking { manager.download(listOf(first)) }
        awaitEnd(first)
        runBlocking { manager.download(listOf(first, sameSong)) }
        assertEquals(DownloadState.Completed, awaitEnd(sameSong))

        assertEquals(savedUri(first)!!.mediaId, savedUri(sameSong)!!.mediaId)
        assertEquals(1, server.requestCount("/silence.mp3"))
    }

    @Test
    fun retriesWhenTheServerIsBusy() {
        val track = track("/busy-once/silence.mp3")
        runBlocking { manager.download(listOf(track)) }

        assertEquals(DownloadState.Completed, awaitEnd(track))
        assertEquals(2, server.requestCount("/busy-once/silence.mp3"))
    }

    @Test
    fun reportsATrackThatIsGone() {
        val track = track("/gone.mp3")
        runBlocking { manager.download(listOf(track)) }

        assertEquals(DownloadState.Failed(DownloadError.NotAvailable), awaitEnd(track))
    }

    @Test
    fun cancelStopsTheDownload() {
        val track = track("/slow/silence.mp3")
        runBlocking { manager.download(listOf(track)) }
        awaitState(track) { it is DownloadState.Running && it.progress != null }

        manager.cancel(track)
        Thread.sleep(3000)

        assertNull(store.find(track.key))
        assertNull(library.getTracks().find { it.title == track.title })
    }

    private class TestServer {
        private val socket = ServerSocket(0)
        private val requests = ConcurrentHashMap<String, Int>()

        init {
            thread {
                try {
                    while (true) {
                        val client = socket.accept()
                        thread {
                            try {
                                client.use(::respond)
                            } catch (_: IOException) {
                                // The download was cancelled
                            }
                        }
                    }
                } catch (_: IOException) {
                    // The test is over
                }
            }
        }

        fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"
        fun requestCount(path: String) = requests[path] ?: 0
        fun close() = socket.close()

        private fun respond(client: Socket) {
            val reader = client.getInputStream().bufferedReader()
            val path = reader.readLine()?.split(' ')?.get(1) ?: return
            while (!reader.readLine().isNullOrEmpty()) Unit
            val count = requests.merge(path, 1, Int::plus)!!

            val body = javaClass.getResourceAsStream("/audio/${path.substringAfterLast('/')}")
                ?.use { it.readBytes() }
            val status = when {
                body == null -> "404 Not Found"
                path.startsWith("/busy-once") && count == 1 -> "503 Service Unavailable"
                else -> "200 OK"
            }
            val content = body?.takeIf { status.startsWith("200") } ?: ByteArray(0)

            client.getOutputStream().run {
                write("HTTP/1.1 $status\r\nContent-Length: ${content.size}\r\nConnection: close\r\n\r\n".toByteArray())
                content.toList().chunked(100).forEach {
                    write(it.toByteArray())
                    flush()
                    if (path.startsWith("/slow")) Thread.sleep(1000)
                }
            }
        }
    }
}
