package com.dn0ne.player.findmusic.data.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.dn0ne.player.findmusic.domain.OnlineTrack
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.wav.WavSaveOptions
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.id3.valuepair.ImageFormats
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.reference.PictureTypes
import org.jaudiotagger.tag.wav.WavTag
import java.io.ByteArrayOutputStream
import java.io.File

/** Writes track details, cover art and attribution into a downloaded file. */
class AudioTagger {

    /** @throws Exception if the format doesn't support tags or the file can't be parsed */
    fun write(file: File, track: OnlineTrack, artwork: Artwork?) {
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.tagAndConvertOrCreateAndSetDefault

        if (tag is WavTag) {
            // A WAV file has two tags, and only the ID3 one can hold cover art
            tag.setFields(track, artwork = null)
            tag.iD3Tag.setFields(track, artwork)
            writeBothWavTags(audioFile)
        } else {
            tag.setFields(track, artwork)
            AudioFileIO.write(audioFile)
        }
    }

    private fun Tag.setFields(track: OnlineTrack, artwork: Artwork?) {
        // The file may already carry tags from the artist, so leave out what isn't known
        listOf(
            FieldKey.TITLE to track.title,
            FieldKey.ARTIST to track.artist,
            FieldKey.ALBUM to track.album,
            FieldKey.GENRE to track.genre,
            FieldKey.YEAR to track.year,
            FieldKey.TRACK to track.trackNumber,
            // Creative Commons licences ask to keep the source and the licence with the work
            FieldKey.COMMENT to listOfNotNull(track.pageUrl, track.licenseUrl).joinToString(" | ")
        ).forEach { (key, value) ->
            if (!value.isNullOrBlank()) setField(key, value)
        }

        if (artwork != null) {
            deleteArtworkField()
            setField(artwork.toTagArtwork())
        }
    }

    /** The library has only a global option for this, so it's put back right away. */
    private fun writeBothWavTags(audioFile: AudioFile) = synchronized(lock) {
        val options = TagOptionSingleton.getInstance()
        val previous = options.wavSaveOptions
        options.wavSaveOptions = WavSaveOptions.SAVE_BOTH
        try {
            AudioFileIO.write(audioFile)
        } finally {
            options.wavSaveOptions = previous
        }
    }

    private fun Artwork.toTagArtwork() = SizedArtwork(width, height).also {
        it.binaryData = bytes
        it.mimeType = mimeType
        it.pictureType = PictureTypes.DEFAULT_ID
        it.description = ""
    }

    /**
     * FLAC and OGG tags need the picture's size. [AndroidArtwork] can't read it and throws,
     * so this one is told the size up front.
     */
    private class SizedArtwork(width: Int, height: Int) : AndroidArtwork() {
        init {
            this.width = width
            this.height = height
        }

        override fun setImageFromData(): Boolean = true
    }

    private companion object {
        val lock = Any()
    }
}

class Artwork(val bytes: ByteArray, val mimeType: String, val width: Int, val height: Int) {
    companion object {
        private val EMBEDDABLE_TYPES = setOf("image/jpeg", "image/png")

        /** Returns null if the bytes aren't an image. Converts WebP and the like to JPEG. */
        fun from(bytes: ByteArray): Artwork? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val mimeType = ImageFormats.getMimeTypeForBinarySignature(bytes)
            val embeddable = if (mimeType in EMBEDDABLE_TYPES) bytes else {
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                ByteArrayOutputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
                    it.toByteArray()
                }
            }

            return Artwork(
                bytes = embeddable,
                mimeType = mimeType.takeIf { it in EMBEDDABLE_TYPES } ?: "image/jpeg",
                width = bounds.outWidth,
                height = bounds.outHeight
            )
        }
    }
}
