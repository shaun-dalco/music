package com.dn0ne.player.findmusic.data.download

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.dn0ne.player.findmusic.domain.Download
import com.dn0ne.player.findmusic.domain.DownloadError
import com.dn0ne.player.findmusic.domain.DownloadState
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.fingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Queues, cancels and follows Find Music downloads. */
class DownloadManager(
    context: Context,
    private val store: DownloadStore,
    private val musicStore: MusicStore
) {
    private val workManager = WorkManager.getInstance(context)

    /** Newest first. */
    val downloads: Flow<List<Download>> = combine(
        store.entries,
        workManager.getWorkInfosByTagFlow(TAG)
    ) { entries, workInfos ->
        val infoByKey = workInfos
            .sortedBy { it.state.isFinished.not() } // an unfinished run wins over old ones
            .associateBy { info -> info.tags.firstOrNull { it.startsWith(KEY_TAG_PREFIX) } }

        entries.mapNotNull { entry ->
            val state = if (entry.uri != null) {
                DownloadState.Completed
            } else {
                infoByKey[KEY_TAG_PREFIX + entry.track.key]?.toDownloadState()
            }
            state?.let { Download(entry.track, it) }
        }
    }

    /** Skips tracks that are downloaded already, and songs that appear twice in the list. */
    suspend fun download(tracks: List<OnlineTrack>) = withContext(Dispatchers.IO) {
        forgetDeletedFiles()

        val picked = mutableListOf<OnlineTrack>()
        tracks.forEach { track ->
            val isDownloaded = store.find(track.key)?.uri != null
            val fingerprint = track.fingerprint
            if (track.downloadUrl != null &&
                !isDownloaded &&
                picked.none { it.fingerprint.matches(fingerprint) }
            ) {
                picked += track
            }
        }

        store.put(*picked.map { DownloadEntry(it) }.toTypedArray())
        picked.forEach { track ->
            workManager.enqueueUniqueWork(
                workName(track.key),
                // Leaves a running download of the same track alone
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setInputData(workDataOf(DownloadWorker.KEY_TRACK to track.key))
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .addTag(TAG)
                    .addTag(KEY_TAG_PREFIX + track.key)
                    .build()
            )
        }
    }

    fun cancel(track: OnlineTrack) {
        workManager.cancelUniqueWork(workName(track.key))
        store.remove(setOf(track.key))
    }

    /** Lets a track be downloaded again after its file was deleted. */
    suspend fun forgetDeletedFiles() = withContext(Dispatchers.IO) {
        val deleted = store.entries.value
            .filter { it.uri != null && !musicStore.exists(Uri.parse(it.uri)) }
            .map { it.track.key }
            .toSet()
        if (deleted.isNotEmpty()) store.remove(deleted)
    }

    private fun WorkInfo.toDownloadState(): DownloadState? = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
            if (runAttemptCount > 0) DownloadState.WaitingToRetry else DownloadState.Queued

        WorkInfo.State.RUNNING -> {
            val value = progress.getFloat(
                DownloadWorker.KEY_PROGRESS,
                DownloadWorker.UNKNOWN_PROGRESS
            )
            DownloadState.Running(value.takeIf { it >= 0 })
        }

        // The worker stores the file's location before it finishes
        WorkInfo.State.SUCCEEDED -> DownloadState.Completed

        WorkInfo.State.FAILED -> DownloadState.Failed(
            outputData.getString(DownloadWorker.KEY_ERROR)
                ?.let { name -> DownloadError.entries.firstOrNull { it.name == name } }
                ?: DownloadError.FailedToSave
        )

        WorkInfo.State.CANCELLED -> null
    }

    private fun workName(key: String) = "find-music-$key"

    private companion object {
        const val TAG = "find-music"
        const val KEY_TAG_PREFIX = "find-music-track:"
    }
}
