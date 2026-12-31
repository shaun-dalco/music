package com.dn0ne.player.findmusic.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.dn0ne.player.MainActivity
import com.dn0ne.player.R
import com.dn0ne.player.app.data.repository.TrackRepository
import com.dn0ne.player.app.domain.track.Track
import com.dn0ne.player.findmusic.domain.DownloadError
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.domain.TrackFingerprint
import com.dn0ne.player.findmusic.domain.fingerprint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/** Downloads one track. WorkManager keeps it going, and retries it, when the app is closed. */
class DownloadWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters), KoinComponent {
    private val store: DownloadStore by inject()
    private val downloader: TrackDownloader by inject()
    private val musicStore: MusicStore by inject()
    private val trackRepository: TrackRepository by inject()

    private val notificationId = id.hashCode()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val track = inputData.getString(KEY_TRACK)?.let { store.find(it) }?.track
            ?: return@withContext Result.failure()

        // MainActivity clears the cache folder when it stops, so don't use that one
        val folder = File(applicationContext.noBackupFilesDir, "find-music/$id")

        try {
            slots.withPermit {
                showNotification(track, progress = null)
                saving.withLock { findExisting(track) }?.let { return@withContext succeed(track, it) }

                folder.deleteRecursively()
                if (!folder.mkdirs()) throw DownloadException(DownloadError.FailedToSave)

                var lastPercent = -1
                val downloaded = downloader.download(track, folder) { progress ->
                    val percent = progress?.let { (it * 100).toInt() }
                    if (percent != lastPercent) {
                        lastPercent = percent ?: -1
                        setProgress(workDataOf(KEY_PROGRESS to (progress ?: UNKNOWN_PROGRESS)))
                        // Android drops notifications that update too often
                        if (percent != null && percent % 10 == 0) showNotification(track, percent)
                    }
                }

                // One at a time, so the same song from two providers is saved only once
                saving.withLock {
                    withContext(NonCancellable) {
                        val uri = findExisting(track)
                            ?: musicStore.save(downloaded.file, track, downloaded.format).toString()
                        succeed(track, uri)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DownloadException) {
            Log.d(LOG_TAG, "Attempt $runAttemptCount failed for ${track.key}", e)
            if (e.canRetry && runAttemptCount < MAX_RETRIES) Result.retry() else fail(e.error)
        } catch (e: Exception) {
            Log.d(LOG_TAG, "Can't save ${track.key}", e)
            fail(DownloadError.FailedToSave)
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun succeed(track: OnlineTrack, uri: String): Result {
        store.markCompleted(track.key, uri)
        return Result.success()
    }

    private fun fail(error: DownloadError): Result =
        Result.failure(workDataOf(KEY_ERROR to error.name))

    /** Finds the song in the library, whether it was downloaded or was there before. */
    private fun findExisting(track: OnlineTrack): String? {
        val fingerprint = track.fingerprint
        return trackRepository.getTracks()
            .firstOrNull { it.fingerprint.matches(fingerprint) }
            ?.uri?.toString()
            ?: store.entries.value
                .firstOrNull { it.uri != null && it.track.fingerprint.matches(fingerprint) }
                ?.uri
                ?.takeIf { musicStore.exists(Uri.parse(it)) }
    }

    private suspend fun showNotification(track: OnlineTrack, progress: Int?) {
        try {
            setForeground(createForegroundInfo(track.title, progress))
        } catch (e: IllegalStateException) {
            // Android 12 and up may forbid it when a retry starts in the background.
            // The download still runs, but without a notification.
            Log.d(LOG_TAG, "Can't run in the foreground", e)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo(applicationContext.getString(R.string.find_music), progress = null)

    private fun createForegroundInfo(title: String, progress: Int?): ForegroundInfo {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.downloads),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.downloading))
            .setProgress(100, progress ?: 0, progress == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(
                android.R.drawable.ic_delete,
                context.getString(R.string.cancel),
                WorkManager.getInstance(context).createCancelPendingIntent(id)
            )
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val KEY_TRACK = "track"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val UNKNOWN_PROGRESS = -1f

        private const val LOG_TAG = "Download Worker"
        private const val CHANNEL_ID = "find-music-downloads"
        private const val MAX_RETRIES = 4

        private val slots = Semaphore(permits = 3)
        private val saving = Mutex()
    }
}

internal val Track.fingerprint: TrackFingerprint
    get() = TrackFingerprint(title.orEmpty(), artist.orEmpty(), duration / 1000)
