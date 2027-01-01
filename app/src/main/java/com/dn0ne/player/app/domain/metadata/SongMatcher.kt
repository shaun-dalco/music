package com.dn0ne.player.app.domain.metadata

import kotlin.math.abs

/**
 * Orders search results by how likely they are to be the song in the file.
 */
object SongMatcher {
    /** Results at or above this confidence are shown as the best match. */
    const val CONFIDENT = 0.85

    private const val TITLE_WEIGHT = 0.45
    private const val ARTIST_WEIGHT = 0.35
    private const val DURATION_WEIGHT = 0.2
    private const val UNKNOWN = 0.5

    /** Files of the same recording differ by about this much. */
    private const val SAME_DURATION_MS = 2_000L
    private const val DIFFERENT_DURATION_MS = 15_000L

    private val versionWords =
        setOf("live", "remix", "acoustic", "instrumental", "karaoke", "demo", "cover", "mix", "edit")

    fun rank(
        results: List<MetadataSearchResult>,
        guesses: List<SongGuess>,
        album: String?,
        durationMs: Long
    ): List<MetadataSearchResult> =
        results
            .map { result ->
                result.copy(
                    confidence = guesses.maxOfOrNull { confidence(result, it, durationMs) } ?: 0.0
                )
            }
            .sortedWith(
                compareByDescending<MetadataSearchResult> { it.confidence }
                    .thenByDescending { album != null && it.album.comparable() == album.comparable() }
                    .thenByDescending { it.releaseCount }
                    .thenByDescending { it.releaseRank }
                    .thenBy { it.releaseDate ?: "9999" }
            )
            // The same album is usually listed once for every country and format
            .distinctBy { Triple(it.title.comparable(), it.artist.comparable(), it.album.comparable()) }

    internal fun confidence(
        result: MetadataSearchResult,
        guess: SongGuess,
        durationMs: Long
    ): Double {
        val title = similarity(guess.title, result.title)
        val artist = guess.artist?.let { artistSimilarity(it, result.artist) } ?: UNKNOWN
        val resultDuration = result.durationMs
        val duration = if (durationMs <= 0 || resultDuration == null) {
            UNKNOWN
        } else {
            val difference = abs(durationMs - resultDuration)
            1.0 - ((difference - SAME_DURATION_MS).toDouble() / (DIFFERENT_DURATION_MS - SAME_DURATION_MS))
                .coerceIn(0.0, 1.0)
        }

        // "Creep" isn't "Creep (acoustic)", even when both are the same length
        val guessVersion = guess.title.words().filter { it in versionWords }.toSet()
        val resultVersion = "${result.title} ${result.description.orEmpty()}".words()
            .filter { it in versionWords }.toSet()
        val versionPenalty = if (guessVersion == resultVersion) 0.0 else 0.2

        return (TITLE_WEIGHT * title + ARTIST_WEIGHT * artist + DURATION_WEIGHT * duration - versionPenalty)
            .coerceIn(0.0, 1.0)
    }

    private fun artistSimilarity(guessed: String, found: String): Double {
        val a = guessed.words().toSet()
        val b = found.words().toSet()
        return when {
            a.isEmpty() || b.isEmpty() -> similarity(guessed, found)
            // Files often name only the main artist, without the featured ones
            b.containsAll(a) -> 1.0
            a.containsAll(b) -> maxOf(0.9, similarity(guessed, found))
            else -> similarity(guessed, found)
        }
    }
}
