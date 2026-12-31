package com.dn0ne.player.findmusic.presentation

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.dn0ne.player.findmusic.domain.OnlineTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PreviewState(
    val trackKey: String? = null,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val hasFailed: Boolean = false
)

/** Streams a track before it's downloaded, apart from the main player and its queue. */
class PreviewPlayer(private val context: Context) {
    private var player: ExoPlayer? = null

    private val _state = MutableStateFlow(PreviewState())
    val state = _state.asStateFlow()

    fun toggle(track: OnlineTrack) {
        val previewUrl = track.previewUrl ?: return
        val player = player ?: createPlayer().also { player = it }

        if (_state.value.trackKey == track.key && !_state.value.hasFailed) {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
                player.play()
            } else {
                player.playWhenReady = !player.playWhenReady
            }
            return
        }

        _state.value = PreviewState(trackKey = track.key, isLoading = true)
        player.setMediaItem(MediaItem.fromUri(previewUrl))
        player.prepare()
        player.play()
    }

    fun pause() {
        player?.pause()
    }

    fun release() {
        player?.release()
        player = null
        _state.value = PreviewState()
    }

    private fun createPlayer() = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _state.update { it.copy(isLoading = playbackState == Player.STATE_BUFFERING) }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _state.update {
                        it.copy(isLoading = false, isPlaying = false, hasFailed = true)
                    }
                }
            })
        }
}
