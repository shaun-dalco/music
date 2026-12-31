package com.dn0ne.player.downloader.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.MediaInfo
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Runs the yt-dlp and FFmpeg builds packaged by youtubedl-android, the same ones Seal uses */
class YtDlpEngine(
    private val context: Context,
    private val settings: DownloaderSettings
) : DownloadEngine {
    enum class UpdateResult { Updated, UpToDate, Busy, Failed }

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }
    private val setupMutex = Mutex()
    private val runningProcesses = AtomicInteger(0)
    private var isInitialized = false

    private val downloadsDirectory = File(context.noBackupFilesDir, "downloads")
    private val cookiesFile = File(context.noBackupFilesDir, "downloader-cookies.txt")

    override suspend fun fetchInfo(url: String, isPlaylist: Boolean): MediaInfo {
        val response = execute(
            url = url,
            arguments = YtDlpArguments.info(settings.config.value, cookiesPath(), isPlaylist)
        )
        return try {
            json.decodeFromString<MediaInfo>(response.out)
        } catch (e: SerializationException) {
            throw DownloadException("Unexpected response from yt-dlp", e)
        }
    }

    override suspend fun download(
        task: DownloadTask,
        info: MediaInfo,
        onProgress: (progress: Float?, details: String) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val directory = File(downloadsDirectory, task.id)
        val output = File(directory, YtDlpArguments.OUTPUT_DIRECTORY)
        val chapters = File(directory, YtDlpArguments.CHAPTERS_DIRECTORY)

        // Leftovers of an attempt that was interrupted while saving. Partial files are in temp
        output.deleteRecursively()
        chapters.deleteRecursively()
        directory.mkdirs()

        execute(
            url = info.webpageUrl ?: task.url,
            arguments = YtDlpArguments.download(
                options = task.options,
                config = settings.config.value,
                cookiesPath = cookiesPath(),
                workingDirectory = directory.absolutePath,
                playlist = task.playlist,
                hasAlbum = info.album != null
            ),
            onProgress = onProgress
        )

        val chapterFiles = chapters.mediaFiles()
        val files = chapterFiles.ifEmpty { output.mediaFiles() }
        if (files.isEmpty()) throw DownloadException("yt-dlp finished without producing a file")
        DownloadResult(files = files, areChapters = chapterFiles.isNotEmpty())
    }

    override suspend fun clean(taskId: String) {
        withContext(Dispatchers.IO) {
            File(downloadsDirectory, taskId).deleteRecursively()
        }
    }

    override suspend fun cleanAllExcept(taskIds: Set<String>) {
        withContext(Dispatchers.IO) {
            downloadsDirectory.listFiles()?.forEach {
                if (it.name !in taskIds) it.deleteRecursively()
            }
        }
    }

    /** Sites change often, so yt-dlp has to be updated independently of the app */
    suspend fun update(): UpdateResult = setupMutex.withLock {
        try {
            initialize()
            updateLocked()
        } catch (e: DownloadException) {
            Log.w(TAG, "Failed to initialize yt-dlp", e)
            UpdateResult.Failed
        }
    }

    suspend fun version(): String? = withContext(Dispatchers.IO) {
        YoutubeDL.version(context)
    }

    suspend fun importCookies(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val content = context.contentResolver.openInputStream(uri)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }
            val isNetscapeFormat = content != null && content.lineSequence().any {
                it.split('\t').size == NETSCAPE_COOKIE_FIELDS
            }
            if (isNetscapeFormat) cookiesFile.writeText(content!!)
            isNetscapeFormat
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    suspend fun deleteCookies() {
        withContext(Dispatchers.IO) { cookiesFile.delete() }
    }

    private fun cookiesPath(): String? = cookiesFile.takeIf { it.exists() }?.absolutePath

    private suspend fun execute(
        url: String,
        arguments: List<String>,
        onProgress: ((Float?, String) -> Unit)? = null
    ): YoutubeDLResponse {
        setupMutex.withLock {
            initialize()
            if (isUpdateDue()) updateLocked()
            runningProcesses.incrementAndGet()
        }

        try {
            // Canceling the coroutine interrupts the thread, which makes the library kill yt-dlp
            return runInterruptible(Dispatchers.IO) {
                YoutubeDL.execute(
                    request = YoutubeDLRequest(url).addCommands(arguments),
                    processId = null,
                    callback = onProgress?.let {
                        { progress, _, line -> it(progress.toFraction(), line) }
                    }
                )
            }
        } catch (e: YoutubeDLException) {
            throw DownloadException(e.message.orEmpty().toReadableError(), e)
        } finally {
            runningProcesses.decrementAndGet()
        }
    }

    private suspend fun initialize() {
        if (isInitialized) return
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.init(context)
                FFmpeg.init(context)
                isInitialized = true
            } catch (e: YoutubeDLException) {
                throw DownloadException("Failed to set up yt-dlp", e)
            }
        }
    }

    private fun isUpdateDue(): Boolean {
        val config = settings.config.value
        val sinceLastCheck = System.currentTimeMillis() - config.lastUpdateCheck
        return config.autoUpdate && runningProcesses.get() == 0 &&
                sinceLastCheck !in 0..TimeUnit.DAYS.toMillis(UPDATE_INTERVAL_DAYS)
    }

    /** Must be called with [setupMutex] locked so that no process starts during the update */
    private suspend fun updateLocked(): UpdateResult = withContext(Dispatchers.IO) {
        if (runningProcesses.get() > 0) return@withContext UpdateResult.Busy

        val channel = if (settings.config.value.useNightlyBuilds) {
            YoutubeDL.UpdateChannel.NIGHTLY
        } else YoutubeDL.UpdateChannel.STABLE

        try {
            // The library waits for the server forever, and downloads wait for the update
            ensureReachable(channel.apiUrl)
            val status = YoutubeDL.updateYoutubeDL(context, channel)
            if (status == YoutubeDL.UpdateStatus.DONE) {
                UpdateResult.Updated
            } else UpdateResult.UpToDate
        } catch (e: Exception) {
            // The packaged version keeps working, there is no reason to fail the download
            Log.w(TAG, "Failed to update yt-dlp", e)
            UpdateResult.Failed
        } finally {
            settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis()) }
        }
    }

    private fun ensureReachable(url: String) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = UPDATE_TIMEOUT_MILLIS
            connection.readTimeout = UPDATE_TIMEOUT_MILLIS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Update server responded with ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun File.mediaFiles(): List<File> =
        walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in mediaExtensions }
            .sortedBy { it.name }
            .toList()

    private fun Float.toFraction(): Float? = if (this < 0f) null else (this / 100f).coerceAtMost(1f)

    private companion object {
        const val TAG = "YtDlpEngine"
        const val UPDATE_INTERVAL_DAYS = 3L
        const val UPDATE_TIMEOUT_MILLIS = 10_000
        const val NETSCAPE_COOKIE_FIELDS = 7

        val mediaExtensions = setOf(
            "mp3", "m4a", "aac", "opus", "ogg", "oga", "flac", "wav", "alac", "mka", "weba",
            "mp4", "mkv", "webm", "mov", "3gp", "flv", "avi", "ts"
        )
    }
}

internal fun String.toReadableError(): String {
    val errors = lineSequence().filter { it.startsWith("ERROR:") }.toList()
    return errors.lastOrNull()
        ?.removePrefix("ERROR:")
        // Advice for command line users
        ?.substringBefore("; please report this issue on")
        ?.trim()
        ?: trim().takeLast(500)
}
