package com.dn0ne.player.downloader.data

import com.dn0ne.player.downloader.domain.DownloadState
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.FailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Runs downloads one after another, at most [maxConcurrent] at a time, and keeps the list of them
 * across app restarts. The states follow Seal's DownloaderV2.
 *
 * @param scope must be confined to a single thread, it is what makes the state changes safe
 * @param canUseNetwork downloads wait in the queue until it is true
 */
class DownloadQueue(
    private val engine: DownloadEngine,
    private val publisher: MediaPublisher,
    private val store: DownloadTaskStore,
    private val scope: CoroutineScope,
    canUseNetwork: Flow<Boolean>,
    private val maxConcurrent: Int = 3
) {
    private val _tasks = MutableStateFlow(emptyList<DownloadTask>())
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    private val isNetworkUsable = canUseNetwork.stateIn(scope, SharingStarted.Eagerly, false)

    /** True when there is something to download but the network is not suitable */
    val isWaitingForNetwork: Flow<Boolean> = combine(_tasks, isNetworkUsable) { tasks, isUsable ->
        !isUsable && tasks.any { it.state is DownloadState.Queued }
    }.distinctUntilChanged()

    /** True while downloads are running or about to start */
    val isWorking: StateFlow<Boolean> = combine(_tasks, isNetworkUsable) { tasks, isUsable ->
        tasks.any { it.state.isRunning || isUsable && it.state is DownloadState.Queued }
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val jobs = mutableMapOf<String, Job>()
    private var isRestored = false

    init {
        scope.launch {
            val restored = store.load().map {
                // The process was killed. Starting on our own could use data unexpectedly
                if (it.state.isActive) it.copy(state = DownloadState.Canceled) else it
            }
            _tasks.update { restored + it }
            engine.cleanAllExcept(
                _tasks.value.filter { it.state !is DownloadState.Completed }.map { it.id }.toSet()
            )
            isRestored = true
            launch { saveChanges() }
            isNetworkUsable.collect { startNext() }
        }
    }

    /** Adds [newTasks] to the end of the queue. Ones that are already in progress are skipped. */
    fun enqueue(newTasks: List<DownloadTask>) {
        scope.launch {
            _tasks.update { current ->
                val active = current.filter { it.state.isActive }
                    .map { it.url to it.options.variant }
                current + newTasks.distinctBy { it.url to it.options.variant }
                    .filter { it.url to it.options.variant !in active }
            }
            startNext()
        }
    }

    fun cancel(taskId: String) {
        scope.launch { cancelNow(taskId) }
    }

    fun cancelAll() {
        scope.launch {
            _tasks.value.filter { it.state.isActive }.forEach { cancelNow(it.id) }
        }
    }

    fun retry(taskId: String) {
        scope.launch {
            // The previous attempt may still be shutting down
            jobs[taskId]?.join()
            updateTask(taskId) {
                if (it.state.isRestartable) it.copy(state = DownloadState.Queued) else it
            }
            startNext()
        }
    }

    /** Removes the task from the list, saved files are kept */
    fun remove(taskId: String) {
        scope.launch {
            val job = jobs[taskId]
            cancelNow(taskId)
            _tasks.update { tasks -> tasks.filterNot { it.id == taskId } }
            job?.join()
            engine.clean(taskId)
        }
    }

    fun removeFinished() {
        scope.launch {
            _tasks.update { tasks -> tasks.filterNot { it.state is DownloadState.Completed } }
        }
    }

    private fun cancelNow(taskId: String) {
        val state = _tasks.value.firstOrNull { it.id == taskId }?.state ?: return
        // Saving takes a moment, and interrupting it could leave a file that is not on the list
        if (!state.isActive || state is DownloadState.Saving) return

        updateTask(taskId) { it.copy(state = DownloadState.Canceled) }
        jobs[taskId]?.cancel()
        startNext()
    }

    private fun startNext() {
        while (isRestored && isNetworkUsable.value && jobs.size < maxConcurrent) {
            val next = _tasks.value.firstOrNull { it.state is DownloadState.Queued } ?: return

            updateTask(next.id) { it.copy(state = DownloadState.FetchingInfo) }
            val job = scope.launch(start = CoroutineStart.LAZY) { run(next) }
            jobs[next.id] = job
            job.invokeOnCompletion {
                scope.launch {
                    if (jobs[next.id] === job) jobs.remove(next.id)
                    startNext()
                }
            }
            job.start()
        }
    }

    private suspend fun run(task: DownloadTask) {
        try {
            val info = engine.fetchInfo(task.url, isPlaylist = false)
            if (info.isPlaylist) return fail(task.id, FailureReason.Playlist)
            if (info.isLiveNow) return fail(task.id, FailureReason.Live)

            updateTask(task.id) {
                it.copy(
                    title = task.options.customTitle ?: info.title ?: it.title,
                    uploader = info.author ?: it.uploader,
                    thumbnailUrl = info.thumbnail ?: it.thumbnailUrl,
                    duration = info.duration?.toInt() ?: it.duration,
                    mediaKey = info.mediaKey
                )
            }

            val existing = findDownloaded(task.copy(mediaKey = info.mediaKey))
            if (existing != null) {
                updateRunning(task.id, existing.copy(wasAlreadyDownloaded = true))
                return
            }

            updateRunning(task.id, DownloadState.Downloading())
            var lastProgress = -1
            val result = engine.download(task, info) { progress, details ->
                // Called for every line of the output
                val percent = progress?.let { (it * 100).toInt() } ?: -1
                if (percent != lastProgress || percent == -1) {
                    lastProgress = percent
                    updateTask(task.id) {
                        if (it.state is DownloadState.Downloading) {
                            it.copy(state = DownloadState.Downloading(progress, details.trim()))
                        } else it
                    }
                }
            }

            updateRunning(task.id, DownloadState.Saving)
            val files = publisher.publish(task, info, result)
            updateRunning(task.id, DownloadState.Completed(files))
            engine.clean(task.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message.orEmpty()
            val isOutOfStorage = "ENOSPC" in message || "No space left" in message
            fail(
                task.id,
                if (isOutOfStorage) FailureReason.NoStorage else FailureReason.Other,
                message
            )
        }
    }

    private suspend fun findDownloaded(task: DownloadTask): DownloadState.Completed? =
        _tasks.value
            .filter {
                it.id != task.id && it.options.variant == task.options.variant &&
                        (it.url == task.url || it.mediaKey != null && it.mediaKey == task.mediaKey)
            }
            .mapNotNull { it.state as? DownloadState.Completed }
            .firstOrNull { state ->
                state.files.isNotEmpty() && state.files.all { publisher.exists(it) }
            }

    private fun fail(taskId: String, reason: FailureReason, message: String = "") =
        updateRunning(taskId, DownloadState.Failed(reason, message))

    /** Unlike [updateTask], doesn't bring back to life a task that was canceled in the meantime */
    private fun updateRunning(taskId: String, state: DownloadState) = updateTask(taskId) {
        if (it.state.isRunning) it.copy(state = state) else it
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { tasks -> tasks.map { if (it.id == taskId) transform(it) else it } }
    }

    @OptIn(FlowPreview::class)
    private suspend fun saveChanges() {
        _tasks
            .map { tasks ->
                // Progress changes all the time and is not worth saving
                tasks.map {
                    if (it.state is DownloadState.Downloading) {
                        it.copy(state = DownloadState.Downloading())
                    } else it
                }
            }
            .distinctUntilChanged()
            .drop(1)
            .debounce(300L)
            .collect { store.save(it) }
    }
}
