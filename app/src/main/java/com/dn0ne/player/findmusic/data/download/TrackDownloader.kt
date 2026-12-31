package com.dn0ne.player.findmusic.data.download

import android.util.Log
import com.dn0ne.player.findmusic.domain.DownloadError
import com.dn0ne.player.findmusic.domain.OnlineTrack
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

/** @property canRetry false when trying again would fail the same way */
class DownloadException(
    val error: DownloadError,
    val canRetry: Boolean = false,
    cause: Throwable? = null
) : Exception(error.name, cause)

/** Fetches a track to a local file and tags it. */
class TrackDownloader(
    private val client: HttpClient,
    private val tagger: AudioTagger = AudioTagger(),
    private val decodeArtwork: (ByteArray) -> Artwork? = Artwork::from
) {
    class DownloadedFile(val file: File, val format: AudioFormat)

    /**
     * @param folder where to put the file. The caller deletes it.
     * @param onProgress called with a value from 0 to 1, or null while the size is unknown
     * @throws DownloadException
     */
    suspend fun download(
        track: OnlineTrack,
        folder: File,
        onProgress: suspend (Float?) -> Unit
    ): DownloadedFile {
        val url = track.downloadUrl ?: throw DownloadException(DownloadError.NotAvailable)
        val temporary = File(folder, "download")

        try {
            fetch(url, temporary, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DownloadException) {
            throw e
        } catch (e: UnresolvedAddressException) {
            throw DownloadException(DownloadError.Network, canRetry = true, cause = e)
        } catch (e: IOException) {
            throw DownloadException(DownloadError.Network, canRetry = true, cause = e)
        }

        val header = ByteArray(AudioFormat.HEADER_SIZE)
        val headerSize = temporary.inputStream().use { it.read(header) }.coerceAtLeast(0)
        val format = AudioFormat.detect(header.copyOf(headerSize))
            ?: throw DownloadException(DownloadError.UnsupportedFormat)

        // The tagger picks a parser by the extension
        val file = File(folder, "download.${format.extension}")
        if (!temporary.renameTo(file)) throw DownloadException(DownloadError.FailedToSave)

        tag(file, track)
        return DownloadedFile(file, format)
    }

    private suspend fun fetch(
        url: String,
        target: File,
        onProgress: suspend (Float?) -> Unit
    ) {
        client.prepareGet(url) {
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
            }
        }.execute { response ->
            if (!response.status.isSuccess()) throw response.status.toException()

            val size = response.contentLength()?.takeIf { it > 0 }
            // Tagging and saving each need another copy of the file
            if (size != null && target.absoluteFile.parentFile!!.usableSpace < size * 3) {
                throw DownloadException(DownloadError.NoSpace)
            }

            onProgress(if (size == null) null else 0f)

            val channel = response.bodyAsChannel()
            val buffer = ByteArray(BUFFER_SIZE)
            var received = 0L
            target.outputStream().use { output ->
                while (true) {
                    val count = channel.readAvailable(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    received += count
                    if (size != null) onProgress((received.toFloat() / size).coerceAtMost(1f))
                }
            }

            if (received == 0L || size != null && received != size) {
                throw IOException("Got $received of $size bytes")
            }
        }
    }

    /** A track without tags is still worth keeping, so problems here don't fail the download. */
    private suspend fun tag(file: File, track: OnlineTrack) {
        val artwork = try {
            track.artworkUrl?.let { url ->
                val response = client.get(url)
                if (response.status.isSuccess()) decodeArtwork(response.body<ByteArray>()) else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(LOG_TAG, "No artwork for ${track.key}", e)
            null
        }

        // Work on a copy, so a failed write can't damage the download
        val tagged = File(file.parentFile, "tagged.${file.extension}")
        try {
            file.copyTo(tagged, overwrite = true)
            tagger.write(tagged, track, artwork)
            if (!tagged.renameTo(file)) Log.d(LOG_TAG, "Can't replace ${track.key}")
        } catch (e: Exception) {
            Log.d(LOG_TAG, "Can't tag ${track.key}", e)
        }
    }

    private fun HttpStatusCode.toException(): DownloadException {
        val isTemporary = value >= 500 ||
                this == HttpStatusCode.TooManyRequests ||
                this == HttpStatusCode.RequestTimeout
        return DownloadException(
            error = if (isTemporary) DownloadError.Network else DownloadError.NotAvailable,
            canRetry = isTemporary
        )
    }

    private companion object {
        const val LOG_TAG = "Track Downloader"
        const val BUFFER_SIZE = 64 * 1024
        const val SOCKET_TIMEOUT_MILLIS = 30_000L
    }
}
