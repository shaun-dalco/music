package com.dn0ne.player.findmusic.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.dn0ne.player.core.data.Settings
import com.dn0ne.player.findmusic.domain.OnlineTrack
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/** Saves finished downloads to the shared Music folder, where every music player finds them. */
class MusicStore(
    private val context: Context,
    private val settings: Settings
) {
    /** @throws IOException if the file can't be written */
    suspend fun save(file: File, track: OnlineTrack, format: AudioFormat): Uri {
        val name = fileName(track)
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            insertIntoMediaStore(file, name, track, format)
        } else {
            copyToMusicFolder(file, name, format)
        }

        includeInLibrary()
        return uri
    }

    fun exists(uri: Uri): Boolean = try {
        context.contentResolver
            .query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)
            ?.use { it.moveToFirst() } == true
    } catch (_: SecurityException) {
        false
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun insertIntoMediaStore(
        file: File,
        name: String,
        track: OnlineTrack,
        format: AudioFormat
    ): Uri {
        val resolver = context.contentResolver
        val collection =
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(
            collection,
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.${format.extension}")
                put(MediaStore.Audio.Media.MIME_TYPE, format.systemMimeType())
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME"
                )
                put(MediaStore.Audio.Media.TITLE, track.title)
                put(MediaStore.Audio.Media.ARTIST, track.artist)
                track.album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        ) ?: throw IOException("MediaStore refused the file")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
            } ?: throw IOException("Can't open $uri")

            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }

        // Reads the duration and the embedded tags
        resolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.let { scan(it) }

        return uri
    }

    @Suppress("DEPRECATION")
    private suspend fun copyToMusicFolder(file: File, name: String, format: AudioFormat): Uri {
        val folder = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            FOLDER_NAME
        )
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't create $folder")

        val target = generateSequence(0) { it + 1 }
            .map { File(folder, if (it == 0) name else "$name ($it)") }
            .map { File("${it.path}.${format.extension}") }
            .first { !it.exists() }

        try {
            file.copyTo(target)
            return scan(target.path) ?: throw IOException("Can't scan $target")
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    private suspend fun scan(path: String): Uri? = withTimeoutOrNull(SCAN_TIMEOUT_MILLIS) {
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, uri ->
                if (continuation.isActive) continuation.resume(uri)
            }
        }
    }

    /** Shows the downloads in the library even if the Music folder isn't part of it. */
    @Suppress("DEPRECATION")
    private fun includeInLibrary() {
        if (!settings.isScanModeInclusive.value || settings.scanMusicFolder.value) return

        val musicFolder =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).path
        val folder = "$musicFolder/$FOLDER_NAME"
        val included = settings.extraScanFolders.value
        if (musicFolder !in included && folder !in included) {
            settings.updateExtraScanFolders(included + folder)
        }
    }

    /** MediaStore adds a second extension if the type isn't the one it expects for the first. */
    private fun AudioFormat.systemMimeType(): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?.takeIf { it.startsWith("audio/") }
            ?: mimeType

    companion object {
        const val FOLDER_NAME = "Find Music"
        private const val SCAN_TIMEOUT_MILLIS = 10_000L
        private const val MAX_NAME_LENGTH = 80
        private val FORBIDDEN_CHARACTERS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        fun fileName(track: OnlineTrack): String =
            "${track.artist} - ${track.title}"
                .replace(FORBIDDEN_CHARACTERS, "_")
                .take(MAX_NAME_LENGTH)
                .trim(' ', '.')
                .ifEmpty { "Track ${track.id}" }
    }
}
