package com.dn0ne.player.downloader

import com.dn0ne.player.downloader.data.DownloadEngine
import com.dn0ne.player.downloader.data.DownloadException
import com.dn0ne.player.downloader.data.DownloadQueue
import com.dn0ne.player.downloader.data.DownloadResult
import com.dn0ne.player.downloader.data.DownloadTaskStore
import com.dn0ne.player.downloader.data.MediaPublisher
import com.dn0ne.player.downloader.domain.DownloadOptions
import com.dn0ne.player.downloader.domain.DownloadState
import com.dn0ne.player.downloader.domain.DownloadTask
import com.dn0ne.player.downloader.domain.FailureReason
import com.dn0ne.player.downloader.domain.MediaInfo
import com.dn0ne.player.downloader.domain.SavedFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadQueueTest {
    private val engine = FakeEngine()
    private val publisher = FakePublisher()
    private val store = FakeStore()
    private val network = MutableStateFlow(true)

    private fun TestScope.createQueue() = DownloadQueue(
        engine = engine,
        publisher = publisher,
        store = store,
        scope = backgroundScope,
        canUseNetwork = network,
        maxConcurrent = 2
    ).also { runCurrent() }

    private fun task(id: String, url: String = "https://example.com/$id") =
        DownloadTask(id = id, url = url, options = DownloadOptions())

    private fun DownloadQueue.state(id: String) = tasks.value.first { it.id == id }.state

    /** Background work doesn't count for advanceUntilIdle */
    private fun TestScope.finishAll() {
        advanceTimeBy(100_000L)
        runCurrent()
    }

    @Test
    fun `downloads run in order and only so many at once`() = runTest {
        val queue = createQueue()
        queue.enqueue(listOf(task("a"), task("b"), task("c")))
        runCurrent()

        assertTrue(queue.state("a").isRunning)
        assertTrue(queue.state("b").isRunning)
        assertEquals(DownloadState.Queued, queue.state("c"))
        assertTrue(queue.isWorking.value)

        finishAll()
        assertTrue(queue.tasks.value.all { it.state is DownloadState.Completed })
        assertEquals(listOf("a", "b", "c"), engine.downloaded)
        assertEquals(2, engine.maxRunning)
        assertFalse(queue.isWorking.value)
    }

    @Test
    fun `canceled download makes room and can be retried`() = runTest {
        val queue = createQueue()
        queue.enqueue(listOf(task("a"), task("b"), task("c")))
        advanceTimeBy(1500L)
        queue.cancel("a")
        runCurrent()

        assertEquals(DownloadState.Canceled, queue.state("a"))
        assertTrue(queue.state("c").isRunning)

        finishAll()
        assertEquals(DownloadState.Canceled, queue.state("a"))
        assertEquals(emptyList<String>(), engine.cleaned.filter { it == "a" })

        queue.retry("a")
        finishAll()
        assertTrue(queue.state("a") is DownloadState.Completed)
    }

    @Test
    fun `failure keeps the message and doesn't stop the queue`() = runTest {
        engine.failures["https://example.com/a"] = "Video unavailable"
        engine.failures["https://example.com/b"] = "OSError: [Errno 28] No space left on device"
        val queue = createQueue()
        queue.enqueue(listOf(task("a"), task("b"), task("c")))
        finishAll()

        assertEquals(
            DownloadState.Failed(FailureReason.Other, "Video unavailable"),
            queue.state("a")
        )
        assertEquals(
            FailureReason.NoStorage,
            (queue.state("b") as DownloadState.Failed).reason
        )
        assertTrue(queue.state("c") is DownloadState.Completed)
    }

    @Test
    fun `playlist link is not downloaded as a whole`() = runTest {
        engine.infos["https://example.com/a"] = MediaInfo(type = "playlist")
        val queue = createQueue()
        queue.enqueue(listOf(task("a")))
        finishAll()

        assertEquals(DownloadState.Failed(FailureReason.Playlist), queue.state("a"))
    }

    @Test
    fun `same media is not downloaded twice while the file exists`() = runTest {
        val info = MediaInfo(id = "x", extractorKey = "Youtube")
        engine.infos["https://example.com/a"] = info
        engine.infos["https://example.com/b"] = info
        val queue = createQueue()
        queue.enqueue(listOf(task("a")))
        finishAll()
        queue.enqueue(listOf(task("b")))
        finishAll()

        assertEquals(listOf("a"), engine.downloaded)
        assertTrue((queue.state("b") as DownloadState.Completed).wasAlreadyDownloaded)

        publisher.saved.clear()
        queue.enqueue(listOf(task("c", url = "https://example.com/b")))
        finishAll()
        assertEquals(listOf("a", "c"), engine.downloaded)
    }

    @Test
    fun `link that is in progress is not added again`() = runTest {
        val queue = createQueue()
        queue.enqueue(listOf(task("a"), task("b", url = "https://example.com/a")))
        queue.enqueue(listOf(task("c", url = "https://example.com/a")))
        runCurrent()

        assertEquals(listOf("a"), queue.tasks.value.map { it.id })
    }

    @Test
    fun `downloads wait for the network`() = runTest {
        network.value = false
        val queue = createQueue()
        queue.enqueue(listOf(task("a")))
        finishAll()
        assertEquals(DownloadState.Queued, queue.state("a"))
        assertFalse(queue.isWorking.value)

        network.value = true
        finishAll()
        assertTrue(queue.state("a") is DownloadState.Completed)
    }

    @Test
    fun `interrupted downloads are restored as canceled`() = runTest {
        store.tasks = listOf(
            task("a").copy(state = DownloadState.Downloading(0.5f)),
            task("b").copy(state = DownloadState.Completed(emptyList()))
        )
        val queue = createQueue()
        finishAll()

        assertEquals(DownloadState.Canceled, queue.state("a"))
        assertTrue(queue.state("b") is DownloadState.Completed)
        assertEquals(setOf("a"), engine.kept)

        queue.remove("a")
        finishAll()
        assertEquals(listOf("b"), store.tasks.map { it.id })
        assertEquals(listOf("a"), engine.cleaned)
    }

    @Test
    fun `saving can't be interrupted halfway`() = runTest {
        val queue = createQueue()
        queue.enqueue(listOf(task("a")))
        advanceTimeBy(2500L)
        assertEquals(DownloadState.Saving, queue.state("a"))
        queue.cancel("a")
        finishAll()

        assertTrue(queue.state("a") is DownloadState.Completed)
    }

    private class FakeEngine : DownloadEngine {
        val infos = mutableMapOf<String, MediaInfo>()
        val failures = mutableMapOf<String, String>()
        val downloaded = mutableListOf<String>()
        val cleaned = mutableListOf<String>()
        var kept: Set<String>? = null
        var maxRunning = 0
        private var running = 0

        override suspend fun fetchInfo(url: String, isPlaylist: Boolean): MediaInfo {
            delay(1000L)
            return infos[url] ?: MediaInfo(title = url)
        }

        override suspend fun download(
            task: DownloadTask,
            info: MediaInfo,
            onProgress: (progress: Float?, details: String) -> Unit
        ): DownloadResult {
            maxRunning = maxOf(maxRunning, ++running)
            try {
                onProgress(0.5f, "")
                delay(1000L)
                failures[task.url]?.let { throw DownloadException(it) }
                downloaded += task.id
                return DownloadResult(emptyList(), false)
            } finally {
                running--
            }
        }

        override suspend fun clean(taskId: String) {
            cleaned += taskId
        }

        override suspend fun cleanAllExcept(taskIds: Set<String>) {
            kept = taskIds
        }
    }

    private class FakePublisher : MediaPublisher {
        val saved = mutableSetOf<SavedFile>()

        override suspend fun publish(
            task: DownloadTask,
            info: MediaInfo,
            result: DownloadResult
        ): List<SavedFile> {
            delay(1000L)
            return listOf(SavedFile(task.id, task.id, false)).also { saved += it }
        }

        override suspend fun exists(file: SavedFile) = file in saved
    }

    private class FakeStore : DownloadTaskStore {
        var tasks = emptyList<DownloadTask>()
        override fun load() = tasks
        override fun save(tasks: List<DownloadTask>) {
            this.tasks = tasks
        }
    }
}
