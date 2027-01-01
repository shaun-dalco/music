package com.dn0ne.player.app.domain.metadata

/**
 * What a library track probably is, judging by its tags and file name.
 */
data class SongGuess(
    val title: String,
    val artist: String? = null
) {
    /** The text shown in the search box. [fromText] reads it back. */
    val text: String
        get() = listOfNotNull(artist, title).joinToString(" - ")

    companion object {
        private val dash = Regex("""\s+[-–—|]\s+""")
        private val bracketed = Regex("""\s*(\([^()]*\)|\[[^\[\]]*]|【[^【】]*】)""")
        private val noise = Regex(
            """\b(official|lyrics?|audio|music video|video|visuali[sz]er|hd|hq|4k|1080p|720p|m/?v|""" +
                    """remaster(ed)?|explicit|free download|full song|ncs release)\b""",
            RegexOption.IGNORE_CASE
        )
        private val remasterSuffix =
            Regex("""\s+-\s+(\d{4}\s+)?(digital(ly)?\s+)?remaster(ed)?(\s+\d{4})?$""", RegexOption.IGNORE_CASE)
        private val videoId = Regex("""\s*\[[A-Za-z0-9_-]{11}]$""")
        private val featuring =
            Regex("""\s*(\((feat\.?|ft\.?|featuring)\s[^()]*\)|\s(feat\.|ft\.?|featuring)\s.*$)""", RegexOption.IGNORE_CASE)
        private val trackNumber = Regex("""^(\d{1,2}-)?\d{1,3}(\.\s*|\s*-\s+|\s+-\s*|_+)(?=\S)""")
        private val zeroPaddedTrackNumber = Regex("""^0\d\s+(?=\S)""")
        private val audioExtension =
            Regex("""\.(mp3|m4a|mp4|aac|flac|ogg|oga|opus|wav|wma|webm|aiff?)$""", RegexOption.IGNORE_CASE)
        private val spaces = Regex("""\s+""")
        private val unknownArtists = setOf("", "unknown", "unknownartist", "variousartists")

        /**
         * Possible readings of a track, the most likely first.
         */
        fun from(title: String?, artist: String?, fileName: String?): List<SongGuess> {
            val cleanFileName = fileName?.substringAfterLast('/')?.let(::cleanFileName)
            val titleIsFileName = title.isNullOrBlank() ||
                    audioExtension.containsMatchIn(title) ||
                    title == fileName?.substringAfterLast('/')?.replace(audioExtension, "")
            val name = (if (titleIsFileName) cleanFileName else cleanTitle(title.orEmpty()))
                ?.takeIf { it.isNotBlank() }
                ?: return emptyList()
            val knownArtist = artist?.let(::cleanArtist)

            val guesses = buildList {
                val split = split(name)
                when {
                    split == null -> {
                        add(SongGuess(name, knownArtist))
                        if (knownArtist == null) {
                            cleanFileName?.let(::split)?.let { (left, right) ->
                                // The file name often has the artist when the tags don't
                                if (right.comparable() == name.comparable()) add(0, SongGuess(name, left))
                                if (left.comparable() == name.comparable()) add(0, SongGuess(name, right))
                            }
                        }
                    }

                    knownArtist == null -> {
                        add(SongGuess(split.second, split.first))
                        add(SongGuess(split.first, split.second))
                    }

                    split.first.comparable() == knownArtist.comparable() ->
                        add(SongGuess(split.second, knownArtist))

                    split.second.comparable() == knownArtist.comparable() ->
                        add(SongGuess(split.first, knownArtist))

                    else -> {
                        // The artist can be the name of the channel that uploaded the song
                        add(SongGuess(split.second, split.first))
                        add(SongGuess(name, knownArtist))
                    }
                }
            }
            return guesses.distinct()
        }

        /**
         * Reads what was typed in the search box: "Artist - Title", or words from either.
         */
        fun fromText(text: String): SongGuess {
            val (artist, title) = split(text.trim()) ?: return SongGuess(text.trim())
            return SongGuess(title, artist)
        }

        private fun split(name: String): Pair<String, String>? {
            val match = dash.find(name) ?: return null
            val left = name.substring(0, match.range.first).trim()
            val right = name.substring(match.range.last + 1).trim()
            return if (left.isEmpty() || right.isEmpty()) null else left to right
        }

        private fun cleanFileName(name: String): String =
            name.replace(audioExtension, "")
                .replace(trackNumber, "")
                .replace(zeroPaddedTrackNumber, "")
                .replace('_', ' ')
                .let(::cleanTitle)

        private fun cleanTitle(title: String): String {
            val cleaned = title
                .replace(audioExtension, "")
                .replace(videoId, "")
                .replace(featuring, "")
                .replace(bracketed) { if (noise.containsMatchIn(it.value)) "" else it.value }
                .replace(remasterSuffix, "")
                .replace(spaces, " ")
                .trim()
            return cleaned.ifEmpty { title.trim() }
        }

        private fun cleanArtist(artist: String): String? =
            artist
                .removeSuffix(" - Topic")
                .replace(Regex("""(?<=\p{Ll})VEVO$"""), "")
                .trim()
                .takeIf { it.comparable() !in unknownArtists }
    }
}
