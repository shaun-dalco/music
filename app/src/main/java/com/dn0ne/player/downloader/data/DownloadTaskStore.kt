package com.dn0ne.player.downloader.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.dn0ne.player.downloader.domain.DownloadTask
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

interface DownloadTaskStore {
    fun load(): List<DownloadTask>
    fun save(tasks: List<DownloadTask>)
}

class FileDownloadTaskStore(context: Context) : DownloadTaskStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, "download-tasks.json"))
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(): List<DownloadTask> = try {
        json.decodeFromString(file.readFully().toString(Charsets.UTF_8))
    } catch (e: IOException) {
        emptyList()
    } catch (e: SerializationException) {
        Log.w("DownloadTaskStore", "Failed to read the download list", e)
        emptyList()
    }

    override fun save(tasks: List<DownloadTask>) {
        try {
            val stream = file.startWrite()
            try {
                stream.write(json.encodeToString(tasks).toByteArray())
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            Log.w("DownloadTaskStore", "Failed to save the download list", e)
        }
    }
}
