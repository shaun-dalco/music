package com.dn0ne.player.downloader

import com.dn0ne.player.downloader.data.toFileName
import com.dn0ne.player.downloader.data.toReadableError
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.domain.findUrls
import com.dn0ne.player.downloader.domain.splitArguments
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloaderDomainTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `links are found in shared text`() {
        assertEquals(
            listOf("https://youtu.be/abc?si=1", "https://example.com/a_b"),
            "Listen: https://youtu.be/abc?si=1 and\nhttps://example.com/a_b. https://youtu.be/abc?si=1"
                .findUrls()
        )
        assertEquals(emptyList<String>(), "nothing here".findUrls())
    }

    @Test
    fun `arguments are split like in a shell`() {
        assertEquals(
            listOf("-a", "b c", "it's", "", "d e"),
            "-a 'b c'  \"it's\" '' d\\ e ".splitArguments()
        )
        assertEquals(emptyList<String>(), "  ".splitArguments())
    }

    @Test
    fun `formats are sorted out by streams`() {
        val info = json.decodeFromString<MediaInfo>(
            """{"id":"x","extractor_key":"Youtube","formats":[
                {"format_id":"sb0","acodec":"none","vcodec":"none"},
                {"format_id":"140","acodec":"mp4a.40.2","vcodec":"none","filesize":10},
                {"format_id":"137","acodec":"none","vcodec":"avc1","height":1080},
                {"format_id":"18","acodec":"mp4a.40.2","vcodec":"avc1","height":360}]}"""
        )
        assertEquals(listOf("140"), info.audioFormats.map { it.formatId })
        assertEquals(listOf("18", "137"), info.videoFormats.map { it.formatId })
        assertEquals("Youtube:x", info.mediaKey)
        assertFalse(info.isPlaylist)
    }

    @Test
    fun `playlist entries may be missing`() {
        val info = json.decodeFromString<MediaInfo>(
            """{"_type":"playlist","title":"Mix","extractor_key":"Generic","id":"y","entries":[
                {"id":"a","url":"https://example.com/a","title":"A"},null,{"id":"b","title":"B"}]}"""
        )
        assertTrue(info.isPlaylist)
        assertEquals(listOf("https://example.com/a", null, null), info.entries!!.map { it?.link })
        // Ids of the generic extractor are only file names
        assertNull(info.mediaKey)
        assertNull(MediaInfo(id = "clip-1", extractorKey = "HTML5MediaEmbed").mediaKey)
    }

    @Test
    fun `errors are extracted from the output`() {
        assertEquals(
            "[youtube] abc: Video unavailable",
            "WARNING: x\nERROR: [youtube] abc: Video unavailable\n".toReadableError()
        )
        assertEquals("Killed", "Killed\n".toReadableError())
    }

    @Test
    fun `folder names are safe`() {
        assertEquals("AC_DC_ Live_", " AC/DC: Live?. ".toFileName())
    }
}
