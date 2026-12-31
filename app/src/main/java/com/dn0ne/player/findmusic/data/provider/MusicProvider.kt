package com.dn0ne.player.findmusic.data.provider

import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.SearchQuery

/**
 * A source of free music. To add one, implement this interface and add the
 * implementation to the list in `findMusicModule`.
 */
interface MusicProvider {
    /** Stable, because it is stored with downloads. */
    val id: String
    val name: String

    /** False when the provider needs a key that this build doesn't have. */
    val isConfigured: Boolean

    /**
     * Returns only tracks that the provider explicitly marks as free to download.
     *
     * @param page starts from 0
     */
    suspend fun search(
        query: SearchQuery,
        page: Int
    ): Result<SearchPage, DataError.Network>
}

data class SearchPage(
    val tracks: List<OnlineTrack>,
    val hasMore: Boolean
)
