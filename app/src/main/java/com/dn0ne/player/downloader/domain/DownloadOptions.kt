package com.dn0ne.player.downloader.domain

import kotlinx.serialization.Serializable

enum class DownloadType { Audio, Video }

/** [Mp3] is always converted, the other formats are preferred when the source offers them */
enum class AudioFormat { Best, M4a, Opus, Mp3 }

enum class AudioQuality(val bitrate: Int?) { Best(null), High(192), Medium(128), Low(64) }

enum class VideoQuality(val height: Int?) {
    Best(null), P2160(2160), P1440(1440), P1080(1080), P720(720), P480(480), P360(360)
}

/** What the user asked for. Stored with every download so that it can be retried as it was. */
@Serializable
data class DownloadOptions(
    val type: DownloadType = DownloadType.Audio,
    val audioFormat: AudioFormat = AudioFormat.M4a,
    val audioQuality: AudioQuality = AudioQuality.Best,
    val videoQuality: VideoQuality = VideoQuality.P1080,
    val embedMetadata: Boolean = true,
    val cropArtwork: Boolean = true,
    val splitByChapters: Boolean = false,
    val skipNonMusic: Boolean = false,
    /** Set when the user picked the format by hand, takes precedence over the presets */
    val formatId: String? = null,
    val customTitle: String? = null
) {
    /** Downloads of the same media with equal variants produce the same file */
    val variant: String
        get() = when {
            formatId != null -> "$type-$formatId"
            type == DownloadType.Audio -> "$type-$audioFormat-$audioQuality"
            else -> "$type-$videoQuality"
        } + if (splitByChapters) "-chapters" else ""
}
