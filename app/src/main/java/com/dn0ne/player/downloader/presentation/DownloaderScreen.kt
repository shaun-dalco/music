package com.dn0ne.player.downloader.presentation

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.dn0ne.player.R
import com.dn0ne.player.downloader.domain.SavedFile

/**
 * The downloader section. Depends on the rest of the app only for playing what was downloaded.
 */
@Composable
fun DownloaderScreen(
    viewModel: DownloaderViewModel,
    onPlayTrack: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val withPermission = rememberDownloadPermission(
        onDenied = { viewModel.showMessage(R.string.write_permission_denied) }
    )

    BackHandler(enabled = state.page != DownloaderPage.Main, onBack = viewModel::back)

    AnimatedContent(
        targetState = state.page,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentKey = { it::class },
        label = "downloader-page",
        modifier = modifier
    ) { page ->
        when (page) {
            DownloaderPage.Main -> DownloaderMainPage(
                viewModel = viewModel,
                withPermission = withPermission,
                onPlayClick = { file ->
                    if (file.isVideo) {
                        if (!context.openVideo(file)) {
                            viewModel.showMessage(R.string.downloader_no_video_app)
                        }
                    } else onPlayTrack(Uri.parse(file.uri))
                },
                modifier = Modifier.fillMaxSize()
            )

            DownloaderPage.Settings -> DownloaderSettingsPage(
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize()
            )

            is DownloaderPage.Formats -> FormatsPage(
                info = page.info,
                onFormatClick = { formatId, type, title ->
                    withPermission { viewModel.downloadFormat(formatId, type, title) }
                },
                onBackClick = viewModel::back,
                modifier = Modifier.fillMaxSize()
            )

            is DownloaderPage.Playlist -> PlaylistItemsPage(
                info = page.info,
                onDownloadClick = { indices ->
                    withPermission { viewModel.downloadPlaylistItems(indices) }
                },
                onBackClick = viewModel::back,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Before Android 10 saving to shared storage requires a permission. Since Android 13 showing the
 * progress in a notification does, but downloads work without it.
 */
@Composable
private fun rememberDownloadPermission(onDenied: () -> Unit): (action: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permission = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> Manifest.permission.WRITE_EXTERNAL_STORAGE
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Manifest.permission.POST_NOTIFICATIONS
        else -> null
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted || permission != Manifest.permission.WRITE_EXTERNAL_STORAGE) {
            pendingAction?.invoke()
        } else onDenied()
        pendingAction = null
    }

    return { action ->
        val isGranted = permission == null || ContextCompat.checkSelfPermission(
            context, permission
        ) == PackageManager.PERMISSION_GRANTED

        if (isGranted) action() else {
            pendingAction = action
            launcher.launch(permission!!)
        }
    }
}

private fun Context.openVideo(file: SavedFile): Boolean = try {
    startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(file.uri), "video/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
    true
} catch (e: ActivityNotFoundException) {
    false
}
