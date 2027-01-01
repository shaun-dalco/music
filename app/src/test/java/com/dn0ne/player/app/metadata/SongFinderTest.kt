package com.dn0ne.player.app.metadata

import com.dn0ne.player.app.data.remote.metadata.MetadataProvider
import com.dn0ne.player.app.domain.metadata.MetadataSearchResult
import com.dn0ne.player.app.domain.metadata.SongFinder
import com.dn0ne.player.app.domain.metadata.SongGuess
import com.dn0ne.player.app.domain.metadata.SongMatcher
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongFinderTest {
    private val guess = SongGuess("Karma Police", "Radiohead")
    private val karmaPolice = result()

    private fun result(
        title: String = "Karma Police",
        artist: String = "Radiohead",
        album: String = "OK Computer",
        description: String? = null,
        durationMs: Long? = 264_000,
        releaseDate: String? = "1997-05-21",
        releaseRank: Int = 7
    ) = MetadataSearchResult(
        id = "$title$artist$description", title = title, artist = artist, albumId = "$album$releaseDate",
        album = album, albumArtist = artist, description = description,
        durationMs = durationMs, releaseDate = releaseDate, releaseRank = releaseRank
    )

    private class FakeProvider(
        private val answer: (Int) -> Result<List<MetadataSearchResult>, DataError>
    ) : MetadataProvider {
        val queries = mutableListOf<Pair<String, Long>>()

        override suspend fun searchMetadata(query: String, trackDuration: Long) =
            answer(queries.size).also { queries += query to trackDuration }

        override suspend fun getCoverArtBytes(searchResult: MetadataSearchResult) =
            Result.Error<ByteArray, DataError>(DataError.Network.NotFound)
    }

    private fun Result<List<MetadataSearchResult>, DataError>.results() =
        (this as Result.Success).data

    @Test
    fun `a confident match ends the search`() = runTest {
        val provider = FakeProvider { Result.Success(listOf(karmaPolice)) }
        val found = SongFinder(provider).find(listOf(guess), null, 264_000).results()

        assertEquals("OK Computer", found.single().album)
        assertEquals(
            listOf("recording:\"Karma Police\" AND artist:\"Radiohead\"" to 264_000L),
            provider.queries
        )
    }

    @Test
    fun `the search is relaxed when nothing is found`() = runTest {
        val provider = FakeProvider { Result.Success(if (it == 0) emptyList() else listOf(karmaPolice)) }
        val found = SongFinder(provider).find(listOf(guess), null, 300_000).results()

        assertEquals(1, found.size)
        assertEquals(
            "recording:(Karma~ Police~) AND artist:(Radiohead~)" to 0L,
            provider.queries.last()
        )
    }

    @Test
    fun `an error is reported only without results`() = runTest {
        val offline = Result.Error<List<MetadataSearchResult>, DataError>(DataError.Network.NoInternet)
        val failing = FakeProvider { offline }
        assertEquals(offline, SongFinder(failing).find(listOf(guess), null, 0))
        assertEquals(1, failing.queries.size)

        val weak = result(artist = "Someone Else")
        val failingLater = FakeProvider { if (it == 0) Result.Success(listOf(weak)) else offline }
        assertEquals(1, SongFinder(failingLater).find(listOf(guess), null, 0).results().size)
    }

    @Test
    fun `typed text can be words, artist and title, or query syntax`() = runTest {
        suspend fun queryFor(text: String): String {
            val provider = FakeProvider { Result.Success(emptyList()) }
            SongFinder(provider).search(text, null, 0)
            return provider.queries.last().first
        }

        assertEquals(
            "(recording:karma~ OR artist:karma~) AND (recording:radiohead~ OR artist:radiohead~)",
            queryFor("karma radiohead")
        )
        assertEquals("recording:(Karma~ Police~) AND artist:(Radiohead~)", queryFor("Radiohead - Karma Police"))
        assertEquals("\"4:44\" AND artist:\"Jay-Z\"", queryFor("\"4:44\" AND artist:\"Jay-Z\""))
    }

    @Test
    fun `the studio original comes before covers, live versions and compilations`() {
        val ranked = SongMatcher.rank(
            results = listOf(
                result(artist = "Karaoke Band"),
                result(description = "live, 1997-06-28: Glastonbury", album = "Bootleg", releaseRank = 2),
                result(album = "The Best Of", releaseDate = "2008-06-02", releaseRank = 5),
                result(releaseDate = "2009-03-24"),
                karmaPolice
            ),
            guesses = listOf(guess), album = null, durationMs = 264_000
        )

        assertEquals(listOf("OK Computer", "The Best Of"), ranked.take(2).map { it.album })
        assertEquals("1997-05-21", ranked.first().releaseDate)
        assertEquals("the same album is listed once", 4, ranked.size)
        assertTrue(ranked.first().confidence >= SongMatcher.CONFIDENT)
        assertTrue(ranked.drop(2).all { it.confidence < SongMatcher.CONFIDENT })
    }

    @Test
    fun `the album in the tags is preferred`() {
        val ranked = SongMatcher.rank(
            listOf(karmaPolice, result(album = "The Best Of", releaseRank = 5)),
            listOf(guess), album = "The Best of", durationMs = 264_000
        )
        assertEquals("The Best Of", ranked.first().album)
    }
}
