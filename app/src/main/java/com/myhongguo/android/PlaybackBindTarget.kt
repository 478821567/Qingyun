package com.myhongguo.android

import androidx.media3.exoplayer.ExoPlayer

/**
 * 一次媒体绑定的输入参数：当前集、预加载槽位、进度与播放意图。
 * 打包成对象是为了避免超长参数列表，同时把位置与请求号的回写简化成两个回调。
 */
internal class PlaybackBindTarget(
    val active: ExoPlayer,
    val video: PreparedVideo?,
    val queuedNextVideo: PreparedVideo?,
    val positionMs: Long,
    val playWhenReady: Boolean,
    val autoPlayNext: Boolean,
    val speed: Float,
    val host: PlaybackHostScope,
    val savedRequestId: Long?,
    val lastPosition: Long,
)

/**
 * 把要播的这一集绑定到播放器实例上：沿用当前槽、接管已预加载的下一集，或重新申请媒体槽。
 * 与原先 rememberVideoPlayback 内的 bindMedia 逻辑一致，抽取只为控制单文件体积。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun bindPlaybackMedia(
    target: PlaybackBindTarget,
    onRequestIdSaved: (Long) -> Unit,
    onPositionSaved: (Long) -> Unit,
) {
    val active = target.active
    val video = target.video
    val queuedNextVideo = target.queuedNextVideo
    val positionMs = target.positionMs
    val playWhenReady = target.playWhenReady
    val autoPlayNext = target.autoPlayNext
    val speed = target.speed
    val context = target.host.context
    val slots = target.host.slots
    val slotOps = target.host.slotOps
    val model = target.host.model
        if (video == null) {
            if (slots.current == null) return
            slots.frameArmed.set(false)
            slots.frameTargetRequestId.set(-1L)
            val oldCurrent = slots.current
            val oldQueued = slots.queued
            if (oldCurrent != null) slotOps.saveCurrentSlotPosition(active)
            slots.current = null
            slots.queued = null
            slots.currentDurationMs = 0L
            slots.gestureHold = false
            active.stop()
            active.clearMediaItems()
            releaseMediaSlot(oldCurrent)
            releaseMediaSlot(oldQueued)
            slotOps.updateSnapshot(active)
            return
        }
        val currentSlot = slots.current
        val queuedSlot = slots.queued
        when {
            currentSlot?.video?.requestId == video.requestId -> {
                slotOps.syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                slotOps.updateSnapshot(active)
            }
            queuedSlot?.video?.requestId == video.requestId -> {
                // Manual swipe or picker chose the already-queued next episode: jump directly inside the playlist.
                if (currentSlot != null) slotOps.saveCurrentSlotPosition(active)
                val startPosition = if (target.savedRequestId == video.requestId) target.lastPosition else positionMs.coerceAtLeast(0)
                onRequestIdSaved(video.requestId)
                onPositionSaved(startPosition)
                slots.current = queuedSlot
                slots.queued = null
                slots.currentDurationMs = 0L
                slots.gestureHold = false
                slots.frameArmed.set(false)
                // 切到已排队的下一集：先把旧集从 playlist 摘掉、再定位，让一次切集只发生一次 timeline 变更。
                // 原先是“先 seekTo(1) 再 removeMediaItem(0)”，同一个播放器连吃两次播放列表变更，
                // 每次都会丢缓冲重新加载，于是白圈要转两次。
                if (active.mediaItemCount > 1) {
                    active.playWhenReady = false
                    active.removeMediaItem(0)
                    active.seekTo(0, startPosition)
                } else {
                    active.seekTo(0, startPosition)
                }
                active.setPlaybackSpeed(speed)
                active.playWhenReady = playWhenReady
                slotOps.armFirstFrame(active, video.requestId)
                releaseMediaSlot(currentSlot)
                slotOps.syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                slotOps.updateSnapshot(active)
            }
            else -> {
                if (currentSlot != null) slotOps.saveCurrentSlotPosition(active)
                val newSlot = try {
                    acquireMediaSlot(context, video) ?: return
                } catch (_: Exception) {
                    model.onPlaybackError(video.episodeId, video.requestId, false)
                    return
                }
                val startPosition = if (target.savedRequestId == video.requestId) target.lastPosition else positionMs.coerceAtLeast(0)
                onRequestIdSaved(video.requestId)
                onPositionSaved(startPosition)
                slots.current = newSlot
                slots.currentQuality = model.state.value.settings.playbackQuality
                slots.queued = null
                slots.currentDurationMs = 0L
                slots.gestureHold = false
                slots.frameArmed.set(false)
                active.setMediaSource(newSlot.handle.mediaSource, startPosition)
                active.setPlaybackSpeed(speed)
                active.prepare()
                active.playWhenReady = playWhenReady
                slotOps.armFirstFrame(active, video.requestId)
                releaseMediaSlot(currentSlot)
                releaseMediaSlot(queuedSlot)
                slotOps.syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                slotOps.updateSnapshot(active)
            }
        }
}
