package com.myhongguo.android

import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * 释放播放器：把当前进度强制存盘，然后释放媒体槽。
 * returnToFeed 命中原“退出播放回列表”的复用路径时，播放器实例不释放，交给列表继续持有。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun releasePlaybackMedia(
    active: ExoPlayer?,
    returnToFeed: Boolean,
    hooks: PlaybackReleaseHooks,
): ImmersivePlaybackMedia? {
    val slots = hooks.slots
    val model = hooks.model
    slots.frameArmed.set(false)
    slots.frameTargetRequestId.set(-1L)
    val oldCurrent = slots.current
    val oldQueued = slots.queued
    slots.current = null
    slots.queued = null
    slots.boundInBackground = false
    var releasedPosition = 0L
    if (active != null && oldCurrent != null) {
        val playIntent = active.playWhenReady || slots.gestureHold
        active.pause()
        hooks.onPlayIntent(playIntent)
        slots.gestureHold = false
        val ended = active.playbackState == Player.STATE_ENDED
        val position = if (ended) 0L else active.currentPosition.coerceAtLeast(0)
        releasedPosition = position
        hooks.onProgressSaved(oldCurrent.video.requestId, position)
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: slots.currentDurationMs
        model.savePosition(oldCurrent.video.episodeId, position, oldCurrent.video.requestId, duration,
            force = true, completed = ended)
    } else {
        slots.gestureHold = false
    }
    slots.currentDurationMs = 0L
    if (active != null) {
        model.reportPlayerPlaying(false)
        hooks.onDetachListeners(active)
        hooks.onUiReset(releasedPosition)
    }
    val sameSource = active != null && oldCurrent != null &&
        active.currentMediaItem?.mediaId == oldCurrent.sourceMediaId
    val reusable = active != null && oldCurrent != null && active.playerError == null &&
        sameSource && hooks.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    val settled = active != null &&
        (active.playbackState == Player.STATE_READY || active.playbackState == Player.STATE_ENDED)
    val canReturn = returnToFeed && reusable && settled
    if (canReturn && active != null && oldCurrent != null) {
        if (oldQueued != null && active.mediaItemCount > 1) active.removeMediaItem(1)
        releaseMediaSlot(oldQueued)
        active.setWakeMode(C.WAKE_MODE_NONE)
        return hooks.onReturnToFeed(active, oldCurrent)
    }
    if (active != null) model.immersivePlayback.detachSurface(active)
    // Wake blocked readers before ExoPlayer waits for its playback thread.
    runCatching { oldCurrent?.handle?.cancelActiveReads() }
    runCatching { oldQueued?.handle?.cancelActiveReads() }
    try {
        // 同上：销毁前先静音，避免满音量硬截断。
        active?.let { runCatching { it.volume = 0f } }
        // 销毁前收尾：关起播遮罩、解除“等待网络恢复”保护（否则断网退页后服务再也停不掉）。
        active?.let { closePlayerResources(it) }
        active?.release()
    } finally {
        releaseMediaSlot(oldCurrent)
        releaseMediaSlot(oldQueued)
    }
    return null
}
