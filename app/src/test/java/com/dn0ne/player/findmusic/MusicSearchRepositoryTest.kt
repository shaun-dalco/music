package com.dn0ne.player.findmusic

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.MusicSearchRepository
import com.dn0ne.player.findmusic.data.provider.MusicProvider
import com.dn0ne.player.findmusic.data.provider.SearchPage
import com.dn0ne.player.findmusic.domain.SearchQuery
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicSearchRepositoryTest {
    private class FakeProvider(
        override val id: String,
        private val ids: List<String> = emptyList(),
        private val hasMore: Boolean = false,
        private val error: DataError.Network? = null,
        override val isConfigured: Boolean = true
    ) : MusicProvider {
        override val name = id
        override suspend fun search(
            query: SearchQuery,
            page: Int
        ): Result<SearchPage, DataError.Network> {
            delay(1000)
            error?.let { return Result.Error(it) }
            return Result.Success(SearchPage(ids.map { onlineTrack(it, id) }, hasMore))
        }
    }

    @Test
    fun `searches at the same time and mixes the results`() = runTest {
        val results = MusicSearchRepository(
            listOf(FakeProvider("a", listOf("1", "2", "3"), hasMore = true), FakeProvider("b", listOf("1")))
        ).search(SearchQuery("x"), 0)

        assertEquals(1000, currentTime)
        assertEquals(listOf("a:1", "b:1", "a:2", "a:3"), results.tracks.map { it.key })
        assertEquals(setOf("a"), results.providersWithMore)
    }

    @Test
    fun `one failing provider doesn't hide the others`() = runTest {
        val results = MusicSearchRepository(
            listOf(
                FakeProvider("a", error = DataError.Network.NoInternet),
                FakeProvider("b", listOf("1")),
                FakeProvider("c", listOf("1"), isConfigured = false)
            )
        ).search(SearchQuery("x"), 0)

        assertEquals(listOf("b:1"), results.tracks.map { it.key })
        assertEquals(listOf("a"), results.errors.map { it.provider.id })
    }
}
