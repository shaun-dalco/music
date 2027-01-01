package com.dn0ne.player.findmusic.data

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.data.provider.MusicProvider
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchQuery
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Searches every configured provider at the same time and merges what they find. */
class MusicSearchRepository(private val providers: List<MusicProvider>) {
    val unconfiguredProviders: List<MusicProvider> = providers.filterNot { it.isConfigured }

    /** Configured providers whose terms must be shown to the user. */
    val providersWithTerms: List<MusicProvider> =
        providers.filter { it.isConfigured && it.terms != null }

    fun providerName(providerId: String): String =
        providers.firstOrNull { it.id == providerId }?.name ?: providerId

    /** @param providerIds limits the search, to load more from providers that have more */
    suspend fun search(
        query: SearchQuery,
        page: Int,
        providerIds: Set<String>? = null
    ): MusicSearchResults = coroutineScope {
        val searched = providers.filter {
            it.isConfigured && (providerIds == null || it.id in providerIds)
        }
        val results = searched
            .map { provider -> async { provider to provider.search(query, page) } }
            .awaitAll()

        val pages = results.mapNotNull { (provider, result) ->
            (result as? Result.Success)?.let { provider to it.data }
        }

        MusicSearchResults(
            tracks = interleave(pages.map { it.second.tracks }).distinctBy { it.key },
            providersWithMore = pages.filter { it.second.hasMore }.map { it.first.id }.toSet(),
            errors = results.mapNotNull { (provider, result) ->
                (result as? Result.Error)?.let { ProviderError(provider, it.error) }
            }
        )
    }

    /** Keeps each provider's own order of relevance, and gives every provider room at the top. */
    private fun interleave(lists: List<List<OnlineTrack>>): List<OnlineTrack> =
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index ->
            lists.mapNotNull { it.getOrNull(index) }
        }
}

data class MusicSearchResults(
    val tracks: List<OnlineTrack>,
    val providersWithMore: Set<String>,
    val errors: List<ProviderError>
)

data class ProviderError(
    val provider: MusicProvider,
    val error: DataError.Network
)
