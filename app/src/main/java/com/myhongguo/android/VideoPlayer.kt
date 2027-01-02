// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlin.math.abs

/**
 * 卡顿分级：3.5 秒先给用户一句反馈，8 秒原地自愈重连，10 秒（[STALL_RECOVERY_MS]）判死走退避重试。
 * 分级的目的是既不让用户干等，也不在真正只是起播慢的时候过早打断播放。
 */
private const val STALL_HINT_MS = 3_500L
private const val STALL_RECONNECT_MS = 8_000L

/** 看门狗查表间隔：比任何一级阈值都细，保证分级在 ±0.5 秒内触发。 */
private const val STALL_TICK_MS = 500L

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod") // TODO(P0): split media3 player assembly
internal fun rememberVideoPlayback(
    video: PreparedVideo?,
    initialPositionMs: Long,
    model: HongguoViewModel,
    enabled: Boolean = true,
    playbackSpeed: Float = 1f,
    initialPlayWhenReady: Boolean = true,
    queuedNextVideo: PreparedVideo? = null,
    autoPlayNext: Boolean = true,
    keepAliveInBackground: Boolean = false,
): VideoPlaybackUi {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val surfaceHosted = LocalImmersiveSurfaceHosted.current
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    val uiState = remember { mutableStateOf(VideoPlaybackUi(positionMs = initialPositionMs.coerceAtLeast(0))) }
    var ui by uiState
    val savedRequestIdState = remember { mutableStateOf<Long?>(null) }
    var savedRequestId by savedRequestIdState
    val lastPositionState = remember { mutableStateOf(initialPositionMs.coerceAtLeast(0)) }
    var lastPosition by lastPositionState
    var handledSleepPauseToken by remember(model) { mutableIntStateOf(model.state.value.settings.sleepTimerPauseToken) }
    var wantedPlaying by rememberSaveable(video?.requestId) { mutableStateOf(initialPlayWhenReady) }
    val latestWantedPlaying = rememberUpdatedState(wantedPlaying)
    val updateWantedPlaying = rememberUpdatedState<(Boolean) -> Unit> { wantedPlaying = it }
    val latestSpeed = rememberUpdatedState(playbackSpeed)
    val latestEnabled = rememberUpdatedState(enabled)
    val latestKeepAlive = rememberUpdatedState(keepAliveInBackground)
    val slots = remember { PlaybackSlots() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val matchesRequest: (Long) -> Boolean = remember { { requestId ->
        val slot = slots.current
        slot != null && slot.video.requestId == requestId && player?.currentMediaItem?.mediaId == slot.sourceMediaId
    } }

    val holdForGesture: (Boolean) -> Unit = remember { { hold ->
        val active = player
        if (active != null && slots.current != null) {
            if (hold) {
                if (!slots.gestureHold && active.playWhenReady && active.playbackState != Player.STATE_ENDED) {
                    slots.gestureHold = true
                    active.pause()
                }
            } else if (slots.gestureHold) {
                active.play()
                slots.gestureHold = false
            }
        } else slots.gestureHold = false
    } }

    val slotOps = remember(lifecycle) {
        PlaybackSlotOps(context, model, lifecycle, slots, mainHandler) { player }
    }
    slotOps.latestEnabled = latestEnabled
    slotOps.latestKeepAlive = latestKeepAlive
    slotOps.latestSpeed = latestSpeed
    slotOps.latestWantedPlaying = latestWantedPlaying
    slotOps.publishUi = { ui = it }
    slotOps.holdForGesture = holdForGesture
    slotOps.matchesRequest = matchesRequest

    DisposableEffect(lifecycle, enabled) {
        var frameListener: VideoFrameMetadataListener? = null
        var playerListener: Player.Listener? = null

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        fun releasePlayer(returnToFeed: Boolean = false): ImmersivePlaybackMedia? {
            val active = player
            player = null // Invalidate callbacks before cancellation/release, including queued callbacks.
            return releasePlaybackMedia(
                active = active,
                returnToFeed = returnToFeed,
                hooks = PlaybackReleaseHooks(
                    slots = slots,
                    model = model,
                    lifecycle = lifecycle,
                    onPlayIntent = { updateWantedPlaying.value(it) },
                    onProgressSaved = { requestId, position ->
                        savedRequestId = requestId
                        lastPosition = position
                    },
                    onUiReset = {
                        ui = ui.copy(player = null, isPlaying = false, isBuffering = false, positionMs = lastPosition)
                    },
                    onDetachListeners = { target ->
                        frameListener?.let { target.clearVideoFrameMetadataListener(it) }
                        playerListener?.let { target.removeListener(it) }
                        frameListener = null
                        playerListener = null
                    },
                    onReturnToFeed = { target, current ->
                        ImmersivePlaybackMedia(target, current, slots.currentQuality, playerLoadControls[target])
                    },
                ),
            )
        }

        // 断网、耳机拔掉这类“外部条件下线”造成的停播：记住当时的进度与播放意图，条件恢复后自动续上。
        var recoverPositionMs = 0L
        var recoverPlayWhenReady = false
        var recoverAttempt = 0
        var recoverStartedAtMs = 0L
        var networkRecoveryScheduled = false
        var bufferingSinceMs = 0L
        var pausedByNoisy = false
        // 重试与看门狗都只保留一个在排程里：断网时不再同时挂着一堆回调等着被唤醒。
        var recoveryTick: Runnable? = null
        var stallWatchdog: Runnable? = null

        fun cancelStallWatchdog() {
            stallWatchdog?.let { mainHandler.removeCallbacks(it) }
            stallWatchdog = null
        }

        fun resetRecoveryBudget() {
            recoverAttempt = 0
            recoverStartedAtMs = 0L
        }

        fun retryDelayFor(attempt: Int): Long =
            (NETWORK_RETRY_DELAY_MS shl attempt.coerceIn(0, 3)).coerceAtMost(NETWORK_RETRY_MAX_DELAY_MS)

        /**
         * 网络错误或缓冲真卡死时的原地重连：按 3/6/12/24 秒退避，最多 [NETWORK_RETRY_LIMIT] 次、
         * 且只在 [NETWORK_RETRY_WINDOW_MS] 窗口内有效。超限就停手，交给系统网络恢复广播立刻续播，
         * 长时间断网时不再每隔几秒 seek+prepare 一次，省掉后台持续唤醒。
         */
        fun scheduleNetworkRecovery(active: ExoPlayer) {
            if (networkRecoveryScheduled) return
            val now = SystemClock.elapsedRealtime()
            if (recoverStartedAtMs == 0L) recoverStartedAtMs = now
            if (recoverAttempt >= NETWORK_RETRY_LIMIT || now - recoverStartedAtMs > NETWORK_RETRY_WINDOW_MS) return
            val delayMs = retryDelayFor(recoverAttempt)
            recoverAttempt++
            networkRecoveryScheduled = true
            val tick = object : Runnable {
                override fun run() {
                    networkRecoveryScheduled = false
                    recoveryTick = null
                    if (player !== active || !slotOps.isCurrent(active)) return
                    // 只有「报错」或「缓冲真卡住」才继续重试；正常起播慢不要反复 seek 打断它。
                    val stalled = active.playbackState == Player.STATE_BUFFERING && bufferingSinceMs > 0 &&
                        SystemClock.elapsedRealtime() - bufferingSinceMs >= STALL_RECOVERY_MS
                    if (active.playerError == null && active.playbackState != Player.STATE_IDLE && !stalled) {
                        bufferingSinceMs = 0L
                        resetRecoveryBudget()
                        return
                    }
                    val position = recoverPositionMs
                    val keep = recoverPlayWhenReady
                    if (position > 0) runCatching { active.seekTo(active.currentMediaItemIndex.coerceAtLeast(0), position) }
                    runCatching { active.prepare() }
                    active.playWhenReady = keep
                    scheduleNetworkRecovery(active)
                }
            }
            recoveryTick = tick
            mainHandler.postDelayed(tick, delayMs)
        }

        /**
         * 网络回来时立刻重试一次，比等重试计时器更快恢复。
         * [force] 给换网用：数据通路已经换了，旧连接上的请求全部作废，必须原地重连，不能等它自己报错。
         */
        fun recoverAfterNetwork(force: Boolean = false) {
            val active = player ?: return
            if (!slotOps.isCurrent(active)) return
            val stalledBuffering = active.playbackState == Player.STATE_BUFFERING && bufferingSinceMs > 0 &&
                SystemClock.elapsedRealtime() - bufferingSinceMs >= STALL_RECOVERY_MS
            if (!force && active.playerError == null && active.playbackState != Player.STATE_IDLE && !stalledBuffering) return
            if (active.playbackState == Player.STATE_ENDED) return
            if (force) {
                val here = active.currentPosition.coerceAtLeast(0)
                if (here > 0) recoverPositionMs = here
                recoverPlayWhenReady = active.playWhenReady
            } else if (stalledBuffering && active.playerError == null) {
                val here = active.currentPosition.coerceAtLeast(0)
                if (here > 0) recoverPositionMs = here
                if (recoverPlayWhenReady == false) recoverPlayWhenReady = active.playWhenReady
            }
            val position = recoverPositionMs
            val keep = recoverPlayWhenReady
            resetRecoveryBudget()
            if (position > 0) runCatching { active.seekTo(active.currentMediaItemIndex.coerceAtLeast(0), position) }
            runCatching { active.prepare() }
            active.playWhenReady = keep
            suspendPreloadFor(active)
            slotOps.updateSnapshot(active)
        }

        /**
         * 换网（WLAN 与移动数据互换）后原地重连：旧连接上的读取已经废了，
         * 等它自己抛错要几十秒，这里直接记进度重新 prepare，播放位置不动。
         */
        fun onNetworkSwitched() {
            val active = player ?: return
            if (!slotOps.isCurrent(active)) return
            if (active.playbackState == Player.STATE_IDLE || active.playbackState == Player.STATE_ENDED) return
            slots.current?.let {
                model.onPlaybackStatus(it.video.episodeId, it.video.requestId, "网络已切换，正在重连")
            }
            BackgroundPlaybackService.onNetworkWaiting(true)
            recoverAfterNetwork(force = true)
        }

        /**
         * 前冲数据听完又断网时，ExoPlayer 会一直挂在缓冲上等流，不会报错重试。
         * 这里按 [STALL_HINT_MS] / [STALL_RECONNECT_MS] / [STALL_RECOVERY_MS] 三级处理：
         * 先给一句话反馈，再原地重连一次自愈，最后才判死走退避重试。
         * 只挂一个看门狗，缓冲反复抖动也不会越堆越多。
         */
        fun armStallWatchdog(active: ExoPlayer) {
            if (bufferingSinceMs == 0L) bufferingSinceMs = SystemClock.elapsedRealtime()
            cancelStallWatchdog()
            var hintShown = false
            var reconnected = false
            val tick = object : Runnable {
                override fun run() {
                    stallWatchdog = null
                    if (player !== active || !slotOps.isCurrent(active)) return
                    if (active.playbackState != Player.STATE_BUFFERING) return
                    val stalledMs = SystemClock.elapsedRealtime() - bufferingSinceMs
                    if (!hintShown && stalledMs >= STALL_HINT_MS) {
                        hintShown = true
                        PlaybackDiag.record("缓冲提示 已连续缓冲" + stalledMs + "ms")
                        slots.current?.let {
                            model.onPlaybackStatus(it.video.episodeId, it.video.requestId, "缓冲中，正在重新连接")
                        }
                    }
                    if (!reconnected && stalledMs >= STALL_RECONNECT_MS) {
                        reconnected = true
                        val here = active.currentPosition.coerceAtLeast(0)
                        PlaybackDiag.record("缓冲自愈重连 已连续缓冲" + stalledMs + "ms pos=" + here)
                        if (here > 0) recoverPositionMs = here
                        recoverPlayWhenReady = active.playWhenReady
                        runCatching { active.seekTo(active.currentMediaItemIndex.coerceAtLeast(0), here) }
                        runCatching { active.prepare() }
                        active.playWhenReady = recoverPlayWhenReady
                    }
                    if (stalledMs < STALL_RECOVERY_MS) {
                        stallWatchdog = this
                        mainHandler.postDelayed(this, STALL_TICK_MS)
                        return
                    }
                    val here = active.currentPosition.coerceAtLeast(0)
                    if (here > 0) recoverPositionMs = here
                    recoverPlayWhenReady = active.playWhenReady
                    PlaybackDiag.record("缓冲判死 已连续缓冲" + stalledMs + "ms pos=" + here)
                    slots.current?.let {
                        model.onPlaybackStatus(it.video.episodeId, it.video.requestId, "网络中断，等待恢复")
                    }
                    scheduleNetworkRecovery(active)
                }
            }
            stallWatchdog = tick
            mainHandler.postDelayed(tick, STALL_TICK_MS)
        }

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        @Suppress("LongMethod", "CyclomaticComplexMethod") // TODO(P0): split media3 player assembly
        fun createPlayer() {
            if (!enabled || player != null) return
            var created: ExoPlayer? = null
            try {
                val quality = model.state.value.settings.playbackQuality
                val transferred = video?.let { model.immersivePlayback.takeForPlayer(it, quality) }
                // 起播缓冲 350ms 就开画（与线上版本一致，秒开不变）。
                // 前向缓冲 90s：实测 720P 约 0.11MB/s、单集约 60s（≈7MB），
                // 90s（≈10MB）已经够“本集整集拉完 + 下一集开头”，再往上只是白占内存。
                // 拉完后剩余额度会自动继续缓冲“已排队的下一集”开头几秒，
                // 于是本集不会播到一半断流，手动/自动切下一集也有内容直接出画面。
                // 仍留 8s 回看缓冲，回退不用重新拉流。
                val active = transferred?.player ?: createVideoPlayer(
                    context,
                    DynamicLoadControl(
                        minBufferMs = 5_000,
                        playBufferMs = 350,
                        bufferForPlaybackAfterRebufferMs = 350,
                        targetBufferBytes = PlaybackTuning.playerTargetBufferBytes(context),
                    ),
                )
                created = active
                // 前台界面（含主界面预览）接管播放器时必须出画面：
                // 清掉后台听剧遗留的“仅音频”禁轨状态，否则就是有声音没有画面。
                applyAudioOnlyMode(active, audioOnly = false)
                // 起播头 3 秒先不预读下一集，把链路让给首包。
                suspendPreloadFor(active)
                if (transferred != null) {
                    val slot = transferred.slot
                    slots.current = ActiveMediaSlot(video, slot.handle, slot.pinnedPath, slot.sourceMediaId)
                    slots.currentQuality = quality
                    // 试播播放器被接管：画面不动，前冲档位立刻切到「本集末尾」。
                    transferred.loadControl?.setForwardCapUs(DynamicLoadControl.CAP_FULL_EPISODE_US)
                    slotOps.applyForwardCap(active, active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L)
                }
                applyPreloadBudget(active, audioOnly = false)
                val listener = VideoFrameMetadataListener { _, _, _, _ ->
                    if (slots.frameArmed.compareAndSet(true, false)) {
                        val targetRequestId = slots.frameTargetRequestId.get()
                        mainHandler.post {
                            if (!slotOps.isCurrent(active)) return@post
                            val slot = slots.current ?: return@post
                            if (slot.video.requestId == targetRequestId) {
                                model.onFirstFrame(slot.video.episodeId, slot.video.requestId)
                            }
                        }
                    }
                }
                frameListener = listener
                active.setVideoFrameMetadataListener(listener)
                val events = object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (!slotOps.isCurrent(active)) return
                        val mediaId = mediaItem?.mediaId ?: return
                        val queued = slots.queued
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                            queued != null && mediaId == queued.sourceMediaId) {
                            val oldSlot = slots.current
                            val oldDuration = slots.currentDurationMs
                            slots.current = queued
                            slots.queued = null
                            slots.currentDurationMs = 0L
                            savedRequestId = queued.video.requestId
                            lastPosition = 0L
                            if (active.currentMediaItemIndex > 0) active.removeMediaItem(0)
                            releaseMediaSlot(oldSlot)
                            if (oldSlot != null) {
                                model.onSeamlessNextEpisode(
                                    oldEpisodeId = oldSlot.video.episodeId,
                                    oldRequestId = oldSlot.video.requestId,
                                    oldDurationMs = oldDuration,
                                    nextEpisodeId = queued.video.episodeId,
                                    nextRequestId = queued.video.requestId,
                                )
                            }
                            slotOps.updateSnapshot(active)
                        }
                    }

                    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                        // Publish seeks immediately so releasing the thumb never restores an old snapshot.
                        if (slotOps.isCurrent(active)) slotOps.updateSnapshot(active)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (!slotOps.isCurrent(active)) return
                        val slot = slots.current ?: return
                        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
                        if (duration > 0) slots.currentDurationMs = duration
                        slotOps.updateSnapshot(active)
                        when (playbackState) {
                            Player.STATE_IDLE -> Unit
                            Player.STATE_BUFFERING -> {
                                armStallWatchdog(active)
                                model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId, "正在缓冲")
                            }
                            Player.STATE_READY -> {
                                bufferingSinceMs = 0L
                                cancelStallWatchdog()
                                // 出画即视为网络已恢复：解除后台服务的“等待网络恢复”保护。
                                BackgroundPlaybackService.onNetworkWaiting(false)
                                model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId, if (active.isPlaying) "正在播放" else "已暂停")
                            }
                            Player.STATE_ENDED -> model.onPlaybackEnded(slot.video.episodeId, slot.video.requestId,
                                if (duration > 0) duration else slots.currentDurationMs)
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (!slotOps.isCurrent(active)) return
                        model.reportPlayerPlaying(isPlaying)
                        val slot = slots.current ?: return
                        slotOps.updateSnapshot(active)
                        if (slots.gestureHold) return
                        if (!isPlaying && active.playbackState != Player.STATE_ENDED)
                            model.savePosition(slot.video.episodeId, active.currentPosition, slot.video.requestId,
                                active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: slots.currentDurationMs, force = true)
                        if (active.playbackState == Player.STATE_READY) model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId,
                            if (isPlaying) "正在播放" else "已暂停")
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!slotOps.isCurrent(active)) return
                        val slot = slots.current ?: return
                        if (slots.gestureHold) { slotOps.updateSnapshot(active); return }
                        updateWantedPlaying.value(playWhenReady)
                        slotOps.updateSnapshot(active)
                        model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId,
                            if (!playWhenReady) "已暂停" else if (active.playbackState == Player.STATE_READY) "正在播放" else "正在缓冲")
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (!slotOps.isCurrent(active)) return
                        val current = slots.current ?: return
                        val queued = slots.queued
                        if (isNetworkPlaybackError(error.errorCode)) {
                            if (queued != null && active.currentMediaItemIndex == 0 &&
                                active.currentMediaItem?.mediaId == current.sourceMediaId &&
                                queued.handle.failed && !current.handle.failed) {
                                // 只是下一集预载碰上断网，当前集数据还够：丢掉预载，别打断本集。
                                if (active.mediaItemCount > 1) runCatching { active.removeMediaItem(1) }
                                slots.queued = null
                                releaseMediaSlot(queued)
                                model.onQueuedNextFailed(queued.video.requestId)
                                return
                            }
                            // 当前集断流（例如走出 WiFi 覆盖）：原地等网络，恢复后自动接着播，不停在原地。
                            val here = active.currentPosition.coerceAtLeast(0)
                            if (here > 0) recoverPositionMs = here
                            recoverPlayWhenReady = true
                            model.onPlaybackStatus(current.video.episodeId, current.video.requestId, "网络中断，等待恢复")
                            // 断网期间不停止前台服务：通知留在通知栏，网络回来原地续播。
                            BackgroundPlaybackService.onNetworkWaiting(true)
                            slotOps.updateSnapshot(active)
                            scheduleNetworkRecovery(active)
                            return
                        }
                        // Isolate background preload failures on item 1 so the playing episode never aborts early.
                        if (queued != null && active.currentMediaItemIndex == 0 &&
                            active.currentMediaItem?.mediaId == current.sourceMediaId &&
                            queued.handle.failed && !current.handle.failed) {
                            val resumeAt = active.currentPosition.coerceAtLeast(0)
                            val keepPlaying = active.playWhenReady
                            if (active.mediaItemCount > 1) active.removeMediaItem(1)
                            slots.queued = null
                            releaseMediaSlot(queued)
                            model.onQueuedNextFailed(queued.video.requestId)
                            active.seekTo(0, resumeAt)
                            active.prepare()
                            active.playWhenReady = keepPlaying
                            slotOps.updateSnapshot(active)
                            return
                        }
                        slotOps.updateSnapshot(active)
                        model.onPlaybackError(current.video.episodeId, current.video.requestId, error.errorCode in 4000..4999)
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (slotOps.isCurrent(active)) slotOps.updateSnapshot(active)
                    }

                    override fun onRenderedFirstFrame() {
                        if (!slotOps.isCurrent(active)) return
                        val slot = slots.current ?: return
                        slots.frameArmed.set(false)
                        model.immersivePlayback.surfaceFrameRendered(active)
                        model.onFirstFrame(slot.video.episodeId, slot.video.requestId)
                    }
                }
                playerListener = events
                active.addListener(events)
                active.setPlaybackSpeed(latestSpeed.value)
                player = active
                val detailId = model.state.value.series.detail?.id
                if (surfaceHosted && detailId != null && model.immersivePlayback.isSurfaceRoute(detailId)) {
                    model.immersivePlayback.attachSurface(active, detailId)
                }
                if (transferred != null) {
                    val start = initialPositionMs.coerceAtLeast(0)
                    if (abs(active.currentPosition - start) > 250L || active.playbackState == Player.STATE_ENDED) {
                        active.seekTo(start)
                    }
                    savedRequestId = video.requestId
                    lastPosition = active.currentPosition
                    slotOps.armFirstFrame(active, video.requestId)
                    active.playWhenReady = latestWantedPlaying.value
                }
                slotOps.updateSnapshot(active)
            } catch (_: Exception) {
                player = null
                frameListener = null
                playerListener = null
                runCatching { slots.current?.handle?.cancelActiveReads() }
                created?.let(model.immersivePlayback::detachSurface)
                created?.let { runCatching { it.volume = 0f } }
                created?.release()
                releaseMediaSlot(slots.current)
                slots.current = null
                ui = ui.copy(player = null, isPlaying = false, isBuffering = false)
                video?.let { model.onPlaybackError(it.episodeId, it.requestId, false) }
            }
        }

        // 网络恢复、耳机重新连上时自动续播：系统只会帮你暂停，从不帮你恢复。
        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
                val active = player ?: return
                if (!slotOps.isCurrent(active) || !active.playWhenReady) return
                pausedByNoisy = true
                recoverPositionMs = active.currentPosition.coerceAtLeast(0)
                recoverPlayWhenReady = true
                active.pause()
            }
        }
        val audioDeviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (!pausedByNoisy) return
                if (addedDevices.orEmpty().none { it.isSink && it.isPlaybackOutput() }) return
                pausedByNoisy = false
                val active = player ?: return
                if (!slotOps.isCurrent(active)) return
                active.playWhenReady = recoverPlayWhenReady
            }
        }
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            private var lastNetwork: Network? = null

            override fun onAvailable(network: Network) {
                val switched = lastNetwork != null && lastNetwork != network
                lastNetwork = network
                mainHandler.post { if (switched) onNetworkSwitched() else recoverAfterNetwork() }
            }

            override fun onLost(network: Network) {
                if (lastNetwork == network) lastNetwork = null
            }

            // 换网时系统可能先给新网络 onAvailable 再调整能力，这里再比对一次兜底。
            override fun onCapabilitiesChanged(network: Network, capabilities: android.net.NetworkCapabilities) {
                val usable = capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (!usable) return
                val switched = lastNetwork != null && lastNetwork != network
                lastNetwork = network
                if (!switched) return
                mainHandler.post { onNetworkSwitched() }
            }
        }
        var recoveryAudioManager: AudioManager? = null
        var recoveryConnectivity: ConnectivityManager? = null
        runCatching {
            val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(noisyReceiver, noisyFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(noisyReceiver, noisyFilter)
            }
            recoveryAudioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            recoveryAudioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            recoveryConnectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            recoveryConnectivity?.registerDefaultNetworkCallback(networkCallback)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    createPlayer()
                    player?.let { slotOps.updateSnapshot(it) }
                }
                Lifecycle.Event.ON_STOP -> {
                    slots.wasInBackground = true
                    val active = player
                    val current = model.state.value
                    val slotRequest = slots.current?.video?.requestId
                    val currentRequest = current.video?.requestId
                    val changingEpisode = current.playerOpen && current.resumePlayWhenReady &&
                        (current.preparing || current.video?.let { it.requestId != slotRequest } == true)
                    // 用户暂停后切后台：播放器与媒体会话都保留，锁屏 / 超级岛停在「已暂停」，并可从这里直接继续播放。
                    val pausedReady = if (active != null) {
                        val sameEpisode = current.playerOpen && current.resumePlayWhenReady &&
                            currentRequest != null && currentRequest == slotRequest
                        val settled = active.playerError == null && active.playbackState == Player.STATE_READY
                        sameEpisode && settled && !active.playWhenReady && !slots.gestureHold
                    } else false
                    val keepPlaying = latestKeepAlive.value && active != null &&
                        ((active.playWhenReady || slots.gestureHold) && active.playbackState != Player.STATE_ENDED ||
                            changingEpisode || pausedReady)
                    if (!keepPlaying) releasePlayer()
                }
                else -> Unit
            }
        }
        val unregisterClose = if (enabled) model.immersivePlayback.registerPlayerClose(::releasePlayer) else null
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) createPlayer()
        onDispose {
            unregisterClose?.invoke()
            lifecycle.removeObserver(observer)
            runCatching { recoveryAudioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
            runCatching { recoveryConnectivity?.unregisterNetworkCallback(networkCallback) }
            runCatching { context.unregisterReceiver(noisyReceiver) }
            releasePlayer()
        }
    }

    VideoPlaybackEffects(
        scope = VideoPlaybackEffectScope(
            host = PlaybackHostScope(player, slotOps, lifecycle, slots, model, context, mainHandler),
            session = PlaybackSessionInput(
                video, queuedNextVideo, autoPlayNext, initialPositionMs, wantedPlaying,
                handledSleepPauseToken, { handledSleepPauseToken = it }, keepAliveInBackground, playbackSpeed, enabled,
            ),
            callbacks = PlaybackEffectCallbacks(uiState, holdForGesture, matchesRequest, savedRequestIdState, lastPositionState),
        ),
    )
    return ui
}
