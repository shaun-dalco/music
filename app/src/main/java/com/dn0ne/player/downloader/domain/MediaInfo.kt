package com.dn0ne.player.downloader.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The part of yt-dlp's info json that the app uses. Covers both single media and playlists.
 *
 * Adapted from Seal's VideoInfo (https://github.com/junkfood02/Seal, GPL-3.0)
 */
@Serializable
data class MediaInfo(
    @SerialName("_type") val type: String? = null,
    val id: String = "",
    val title: String? = null,
    val uploader: String? = null,
    val channel: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val thumbnail: String? = null,
    val duration: Double? = null,
    val formats: List<MediaFormat>? = null,
    val chapters: List<MediaChapter>? = null,
    val entries: List<PlaylistEntry?>? = null,
    @SerialName("live_status") val liveStatus: String? = null,
    @SerialName("is_live") val isLive: Boolean? = null,
    @SerialName("webpage_url") val webpageUrl: String? = null,
    @SerialName("extractor_key") val extractorKey: String? = null
) {
    val isPlaylist: Boolean
        get() = type == "playlist" || type == "multi_video"

    val isLiveNow: Boolean
        get() = isLive == true || liveStatus == "is_live" || liveStatus == "is_upcoming"

    val author: String?
        get() = artist ?: uploader ?: channel

    val mediaKey: String?
        get() = if (id.isBlank() || extractorKey.isNullOrBlank() ||
            extractorKey in extractorsWithoutIds
        ) {
            null
        } else "$extractorKey:$id"

    val audioFormats: List<MediaFormat>
        get() = formats.orEmpty().filter { it.hasAudio && !it.hasVideo }.reversed()

    val videoFormats: List<MediaFormat>
        get() = formats.orEmpty().filter { it.hasVideo }.reversed()
}

/** They handle arbitrary pages and use file names in place of ids, which are not unique */
private val extractorsWithoutIds = setOf("Generic", "HTML5MediaEmbed")

@Serializable
data class MediaFormat(
    @SerialName("format_id") val formatId: String = "",
    @SerialName("format_note") val note: String? = null,
    val ext: String? = null,
    val acodec: String? = null,
    val vcodec: String? = null,
    val height: Double? = null,
    val fps: Double? = null,
    val abr: Double? = null,
    val tbr: Double? = null,
    val resolution: String? = null,
    @SerialName("filesize") val fileSize: Double? = null,
    @SerialName("filesize_approx") val fileSizeApprox: Double? = null
) {
    // yt-dlp omits a codec it could not detect and sets it to "none" when there is no such stream
    private val isStoryboard: Boolean
        get() = acodec == "none" && vcodec == "none"

    val hasVideo: Boolean
        get() = !isStoryboard && vcodec != "none" &&
                (vcodec != null || height != null || resolution != "audio only" && acodec == null)

    val hasAudio: Boolean
        get() = !isStoryboard && acodec != "none"

    val size: Double?
        get() = fileSize ?: fileSizeApprox
}

@Serializable
data class MediaChapter(
    val title: String? = null,
    @SerialName("start_time") val startTime: Double? = null,
    @SerialName("end_time") val endTime: Double? = null
)

@Serializable
data class PlaylistEntry(
    val id: String? = null,
    val url: String? = null,
    @SerialName("webpage_url") val webpageUrl: String? = null,
    val title: String? = null,
    val duration: Double? = null,
    val uploader: String? = null,
    val channel: String? = null,
    val thumbnails: List<Thumbnail>? = null
) {
    val link: String?
        get() = listOfNotNull(webpageUrl, url).firstOrNull { it.startsWith("http") }
}

@Serializable
data class Thumbnail(val url: String? = null)
