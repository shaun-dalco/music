package com.dn0ne.player.downloader

import com.dn0ne.player.downloader.data.DownloaderConfig
import com.dn0ne.player.downloader.data.YtDlpArguments
import com.dn0ne.player.downloader.domain.AudioFormat
import com.dn0ne.player.downloader.domain.AudioQuality
import com.dn0ne.player.downloader.domain.DownloadOptions
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.PlaylistPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpArgumentsTest {
    private fun download(
        options: DownloadOptions = DownloadOptions(),
        config: DownloaderConfig = DownloaderConfig(),
        playlist: PlaylistPosition? = null,
        hasAlbum: Boolean = false
    ) = YtDlpArguments.download(options, config, "/cookies.txt", "/work", playlist, hasAlbum)

    private fun List<String>.valuesOf(option: String) =
        withIndex().filter { it.value == option }.map { this[it.index + 1] }

    @Test
    fun `audio is extracted without conversion by default`() {
        val arguments = download()
        assertTrue("--extract-audio" in arguments)
        assertFalse("--audio-format" in arguments)
        assertEquals(listOf("acodec:aac"), arguments.valuesOf("--format-sort"))
    }

    @Test
    fun `mp3 is converted with the requested bitrate`() {
        val arguments = download(
            DownloadOptions(audioFormat = AudioFormat.Mp3, audioQuality = AudioQuality.High)
        )
        assertEquals(listOf("mp3"), arguments.valuesOf("--audio-format"))
        assertEquals(listOf("192K"), arguments.valuesOf("--audio-quality"))
        assertFalse("--format-sort" in arguments)
    }

    @Test
    fun `picked format replaces the presets`() {
        val audio = download(DownloadOptions(formatId = "140"))
        assertEquals(listOf("140"), audio.valuesOf("--format"))
        assertFalse("--format-sort" in audio)

        val video = download(DownloadOptions(type = DownloadType.Video, formatId = "137"))
        assertEquals(listOf("137[acodec!=none]/137+ba/137"), video.valuesOf("--format"))
        assertFalse("--extract-audio" in video)
    }

    @Test
    fun `playlist is used as the album unless there is a real one`() {
        val playlist = PlaylistPosition(title = "Mix: 50% off", index = 3)
        val withoutAlbum = download(playlist = playlist).valuesOf("--parse-metadata")
        assertTrue("Mix\\: 50%% off:%(meta_album)s" in withoutAlbum)
        assertTrue("3:%(meta_track)s" in withoutAlbum)

        val withAlbum = download(playlist = playlist, hasAlbum = true).valuesOf("--parse-metadata")
        assertTrue("%(album,title)s:%(meta_album)s" in withAlbum)
    }

    @Test
    fun `single word titles are not mistaken for field names`() {
        val arguments = download(DownloadOptions(customTitle = "title")).valuesOf("--parse-metadata")
        assertTrue("%(__literal|title)s:%(title)s" in arguments)
    }

    @Test
    fun `cookies are passed only when enabled`() {
        assertFalse("--cookies" in download())
        assertEquals(
            listOf("/cookies.txt"),
            download(config = DownloaderConfig(useCookies = true)).valuesOf("--cookies")
        )
    }

    @Test
    fun `extra arguments come last`() {
        val arguments = download(
            config = DownloaderConfig(extraArguments = "--add-header \"X-Test: a b\"")
        )
        assertEquals(listOf("--add-header", "X-Test: a b"), arguments.takeLast(2))
    }
}
