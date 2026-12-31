package com.dn0ne.player.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dn0ne.player.MainActivity
import com.dn0ne.player.R
import com.dn0ne.player.downloader.data.DownloadQueue
import com.dn0ne.player.downloader.domain.DownloadState
import com.dn0ne.player.downloader.domain.DownloadTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** Keeps the app alive and shows the progress while [DownloadQueue] is working */
class DownloadService : Service() {
    private val queue by inject<DownloadQueue>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isObserving = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Has to be called on every start, even if the work is over by now
        createNotificationChannel(this)
        ServiceCompat.startForeground(
            this,
            PROGRESS_NOTIFICATION_ID,
            progressNotification(queue.tasks.value),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else 0
        )

        if (intent?.action == ACTION_CANCEL_ALL) queue.cancelAll()
        lastStartId = startId
        if (!isObserving) {
            isObserving = true
            observeTasks()
        } else if (!queue.isWorking.value) stopSelf(startId)
        return START_NOT_STICKY
    }

    /** Android 15 limits this type of service to 6 hours a day */
    override fun onTimeout(startId: Int, fgsType: Int) {
        queue.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    @OptIn(FlowPreview::class)
    private fun observeTasks() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        scope.launch {
            // Android drops updates of a notification that come more often
            queue.tasks.sample(500L).collect { tasks ->
                if (tasks.any { it.state.isRunning }) {
                    notificationManager.notify(PROGRESS_NOTIFICATION_ID, progressNotification(tasks))
                }
            }
        }
        scope.launch {
            // With the id, the service survives if another start is already on its way
            queue.isWorking.collect { if (!it) stopSelf(lastStartId) }
        }
    }

    private fun progressNotification(tasks: List<DownloadTask>): Notification {
        val running = tasks.filter { it.state.isRunning }
        val queued = tasks.count { it.state is DownloadState.Queued }
        val progress = running.map { (it.state as? DownloadState.Downloading)?.progress ?: 0f }
            .average().takeIf { !it.isNaN() } ?: 0.0

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(
                running.singleOrNull()?.title
                    ?: resources.getQuantityString(
                        R.plurals.downloader_downloading_count, running.size, running.size
                    )
            )
            .setContentText(
                if (queued > 0) {
                    resources.getQuantityString(R.plurals.downloader_queued_count, queued, queued)
                } else null
            )
            .setProgress(100, (progress * 100).toInt(), progress == 0.0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openDownloaderIntent(this))
            .addAction(0, getString(R.string.downloader_cancel_all), cancelIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_OPEN_DOWNLOADER = "com.dn0ne.player.action.OPEN_DOWNLOADER"
        private const val ACTION_CANCEL_ALL = "com.dn0ne.player.action.CANCEL_DOWNLOADS"
        private const val CHANNEL_ID = "downloader"
        private const val PROGRESS_NOTIFICATION_ID = 2001
        private const val RESULT_NOTIFICATION_ID = 2002

        /** Runs the service whenever there is work, and reports the results when it's over */
        suspend fun runWith(queue: DownloadQueue, context: Context) = coroutineScope {
            val batch = mutableSetOf<String>()
            launch {
                queue.isWorking.collect { if (it) start(context) }
            }
            combine(queue.tasks, queue.isWorking, ::Pair).collect { (tasks, isWorking) ->
                tasks.forEach { if (it.state.isRunning) batch += it.id }
                if (!isWorking && batch.isNotEmpty()) {
                    val finished = tasks.filter { it.id in batch && !it.state.isActive }
                    batch.clear()
                    notifyResults(context, finished.map { it.state })
                }
            }
        }

        private fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context, Intent(context, DownloadService::class.java)
                )
            } catch (e: IllegalStateException) {
                // Not allowed in the background. The download goes on for as long as the app lives
                Log.w("DownloadService", "Failed to start the service", e)
            }
        }

        private fun notifyResults(context: Context, states: List<DownloadState>) {
            val completed = states.count { it is DownloadState.Completed }
            val failed = states.count { it is DownloadState.Failed }
            if (completed + failed == 0) return

            createNotificationChannel(context)
            val texts = buildList {
                if (completed > 0) add(
                    context.resources.getQuantityString(
                        R.plurals.downloader_completed_count, completed, completed
                    )
                )
                if (failed > 0) add(
                    context.resources.getQuantityString(
                        R.plurals.downloader_failed_count, failed, failed
                    )
                )
            }
            context.getSystemService(NotificationManager::class.java).notify(
                RESULT_NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(texts.first())
                    .setContentText(texts.getOrNull(1))
                    .setAutoCancel(true)
                    .setContentIntent(openDownloaderIntent(context))
                    .build()
            )
        }

        private fun openDownloaderIntent(context: Context): PendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_DOWNLOADER),
                PendingIntent.FLAG_IMMUTABLE
            )

        private fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.downloader),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }
}
