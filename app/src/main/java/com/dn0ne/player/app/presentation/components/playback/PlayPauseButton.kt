package com.dn0ne.player.app.presentation.components.playback

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dn0ne.player.R

/** Filled button that is round while paused and squares off while playing. */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cornerPercent by animateIntAsState(
        targetValue = if (isPlaying) 32 else 50,
        label = "play-pause-shape"
    )
    FilledIconButton(
        onClick = if (isPlaying) onPauseClick else onPlayClick,
        shape = RoundedCornerShape(cornerPercent),
        modifier = modifier
    ) {
        Crossfade(targetState = isPlaying, label = "play-pause-icon") { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                modifier = Modifier.fillMaxSize(.5f)
            )
        }
    }
}
