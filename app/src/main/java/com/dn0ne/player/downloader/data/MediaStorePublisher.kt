package com.dn0ne.player.downloader.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.domain.SavedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Moves finished downloads to the shared Music and Movies directories, where the library, as well
 * as other players, can find them.
 */
class MediaStorePublisher(private val context: Context) : MediaPublisher {
    override suspend fun publish(
        task: DownloadTask,
        info: MediaInfo,
        result: DownloadResult
    ): List<SavedFile> = withContext(Dispatchers.IO) {
        if (result.areChapters && task.options.embedMetadata) {
            result.files.tagAsChaptersOf(
                album = task.options.customTitle ?: info.title ?: task.title
            )
        }

        val folder = when {
            result.areChapters -> task.options.customTitle ?: info.title ?: task.title
            else -> task.playlist?.title
        }?.toFileName()

        val saved = mutableListOf<SavedFile>()
        try {
            result.files.forEach { file ->
                saved += save(file, folder)
            }
        } catch (e: Exception) {
            // All or nothing, a retry would otherwise create duplicates
            saved.forEach { delete(it) }
            throw if (e is CancellationException) e else {
                DownloadException(e.message ?: "Failed to save the file", e)
            }
        }
        saved
    }

    override suspend fun exists(file: SavedFile): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openFileDescriptor(Uri.parse(file.uri), "r")
                ?.use { true } ?: false
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private suspend fun save(file: File, folder: String?): SavedFile {
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
        val isVideo = file.extension.lowercase() in videoExtensions
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            insertIntoMediaStore(file, folder, mimeType, isVideo)
        } else copyAndScan(file, folder, mimeType, isVideo)

        // The library refers to tracks by the uri of the common volume
        val libraryUri = if (!isVideo && uri.scheme == "content") {
            ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                ContentUris.parseId(uri)
            )
        } else uri

        return SavedFile(uri = libraryUri.toString(), name = file.name, isVideo = isVideo)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insertIntoMediaStore(
        file: File,
        folder: String?,
        mimeType: String?,
        isVideo: Boolean
    ): Uri {
        val resolver = context.contentResolver
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            // The provider rejects types that don't belong to the collection
            if (mimeType?.startsWith(if (isVideo) "video/" else "audio/") == true) {
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            }
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(folder, isVideo))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create a file in the media library")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
            } ?: throw IOException("Failed to write to the media library")

            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private suspend fun copyAndScan(
        file: File,
        folder: String?,
        mimeType: String?,
        isVideo: Boolean
    ): Uri {
        val directory = File(
            Environment.getExternalStorageDirectory(),
            relativePath(folder, isVideo)
        )
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Failed to create ${directory.path}")
        }

        val name = file.nameWithoutExtension.toFileName()
        val destination = generateSequence(0) { it + 1 }
            .map { File(directory, "$name${if (it == 0) "" else " ($it)"}.${file.extension}") }
            .first { !it.exists() }
        try {
            file.copyTo(destination)
        } catch (e: Exception) {
            destination.delete()
            throw e
        }

        return suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(
                context,
                arrayOf(destination.absolutePath),
                arrayOf(mimeType)
            ) { _, uri ->
                continuation.resume(uri ?: Uri.fromFile(destination))
            }
        }
    }

    private fun delete(file: SavedFile) {
        try {
            val uri = Uri.parse(file.uri)
            if (uri.scheme == "file") {
                uri.path?.let { File(it).delete() }
            } else context.contentResolver.delete(uri, null, null)
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to delete ${file.name}", e)
        }
    }

    private fun relativePath(folder: String?, isVideo: Boolean): String {
        val root = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
        return listOfNotNull(root, DIRECTORY, folder?.takeIf { it.isNotEmpty() }).joinToString("/")
    }

    /** Splitting copies the tags of the whole recording to every chapter */
    private fun List<File>.tagAsChaptersOf(album: String) {
        forEachIndexed { index, file ->
            try {
                val audioFile = AudioFileIO.read(file)
                audioFile.tagOrCreateAndSetDefault.apply {
                    setField(FieldKey.TITLE, file.nameWithoutExtension.substringAfter(' '))
                    setField(FieldKey.ALBUM, album)
                    setField(FieldKey.TRACK, (index + 1).toString())
                }
                audioFile.commit()
            } catch (e: Exception) {
                // Not every format is supported. The file itself is fine without the tags
                Log.w(TAG, "Failed to tag ${file.name}", e)
            }
        }
    }

    private companion object {
        const val TAG = "MediaStorePublisher"
        const val DIRECTORY = "Downloads"

        val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "3gp", "flv", "avi", "ts")
    }
}

internal fun String.toFileName(): String =
    replace("[\\\\/:*?\"<>|\\p{Cntrl}]".toRegex(), "_").trim(' ', '.').take(100).trimEnd()
