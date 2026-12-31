package com.dn0ne.player.downloader.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dn0ne.player.R
import com.dn0ne.player.app.presentation.components.settings.SettingSwitch
import com.dn0ne.player.app.presentation.components.topbar.ColumnWithCollapsibleTopBar
import com.dn0ne.player.downloader.domain.AudioFormat
import com.dn0ne.player.downloader.domain.AudioQuality
import com.dn0ne.player.downloader.domain.VideoQuality
import com.dn0ne.player.downloader.presentation.components.DownloaderTextField
import com.dn0ne.player.downloader.presentation.components.DownloaderTopBar
import com.dn0ne.player.downloader.presentation.components.OptionChips

@Composable
fun DownloaderSettingsPage(
    viewModel: DownloaderViewModel,
    modifier: Modifier = Modifier
) {
    val config by viewModel.config.collectAsState()
    val options = config.defaultOptions
    val version by viewModel.version.collectAsState()
    val isUpdating by viewModel.isUpdating.collectAsState()
    var collapseFraction by remember { mutableFloatStateOf(0f) }
    val cookiesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importCookies) }

    ColumnWithCollapsibleTopBar(
        topBarContent = {
            DownloaderTopBar(
                title = stringResource(R.string.settings),
                collapseFraction = collapseFraction,
                onBackClick = viewModel::back
            )
        },
        collapseFraction = { collapseFraction = it },
        contentPadding = PaddingValues(horizontal = 28.dp),
        contentVerticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.safeDrawingPadding()
    ) {
        OptionChips(
            title = stringResource(R.string.downloader_audio_format),
            supportingText = stringResource(R.string.downloader_audio_format_explain),
            options = AudioFormat.entries,
            selected = options.audioFormat,
            label = {
                if (it == AudioFormat.Best) {
                    stringResource(R.string.downloader_best)
                } else it.name.uppercase()
            },
            onSelect = { format -> viewModel.changeOptions { it.copy(audioFormat = format) } }
        )
        OptionChips(
            title = stringResource(R.string.downloader_audio_quality),
            options = AudioQuality.entries,
            selected = options.audioQuality,
            label = { quality ->
                quality.bitrate?.let { stringResource(R.string.downloader_kbps, it) }
                    ?: stringResource(R.string.downloader_best)
            },
            onSelect = { quality -> viewModel.changeOptions { it.copy(audioQuality = quality) } }
        )
        OptionChips(
            title = stringResource(R.string.downloader_video_quality),
            options = VideoQuality.entries,
            selected = options.videoQuality,
            label = { quality ->
                quality.height?.let { "${it}p" } ?: stringResource(R.string.downloader_best)
            },
            onSelect = { quality -> viewModel.changeOptions { it.copy(videoQuality = quality) } }
        )

        SettingSwitch(
            title = stringResource(R.string.downloader_embed_metadata),
            supportingText = stringResource(R.string.downloader_embed_metadata_explain),
            icon = Icons.Rounded.Album,
            isChecked = options.embedMetadata,
            onCheckedChange = { value -> viewModel.changeOptions { it.copy(embedMetadata = value) } }
        )
        SettingSwitch(
            title = stringResource(R.string.downloader_crop_artwork),
            supportingText = stringResource(R.string.downloader_crop_artwork_explain),
            icon = Icons.Rounded.Crop,
            isChecked = options.cropArtwork,
            onCheckedChange = { value -> viewModel.changeOptions { it.copy(cropArtwork = value) } }
        )
        SettingSwitch(
            title = stringResource(R.string.downloader_split_chapters),
            supportingText = stringResource(R.string.downloader_split_chapters_explain),
            icon = Icons.Rounded.ContentCut,
            isChecked = options.splitByChapters,
            onCheckedChange = { value ->
                viewModel.changeOptions { it.copy(splitByChapters = value) }
            }
        )
        SettingSwitch(
            title = stringResource(R.string.downloader_skip_non_music),
            supportingText = stringResource(R.string.downloader_skip_non_music_explain),
            icon = Icons.Rounded.SkipNext,
            isChecked = options.skipNonMusic,
            onCheckedChange = { value -> viewModel.changeOptions { it.copy(skipNonMusic = value) } }
        )

        SettingSwitch(
            title = stringResource(R.string.downloader_unmetered_only),
            supportingText = stringResource(R.string.downloader_unmetered_only_explain),
            icon = Icons.Rounded.Wifi,
            isChecked = config.unmeteredOnly,
            onCheckedChange = { value -> viewModel.changeConfig { it.copy(unmeteredOnly = value) } }
        )
        SettingSwitch(
            title = stringResource(R.string.downloader_ipv4),
            supportingText = stringResource(R.string.downloader_ipv4_explain),
            icon = Icons.Rounded.Lan,
            isChecked = config.forceIpv4,
            onCheckedChange = { value -> viewModel.changeConfig { it.copy(forceIpv4 = value) } }
        )
        OptionChips(
            title = stringResource(R.string.downloader_connections),
            options = listOf(1, 2, 4, 8, 16),
            selected = config.concurrentFragments,
            label = { it.toString() },
            onSelect = { count -> viewModel.changeConfig { it.copy(concurrentFragments = count) } }
        )
        LabeledTextField(
            title = stringResource(R.string.downloader_rate_limit),
            value = config.rateLimit.takeIf { it > 0 }?.toString().orEmpty(),
            onValueChange = { value ->
                val limit = value.filter { it.isDigit() }.take(6).toIntOrNull() ?: 0
                viewModel.changeConfig { it.copy(rateLimit = limit) }
            },
            placeholder = stringResource(R.string.downloader_no_limit),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        LabeledTextField(
            title = stringResource(R.string.downloader_proxy),
            value = config.proxy,
            onValueChange = { value -> viewModel.changeConfig { it.copy(proxy = value) } },
            placeholder = "socks5://127.0.0.1:1080",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )

        SettingSwitch(
            title = stringResource(R.string.downloader_cookies),
            supportingText = stringResource(R.string.downloader_cookies_explain),
            icon = Icons.Rounded.Cookie,
            isChecked = config.useCookies,
            onCheckedChange = { value -> viewModel.changeConfig { it.copy(useCookies = value) } }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { cookiesPicker.launch(arrayOf("*/*")) }) {
                Text(text = stringResource(R.string.downloader_cookies_import))
            }
            TextButton(onClick = viewModel::deleteCookies) {
                Text(text = stringResource(R.string.downloader_cookies_delete))
            }
        }
        LabeledTextField(
            title = stringResource(R.string.downloader_extra_arguments),
            value = config.extraArguments,
            onValueChange = { value -> viewModel.changeConfig { it.copy(extraArguments = value) } },
            placeholder = "--geo-bypass",
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
        )

        SettingSwitch(
            title = stringResource(R.string.downloader_auto_update),
            supportingText = stringResource(R.string.downloader_auto_update_explain),
            icon = Icons.Rounded.Update,
            isChecked = config.autoUpdate,
            onCheckedChange = { value -> viewModel.changeConfig { it.copy(autoUpdate = value) } }
        )
        SettingSwitch(
            title = stringResource(R.string.downloader_nightly),
            supportingText = stringResource(R.string.downloader_nightly_explain),
            icon = Icons.Rounded.NightsStay,
            isChecked = config.useNightlyBuilds,
            onCheckedChange = { value ->
                viewModel.changeConfig { it.copy(useNightlyBuilds = value) }
            }
        )
        Column {
            Text(
                text = version?.let { stringResource(R.string.downloader_version, it) }
                    ?: stringResource(R.string.downloader_version_packaged),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(onClick = viewModel::updateYtDlp, enabled = !isUpdating) {
                Text(text = stringResource(R.string.downloader_update_now))
            }
        }
    }
}

@Composable
private fun LabeledTextField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardOptions: KeyboardOptions
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        DownloaderTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            keyboardOptions = keyboardOptions,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
