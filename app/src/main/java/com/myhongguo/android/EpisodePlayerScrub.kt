package com.myhongguo.android

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** Seek callbacks produced by [rememberEpisodeScrubHandles]. */
internal class EpisodeScrubHandles(
    val onSeekChanged: (Float) -> Unit,
    val onSeekFinished: () -> Unit,
)

/**
 * Inputs required to translate seek bar gestures into player seeks and progress persistence.
 *
 * Media3 coalesces rapid seeks and suppresses audio during scrubbing without changing
 * playWhenReady, so the lifecycle observer also has to release the suppression when the
 * slider goes away (rotation, PiP, new episode).
 */
internal class EpisodeScrubInput(
    val player: ExoPlayer?,
    val duration: Long,
    val activeVideo: PreparedVideo?,
    val playback: VideoPlaybackUi,
    val model: HongguoViewModel,
    val landscape: Boolean,
    val seeking: MutableState<Boolean>,
    val seekFraction: MutableState<Float?>,
)

@OptIn(UnstableApi::class)
@Composable
internal fun rememberEpisodeScrubHandles(input: EpisodeScrubInput): EpisodeScrubHandles {
    val player = input.player
    val duration = input.duration
    val activeVideo = input.activeVideo
    val playback = input.playback
    val seeking = input.seeking
    val seekFraction = input.seekFraction
    val model = input.model
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, activeVideo?.requestId, input.landscape, lifecycle) {
        fun cancelScrub() {
            if (player != null && !player.isReleased && player.isScrubbingModeEnabled) {
                player.setScrubbingModeEnabled(false)
                seeking.value = false
                seekFraction.value = null
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) cancelScrub()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            cancelScrub()
        }
    }
    val onSeekChanged: (Float) -> Unit = { value ->
        if (player != null && activeVideo != null && playback.matchesRequest(activeVideo.requestId)) {
            seeking.value = true
            seekFraction.value = value
            if (!player.isScrubbingModeEnabled) player.setScrubbingModeEnabled(true)
            // Let the end-of-episode action run only on release, never during a drag past the end.
            player.seekTo((value * duration).toLong().coerceIn(0L, (duration - 1).coerceAtLeast(0)))
        }
    }
    val onSeekFinished: () -> Unit = {
        val value = seekFraction.value
        if (player != null && !player.isReleased && player.isScrubbingModeEnabled) {
            player.setScrubbingModeEnabled(false)
            val seekable = activeVideo != null && value != null && duration > 0
            if (seekable && playback.matchesRequest(activeVideo!!.requestId)) {
                val target = (value!! * duration).toLong().coerceIn(0, duration)
                player.seekTo(target)
                model.savePosition(activeVideo.episodeId, target, activeVideo.requestId, duration)
            }
        }
        seeking.value = false
        seekFraction.value = null
    }
    return EpisodeScrubHandles(onSeekChanged, onSeekFinished)
}
