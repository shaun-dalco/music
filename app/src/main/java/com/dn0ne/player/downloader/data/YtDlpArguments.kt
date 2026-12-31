package com.dn0ne.player.downloader.data

import com.dn0ne.player.downloader.domain.AudioFormat
import com.dn0ne.player.downloader.domain.AudioQuality
import com.dn0ne.player.downloader.domain.DownloadOptions
import com.dn0ne.player.downloader.domain.DownloadType
import com.dn0ne.player.downloader.domain.PlaylistPosition
import com.dn0ne.player.downloader.domain.splitArguments

/**
 * Builds yt-dlp command lines. Has no Android dependencies so that it can be unit tested.
 *
 * The set of options follows Seal's DownloadUtil (https://github.com/junkfood02/Seal, GPL-3.0),
 * narrowed down to what makes sense for a music library.
 */
object YtDlpArguments {
    const val OUTPUT_DIRECTORY = "out"
    const val CHAPTERS_DIRECTORY = "chapters"
    const val TEMP_DIRECTORY = "tmp"

    private const val CROP_TO_SQUARE = "-q:v 2 -vf \"crop='min(iw,ih)':'min(iw,ih)'\""

    fun info(
        config: DownloaderConfig,
        cookiesPath: String?,
        isPlaylist: Boolean
    ): List<String> = buildList {
        add("--dump-single-json")
        add("--flat-playlist")
        add(if (isPlaylist) "--yes-playlist" else "--no-playlist")
        add("--no-warnings")
        addAll(listOf("--retries", "3"))
        addNetworkOptions(config, cookiesPath)
        addAll(config.extraArguments.splitArguments())
    }

    fun download(
        options: DownloadOptions,
        config: DownloaderConfig,
        cookiesPath: String?,
        workingDirectory: String,
        playlist: PlaylistPosition? = null,
        hasAlbum: Boolean = false
    ): List<String> = buildList {
        add("--no-playlist")
        add("--no-mtime")
        add("--newline")
        addAll(listOf("--retries", "10"))
        addAll(listOf("--fragment-retries", "10"))
        addNetworkOptions(config, cookiesPath)
        if (config.concurrentFragments > 1) {
            addAll(listOf("--concurrent-fragments", config.concurrentFragments.toString()))
        }
        if (config.rateLimit > 0) {
            addAll(listOf("--limit-rate", "${config.rateLimit}K"))
        }

        when (options.type) {
            DownloadType.Audio -> addAudioOptions(options)
            DownloadType.Video -> addVideoOptions(options)
        }
        options.customTitle?.normalized()?.takeIf { it.isNotEmpty() }?.let {
            addAll(listOf("--parse-metadata", "${it.toLiteral()}:%(title)s"))
            addAll(listOf("--parse-metadata", "${it.toLiteral()}:%(meta_title)s"))
        }
        if (options.embedMetadata) addMetadataOptions(options, playlist, hasAlbum)
        if (options.skipNonMusic) {
            addAll(
                listOf(
                    "--sponsorblock-remove",
                    "music_offtopic,sponsor,selfpromo,interaction,intro,outro"
                )
            )
        }

        addAll(listOf("--paths", "home:$workingDirectory/$OUTPUT_DIRECTORY"))
        addAll(listOf("--paths", "temp:$workingDirectory/$TEMP_DIRECTORY"))
        addAll(listOf("--output", "%(title).150B.%(ext)s"))
        if (options.splitByChapters) {
            add("--split-chapters")
            addAll(
                listOf(
                    "--output",
                    "chapter:$workingDirectory/$CHAPTERS_DIRECTORY/" +
                            "%(section_number)03d %(section_title).150B.%(ext)s"
                )
            )
        }
        addAll(config.extraArguments.splitArguments())
    }

