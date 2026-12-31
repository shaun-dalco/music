package com.dn0ne.player.findmusic.domain

import java.text.Normalizer
import kotlin.math.abs

/**
 * Recognises the same recording when it comes from different places, such as two providers
 * or a file that is already in the library.
 */
class TrackFingerprint(title: String, artist: String, private val durationSeconds: Int) {
    private val title = normalize(title)
    private val artist = normalize(artist)

    fun matches(other: TrackFingerprint): Boolean =
        title.isNotEmpty() &&
                title == other.title &&
                artist == other.artist &&
                abs(durationSeconds - other.durationSeconds) <= DURATION_TOLERANCE_SECONDS

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKD)
            .lowercase()
            .filter { it.isLetterOrDigit() }

    private companion object {
        const val DURATION_TOLERANCE_SECONDS = 3
    }
}

val OnlineTrack.fingerprint: TrackFingerprint
    get() = TrackFingerprint(title, artist, durationSeconds)
