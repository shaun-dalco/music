package com.dn0ne.player.findmusic.data.provider

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchQuery

/**
 * A source of music. To add one, implement this interface and add the
 * implementation to the list in `findMusicModule`.
 */
interface MusicProvider {
    /** Stable, because it is stored with downloads. */
    val id: String
    val name: String

    /** False when the provider needs a key that this build doesn't have. */
    val isConfigured: Boolean

    /** Set when the provider's terms must be shown to the user. */
    val terms: ProviderTerms? get() = null

    /**
     * Tracks may have a download link only if the provider explicitly marks them as free to
     * download.
     *
     * @param page starts from 0
     */
    suspend fun search(
        query: SearchQuery,
        page: Int
    ): Result<SearchPage, DataError.Network>
}

data class ProviderTerms(
    val termsUrl: String,
    val privacyPolicyUrl: String
)

data class SearchPage(
    val tracks: List<OnlineTrack>,
    val hasMore: Boolean
)
