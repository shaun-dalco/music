package com.dn0ne.player.downloader.data

import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.domain.SavedFile
import java.io.File

class DownloadException(message: String, cause: Throwable? = null) : Exception(message, cause)

class DownloadResult(
    val files: List<File>,
    /** True when [files] are the chapters of a single recording, in order */
    val areChapters: Boolean
)

interface DownloadEngine {
    /** @throws DownloadException if the info can't be fetched */
    suspend fun fetchInfo(url: String, isPlaylist: Boolean): MediaInfo

    /**
     * Downloads the media into a private working directory, continuing a partial download if
     * there is one.
     *
     * @throws DownloadException if the download fails
     */
    suspend fun download(
        task: DownloadTask,
        info: MediaInfo,
        onProgress: (progress: Float?, details: String) -> Unit
    ): DownloadResult

    /** Deletes everything that was downloaded for the task and not published yet */
    suspend fun clean(taskId: String)

    /** Deletes working directories of the tasks that are not in [taskIds] */
    suspend fun cleanAllExcept(taskIds: Set<String>)
}

interface MediaPublisher {
    suspend fun publish(
        task: DownloadTask,
        info: MediaInfo,
        result: DownloadResult
    ): List<SavedFile>

    suspend fun exists(file: SavedFile): Boolean
}
