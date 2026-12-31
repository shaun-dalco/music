package com.dn0ne.player.findmusic.domain

import kotlinx.serialization.Serializable

/**
 * A track found through a [com.dn0ne.player.findmusic.data.provider.MusicProvider].
 *
 * Providers must only create one for a track whose rights holder allows free downloads.
 */
@Serializable
data class OnlineTrack(
    val providerId: String,
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val trackNumber: String? = null,
    val durationSeconds: Int,
    val artworkUrl: String? = null,
    val quality: AudioQuality,
    val previewUrl: String,
    /** Null when downloads are switched off for the provider. */
    val downloadUrl: String?,
    /** The track's page on the provider's site. Provider terms require a link to it. */
    val pageUrl: String,
    val licenseUrl: String? = null
) {
    /** Identifies the track across all providers. */
    val key: String get() = "$providerId:$id"
}

/**
 * @property isOriginal the file is the one the artist uploaded, not a transcode
 */
@Serializable
data class AudioQuality(
    val format: String?,
    val bitrateKbps: Int? = null,
    val isVariableBitrate: Boolean = false,
    val isOriginal: Boolean = false
)
