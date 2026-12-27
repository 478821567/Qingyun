package com.myhongguo.android

import androidx.lifecycle.Lifecycle
import androidx.media3.exoplayer.ExoPlayer

/**
 * 释放播放器时需要回写的状态与清理动作。
 * 抽成回调是为了完全保留原 releasePlayer 的时序：先让回调失效，再存进度，最后释放媒体槽。
 */
internal class PlaybackReleaseHooks(
    val slots: PlaybackSlots,
    val model: HongguoViewModel,
    val lifecycle: Lifecycle,
    val onPlayIntent: (Boolean) -> Unit,
    val onProgressSaved: (requestId: Long, positionMs: Long) -> Unit,
    val onUiReset: (positionMs: Long) -> Unit,
    val onDetachListeners: (ExoPlayer) -> Unit,
    val onReturnToFeed: (ExoPlayer, ActiveMediaSlot) -> ImmersivePlaybackMedia?,
)
