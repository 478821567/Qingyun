// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.Context
import android.os.Handler
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * 播放器媒体槽位的装配与维护：首帧合成、进度快照、预加载下一集、后台重建视频轨。
 * 从 VideoPlayer.kt 的 rememberVideoPlayback 中拆出，播放器实例仍由调用方持有。
 */
internal class PlaybackSlotOps(
    private val context: Context,
    private val model: HongguoViewModel,
    private val lifecycle: Lifecycle,
    private val slots: PlaybackSlots,
    private val mainHandler: Handler,
    private val playerProvider: () -> ExoPlayer?,
) {
    var latestEnabled: State<Boolean> = mutableStateOf(true)
    var latestKeepAlive: State<Boolean> = mutableStateOf(false)
    var latestSpeed: State<Float> = mutableStateOf(1f)
    var latestWantedPlaying: State<Boolean> = mutableStateOf(true)
    var publishUi: (VideoPlaybackUi) -> Unit = {}
    var holdForGesture: (Boolean) -> Unit = {}
    var matchesRequest: (Long) -> Boolean = { false }

    fun isCurrent(active: ExoPlayer): Boolean =
        latestEnabled.value && playerProvider() === active &&
            (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || latestKeepAlive.value)

    /**
     * 前冲上限 = 本集剩余时长：所有网络都直接冲到本集末尾。
     * 时长未知（刚切集）时放开到上限，真实数据读完即停，短剧单集只有几 MB。
     */
    fun applyForwardCap(active: ExoPlayer, durationMs: Long) {
        val control = playerLoadControls[active] ?: return
        val remainingUs = if (durationMs > 0) {
            (durationMs - active.currentPosition).coerceAtLeast(0L) * 1000
        } else {
            DynamicLoadControl.CAP_FULL_EPISODE_US
        }
        control.setForwardCapUs(remainingUs)
    }

    fun updateSnapshot(active: ExoPlayer) {
        if (!isCurrent(active)) return
        val slot = slots.current
        if (slot == null) {
            publishUi(VideoPlaybackUi(player = active, playWhenReady = latestWantedPlaying.value,
                holdForGesture = holdForGesture, matchesRequest = matchesRequest))
            return
        }
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        if (duration > 0) slots.currentDurationMs = duration
        applyForwardCap(active, duration)
        publishUi(videoSnapshot(active, active.playWhenReady || slots.gestureHold, holdForGesture, matchesRequest))
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun armFirstFrame(active: ExoPlayer, requestId: Long) {
        slots.frameArmed.set(false)
        slots.frameTargetRequestId.set(requestId)
        active.createMessage { _, _ ->
            if (slots.frameTargetRequestId.get() == requestId) {
                slots.frameArmed.set(true)
            }
        }.setLooper(active.playbackLooper).send()
    }

    fun saveCurrentSlotPosition(active: ExoPlayer) {
        val current = slots.current ?: return
        val ended = active.playbackState == Player.STATE_ENDED
        val pos = if (ended) 0 else active.currentPosition.coerceAtLeast(0)
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: slots.currentDurationMs
        model.savePosition(current.video.episodeId, pos, current.video.requestId, duration, force = true, completed = ended)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun syncQueuedSlot(active: ExoPlayer, nextVideo: PreparedVideo?, allowAutoNext: Boolean) {
        val current = slots.current
        val desired = nextVideo?.takeIf { allowAutoNext && current != null && it.requestId != current.video.requestId }
        val existing = slots.queued
        if (desired == null) {
            if (existing != null) {
                if (active.mediaItemCount > 1) active.removeMediaItem(1)
                slots.queued = null
                releaseMediaSlot(existing)
            }
            return
        }
        if (existing?.video?.requestId == desired.requestId) return
        if (existing != null) {
            if (active.mediaItemCount > 1) active.removeMediaItem(1)
            slots.queued = null
            releaseMediaSlot(existing)
        }
        val acquired = runCatching { acquireMediaSlot(context, desired) }.getOrNull() ?: return
        slots.queued = acquired
        active.addMediaSource(acquired.handle.mediaSource)
    }

    /**
     * 丢掉已经预加载好的下一集槽位，让它在当前（前台的）轨道策略下重新准备。
     * 后台听剧时视频轨是禁用的，此时被预加载的下一集只有音轨，且切集时不会重新准备视频轨，
     * 表现就是“下一集只有声音没有画面，再下一集正常”。重建槽位是零成本的（还没开始播）。
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun refreshQueuedSlot(active: ExoPlayer) {
        val existing = slots.queued ?: return
        val desired = existing.video
        slots.queued = null
        if (active.mediaItemCount > 1) active.removeMediaItem(1)
        releaseMediaSlot(existing)
        val acquired = runCatching { acquireMediaSlot(context, desired) }.getOrNull() ?: return
        if (playerProvider() !== active) {
            releaseMediaSlot(acquired)
            return
        }
        slots.queued = acquired
        active.addMediaSource(acquired.handle.mediaSource)
    }

    /** 当前这集是在“禁视频轨”的后台状态下准备好的话，只能重建媒体源才能重新拉起视频轨。 */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun rebuildActiveMedia(active: ExoPlayer) {
        val current = slots.current ?: return
        val position = if (active.playbackState == Player.STATE_ENDED) 0L else active.currentPosition.coerceAtLeast(0)
        val playWhenReady = active.playWhenReady
        val replacement = runCatching { acquireMediaSlot(context, current.video) }.getOrNull() ?: return
        if (playerProvider() !== active) {
            releaseMediaSlot(replacement)
            return
        }
        val oldQueued = slots.queued
        slots.queued = null
        if (active.mediaItemCount > 1) active.removeMediaItem(1)
        releaseMediaSlot(oldQueued)
        slots.current = replacement
        slots.currentDurationMs = 0L
        slots.gestureHold = false
        slots.frameArmed.set(false)
        active.setMediaSource(replacement.handle.mediaSource, position)
        active.setPlaybackSpeed(latestSpeed.value)
        active.prepare()
        active.playWhenReady = playWhenReady
        armFirstFrame(active, current.video.requestId)
        releaseMediaSlot(current)
        updateSnapshot(active)
        val state = model.state.value
        syncQueuedSlot(active, state.queuedNextVideo, state.settings.autoPlayNext && !state.settings.sleepTimer.blocksAutoAdvance)
    }

    /** 兜底：该有画面却拿不到视频轨时重建一次媒体源，最多两次，避免死循环重建。 */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun ensureVideoRendering(active: ExoPlayer, attempt: Int = 0) {
        if (playerProvider() !== active || slots.current == null) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (active.playbackState == Player.STATE_IDLE) return
        if (active.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)) return
        // 片源本身只有音轨时不该重建，否则会白白打断播放。
        val hasVideoTrack = active.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
        if (!hasVideoTrack || active.videoSize.height > 0 || attempt >= 2) return
        rebuildActiveMedia(active)
        mainHandler.postDelayed({ ensureVideoRendering(active, attempt + 1) }, 1_500L)
    }
}
