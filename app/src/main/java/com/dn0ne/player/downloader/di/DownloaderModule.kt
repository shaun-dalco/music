package com.dn0ne.player.downloader.di

import com.dn0ne.player.downloader.DownloadService
import com.dn0ne.player.downloader.data.DownloadQueue
import com.dn0ne.player.downloader.data.DownloaderSettings
import com.dn0ne.player.downloader.data.FileDownloadTaskStore
import com.dn0ne.player.downloader.data.MediaStorePublisher
import com.dn0ne.player.downloader.data.YtDlpEngine
import com.dn0ne.player.downloader.data.observeMetered
import com.dn0ne.player.downloader.presentation.DownloaderViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@OptIn(ExperimentalCoroutinesApi::class)
val downloaderModule = module {
    single<DownloaderSettings> {
        DownloaderSettings(context = androidContext())
    }

    single<YtDlpEngine> {
        YtDlpEngine(
            context = androidContext(),
            settings = get()
        )
    }

    single<DownloadQueue> {
        val context = androidContext()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
        DownloadQueue(
            engine = get<YtDlpEngine>(),
            publisher = MediaStorePublisher(context = context),
            store = FileDownloadTaskStore(context = context),
            scope = scope,
            canUseNetwork = combine(
                get<DownloaderSettings>().config,
                context.observeMetered()
            ) { config, isMetered -> !config.unmeteredOnly || !isMetered }
        ).also { queue ->
            scope.launch { DownloadService.runWith(queue, context) }
        }
    }

    viewModel<DownloaderViewModel> {
        DownloaderViewModel(
            queue = get(),
            engine = get<YtDlpEngine>(),
            settings = get()
        )
    }
}