    private fun MutableList<String>.addNetworkOptions(
        config: DownloaderConfig,
        cookiesPath: String?
    ) {
        addAll(listOf("--socket-timeout", "15"))
        if (config.proxy.isNotBlank()) addAll(listOf("--proxy", config.proxy.trim()))
        if (config.forceIpv4) add("--force-ipv4")
        if (config.useCookies && cookiesPath != null) addAll(listOf("--cookies", cookiesPath))
    }

    private fun MutableList<String>.addAudioOptions(options: DownloadOptions) {
        add("--extract-audio")
        addAll(listOf("--format", options.formatId ?: "ba/b"))

        if (options.audioFormat == AudioFormat.Mp3) {
            addAll(listOf("--audio-format", "mp3"))
            val quality = options.audioQuality.bitrate?.let { "${it}K" } ?: "0"
            addAll(listOf("--audio-quality", quality))
        }
        if (options.formatId == null) {
            val sorting = listOfNotNull(
                when (options.audioFormat) {
                    AudioFormat.M4a -> "acodec:aac"
                    AudioFormat.Opus -> "acodec:opus"
                    AudioFormat.Best, AudioFormat.Mp3 -> null
                },
                options.audioQuality
                    .takeIf { it != AudioQuality.Best && options.audioFormat != AudioFormat.Mp3 }
                    ?.let { "abr~${it.bitrate}" }
            )
            if (sorting.isNotEmpty()) {
                addAll(listOf("--format-sort", sorting.joinToString(",")))
            }
        }
    }

    private fun MutableList<String>.addVideoOptions(options: DownloadOptions) {
        // A format that already has sound is used as it is, otherwise the best sound is added
        addAll(
            listOf(
                "--format",
                options.formatId?.let { "$it[acodec!=none]/$it+ba/$it" } ?: "bv*+ba/b"
            )
        )
        if (options.formatId == null) {
            val sorting = listOfNotNull(
                options.videoQuality.height?.let { "res:$it" },
                "vcodec:h264".takeIf { options.videoQuality.height != null },
                "acodec:aac"
            )
            addAll(listOf("--format-sort", sorting.joinToString(",")))
        }
        addAll(listOf("--merge-output-format", "mp4/mkv"))
        add("--embed-chapters")
    }

    private fun MutableList<String>.addMetadataOptions(
        options: DownloadOptions,
        playlist: PlaylistPosition?,
        hasAlbum: Boolean
    ) {
        add("--embed-metadata")
        add("--embed-thumbnail")
        if (options.cropArtwork && options.type == DownloadType.Audio) {
            // The converter, which does the cropping, skips images that are in the right format
            addAll(listOf("--convert-thumbnails", "jpg>png/jpeg>png/jpg"))
            addAll(
                listOf("--postprocessor-args", "ThumbnailsConvertor+ffmpeg_o:$CROP_TO_SQUARE")
            )
        } else {
            addAll(listOf("--convert-thumbnails", "jpg"))
        }

        addAll(listOf("--parse-metadata", "%(release_year,upload_date>%Y)s:%(meta_date)s"))
        val playlistTitle = playlist?.title?.normalized().orEmpty()
        if (playlist != null && !hasAlbum && playlistTitle.isNotEmpty()) {
            addAll(listOf("--parse-metadata", "${playlistTitle.toLiteral()}:%(meta_album)s"))
            addAll(listOf("--parse-metadata", "${playlist.index}:%(meta_track)s"))
        } else {
            addAll(listOf("--parse-metadata", "%(album,title)s:%(meta_album)s"))
        }
    }

    private fun String.normalized(): String =
        replace("\\s+".toRegex(), " ").trim().trimEnd('\\')

    /**
     * yt-dlp treats the source of `--parse-metadata` as a field name if it consists of letters
     * only and as an output template otherwise
     */
    private fun String.toLiteral(): String =
        if (matches("[a-zA-Z_]+".toRegex())) {
            "%(__literal|$this)s"
        } else replace("%", "%%").replace(":", "\\:")
}
