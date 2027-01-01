package com.dn0ne.player.findmusic.di

import com.dn0ne.player.BuildConfig
import com.dn0ne.player.R
import com.dn0ne.player.findmusic.data.MusicSearchRepository
import com.dn0ne.player.findmusic.data.download.DownloadManager
import com.dn0ne.player.findmusic.data.download.DownloadStore
import com.dn0ne.player.findmusic.data.download.MusicStore
import com.dn0ne.player.findmusic.data.download.TrackDownloader
import com.dn0ne.player.findmusic.data.provider.AudiusMusicProvider
import com.dn0ne.player.findmusic.data.provider.JamendoMusicProvider
import com.dn0ne.player.findmusic.data.provider.YouTubeMusicProvider
import com.dn0ne.player.findmusic.data.provider.androidAppIdentity
import com.dn0ne.player.findmusic.presentation.FindMusicViewModel
import com.dn0ne.player.findmusic.presentation.PreviewPlayer
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val findMusicModule = module {

    single<MusicSearchRepository> {
        MusicSearchRepository(
            // Add new sources here
            providers = listOf(
                JamendoMusicProvider(
                    client = get(),
                    clientId = BuildConfig.JAMENDO_CLIENT_ID,
                    downloadsEnabled = BuildConfig.JAMENDO_DOWNLOADS_ENABLED
                ),
                AudiusMusicProvider(
                    client = get(),
                    appName = androidContext().getString(R.string.app_name),
                    apiKey = BuildConfig.AUDIUS_API_KEY,
                    downloadsEnabled = BuildConfig.AUDIUS_DOWNLOADS_ENABLED
                ),
                YouTubeMusicProvider(
                    client = get(),
                    apiKey = BuildConfig.YOUTUBE_API_KEY,
                    androidApp = androidContext().androidAppIdentity()
                )
            )
        )
    }

    single<DownloadStore> {
        DownloadStore(context = androidContext())
    }

    single<MusicStore> {
        MusicStore(
            context = androidContext(),
            settings = get()
        )
    }

    single<TrackDownloader> {
        TrackDownloader(client = get())
    }

    single<DownloadManager> {
        DownloadManager(
            context = androidContext(),
            store = get(),
            musicStore = get()
        )
    }

    viewModel<FindMusicViewModel> {
        FindMusicViewModel(
            searchRepository = get(),
            downloadManager = get(),
            trackRepository = get(),
            previewPlayer = PreviewPlayer(context = androidContext())
        )
    }
}
