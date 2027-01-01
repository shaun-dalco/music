package com.dn0ne.player.app.domain.metadata

import com.dn0ne.player.app.data.remote.metadata.MetadataProvider
import com.dn0ne.player.app.domain.result.DataError
import com.dn0ne.player.app.domain.result.Result

/**
 * Finds the published recording that a library track most likely is.
 */
class SongFinder(private val metadataProvider: MetadataProvider) {

    /**
     * Searches with the strictest query first and relaxes it until there is a confident match.
     */
    suspend fun find(
        guesses: List<SongGuess>,
        album: String?,
        durationMs: Long
    ): Result<List<MetadataSearchResult>, DataError> {
        var ranked = emptyList<MetadataSearchResult>()
        var error: DataError? = null

        for (query in queries(guesses, durationMs)) {
            when (val result = metadataProvider.searchMetadata(query.text, query.durationMs)) {
                is Result.Error -> {
                    error = result.error
                    // The next query would fail the same way
                    break
                }

                is Result.Success -> {
                    ranked = SongMatcher.rank(ranked + result.data, guesses, album, durationMs)
                    if ((ranked.firstOrNull()?.confidence ?: 0.0) >= SongMatcher.CONFIDENT) break
                }
            }
        }

        return if (ranked.isEmpty() && error != null) Result.Error(error) else Result.Success(ranked)
    }

    /**
     * Searches for what was typed. MusicBrainz query syntax is passed on as it is.
     */
    suspend fun search(
        text: String,
        album: String?,
        durationMs: Long
    ): Result<List<MetadataSearchResult>, DataError> {
        if (!querySyntax.containsMatchIn(text)) {
            return find(listOf(SongGuess.fromText(text)), album, durationMs)
        }
        return metadataProvider.searchMetadata(text, durationMs)
    }

    internal data class Query(val text: String, val durationMs: Long)

    internal fun queries(guesses: List<SongGuess>, durationMs: Long): List<Query> = buildList {
        guesses.forEach { guess ->
            if (guess.artist != null) {
                add(Query("recording:${guess.title.quoted()} AND artist:${guess.artist.quoted()}", durationMs))
            } else {
                add(Query("recording:${guess.title.quoted()}", durationMs))
            }
        }
        // The file can have silence, an intro or a typo that the strict search trips over
        guesses.forEach { guess ->
            val title = guess.title.terms()
            val artist = guess.artist?.terms().orEmpty()
            when {
                title.isEmpty() -> Unit
                artist.isNotEmpty() ->
                    add(Query("recording:(${title.joinToString(" ")}) AND artist:(${artist.joinToString(" ")})", 0))

                else ->
                    add(Query(title.joinToString(" AND ") { "(recording:$it OR artist:$it)" }, 0))
            }
        }
    }.distinct()

    private fun String.quoted(): String =
        "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun String.terms(): List<String> =
        split(Regex("""\s+"""))
            .map { word -> word.trim { !it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
            // "~" also finds words that are one or two letters off
            .map { word ->
                if (word.length > 3 && word.all { it.isLetterOrDigit() }) "$word~" else word.quoted()
            }

    private companion object {
        val querySyntax = Regex(""""|\b(AND|OR|NOT)\b|\b[a-z]+:\S""")
    }
}
