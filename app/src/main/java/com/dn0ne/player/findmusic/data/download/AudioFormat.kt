package com.dn0ne.player.findmusic.data.download

/** An audio file format that Android can play, recognised by the first bytes of the file. */
enum class AudioFormat(val extension: String, val mimeType: String) {
    Mp3("mp3", "audio/mpeg"),
    Flac("flac", "audio/flac"),
    Ogg("ogg", "audio/ogg"),
    Wav("wav", "audio/x-wav"),
    M4a("m4a", "audio/mp4"),
    Aac("aac", "audio/aac");

    companion object {
        const val HEADER_SIZE = 12

        /** Servers often send a generic content type, so this looks at the content instead. */
        fun detect(header: ByteArray): AudioFormat? {
            fun textAt(offset: Int, text: String) =
                header.size >= offset + text.length &&
                        text.indices.all { header[offset + it] == text[it].code.toByte() }

            return when {
                textAt(0, "ID3") -> Mp3
                textAt(0, "fLaC") -> Flac
                textAt(0, "OggS") -> Ogg
                textAt(0, "RIFF") && textAt(8, "WAVE") -> Wav
                textAt(4, "ftyp") -> M4a
                header.size >= 2 && header[0] == 0xFF.toByte() -> {
                    val second = header[1].toInt() and 0xFF
                    when {
                        // ADTS uses the MPEG sync word with the layer bits set to zero
                        second and 0xF6 == 0xF0 -> Aac
                        second and 0xE0 == 0xE0 -> Mp3
                        else -> null
                    }
                }

                else -> null
            }
        }
    }
}
