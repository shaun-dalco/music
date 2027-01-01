package com.dn0ne.player.app.domain.metadata

data class MetadataSearchResult(
    val id: String,
    val title: String,
    val artist: String,
    val albumId: String,
    val album: String,
    val albumArtist: String,
    val trackNumber: String? = null,
    val description: String? = null,
    val albumDescription: String? = null,
    val year: String? = null,
    val genres: List<String>? = null,
    val durationMs: Long? = null,
    val releaseDate: String? = null,
    /** Higher for official studio releases, lower for compilations and bootlegs. */
    val releaseRank: Int = 0,
    /** On how many releases the recording is, which tells well known songs from namesakes. */
    val releaseCount: Int = 0,
    val coverArtPreviewUrl: String? = null,
    /** How likely this is the song that was looked up, from 0 to 1. */
    val confidence: Double = 0.0
)
