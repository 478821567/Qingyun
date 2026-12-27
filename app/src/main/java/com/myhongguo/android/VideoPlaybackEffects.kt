package com.myhongguo.android

import android.content.Context
import android.os.Handler
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 播放宿主：谁在播、播在哪个槽位上、状态与主线程往哪写。 */
internal class PlaybackHostScope(
    val player: ExoPlayer?,
    val slotOps: PlaybackSlotOps,
    val lifecycle: Lifecycle,
    val slots: PlaybackSlots,
    val model: HongguoViewModel,
    val context: Context,
    val mainHandler: Handler,
)

/** 本次要播的来源与播放意图。 */
internal class PlaybackSessionInput(
    val video: PreparedVideo?,
    val queuedNextVideo: PreparedVideo?,
    val autoPlayNext: Boolean,
    val initialPositionMs: Long,
    val playWhenReady: Boolean,
    val handledSleepPauseToken: Int,
    val onSleepPauseHandled: (Int) -> Unit,
    val keepAliveInBackground: Boolean,
    val playbackSpeed: Float,
    val enabled: Boolean,
)

/** 上报 UI 与写回进度的回调集合。 */
internal class PlaybackEffectCallbacks(
    val ui: MutableState<VideoPlaybackUi>,
    val holdForGesture: (Boolean) -> Unit,
    val matchesRequest: (Long) -> Boolean,
    val savedRequestId: MutableState<Long?>,
    val lastPosition: MutableState<Long>,
)

/** 播放器各类副作用所需输入的聚合。 */
internal class VideoPlaybackEffectScope(
    val host: PlaybackHostScope,
    val session: PlaybackSessionInput,
    val callbacks: PlaybackEffectCallbacks,
)

/** 绑定过程中要把位置与请求号写回今天的状态，统一走两个 MutableState，语义与原局部字段一致。 */
private fun VideoPlaybackEffectScope.bind(
    active: ExoPlayer,
    nextVideo: PreparedVideo?,
    nextQueued: PreparedVideo?,
    positionMs: Long,
    playWhenReady: Boolean,
    autoPlayNext: Boolean,
    speed: Float? = null,
) = bindPlaybackMedia(
    target = PlaybackBindTarget(
        active = active,
        video = nextVideo,
        queuedNextVideo = nextQueued,
        positionMs = positionMs,
        playWhenReady = playWhenReady,
        autoPlayNext = autoPlayNext,
        speed = speed ?: session.playbackSpeed,
        host = host,
        savedRequestId = callbacks.savedRequestId.value,
        lastPosition = callbacks.lastPosition.value,
    ),
    onRequestIdSaved = { callbacks.savedRequestId.value = it },
    onPositionSaved = { callbacks.lastPosition.value = it },
)

/** 播放器全部副作用入口：绑定来源、后台接管、回前台修画面、速度与进度上报。 */
@Composable
internal fun VideoPlaybackEffects(scope: VideoPlaybackEffectScope) {
    VideoPlaybackSourceEffects(scope)
    VideoPlaybackBackgroundHandoff(scope)
    VideoPlaybackPlatformEffects(scope)
    VideoPlaybackProgressEffect(scope)
}

/** 只有来源或播放意图变化时才重新绑定；后台已经绑过的源要等可视分页追上再接管。 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoPlaybackSourceEffects(scope: VideoPlaybackEffectScope) {
    val host = scope.host
    val session = scope.session
    val player = host.player
    val lifecycle = host.lifecycle
    val slotOps = host.slotOps
    val slots = host.slots
    val model = host.model

    LaunchedEffect(player, session.video?.requestId, session.queuedNextVideo?.requestId, session.autoPlayNext, lifecycle) {
        val active = player ?: return@LaunchedEffect
        if (!slotOps.isCurrent(active)) return@LaunchedEffect
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        if (slots.boundInBackground) {
            // After ON_START, wait for the visible pager to catch up with the source already playing.
            val current = model.state.value
            val sameSource = session.video?.requestId == current.video?.requestId
            val sameNext = session.queuedNextVideo?.requestId == current.queuedNextVideo?.requestId
            val sameIntent = session.autoPlayNext ==
                (current.settings.autoPlayNext && !current.settings.sleepTimer.blocksAutoAdvance)
            if (!sameSource || !sameNext || !sameIntent) return@LaunchedEffect
            slots.boundInBackground = false
        }
        scope.bind(active, session.video, session.queuedNextVideo, session.initialPositionMs,
            session.playWhenReady, session.autoPlayNext)
    }

    // 睡眠定时器到点：只暂停一次，token 保证不因为重组重复触发。
    LaunchedEffect(player, model) {
        val active = player ?: return@LaunchedEffect
        model.state.map { it.settings.sleepTimerPauseToken }.distinctUntilChanged().collect { token ->
            if (token != session.handledSleepPauseToken && slotOps.isCurrent(active)) {
                session.onSleepPauseHandled(token)
                slots.gestureHold = false
                active.pause()
            }
        }
    }
}

/** 退到后台继续听剧：画面不收集状态，改由模型直接驱动同一个播放器。 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoPlaybackBackgroundHandoff(scope: VideoPlaybackEffectScope) {
    val host = scope.host
    val session = scope.session
    val player = host.player
    val lifecycle = host.lifecycle
    val slotOps = host.slotOps
    val slots = host.slots
    val model = host.model

    LaunchedEffect(player, lifecycle, model, session.keepAliveInBackground) {
        val active = player ?: return@LaunchedEffect
        if (!session.keepAliveInBackground) return@LaunchedEffect
        var handoffLock: PowerManager.WakeLock? = null

        fun releaseHandoffLock() {
            handoffLock?.let { if (it.isHeld) it.release() }
            handoffLock = null
        }

        try {
            // The stopped window no longer collects UI state. Feed the same player directly from the model.
            combine(lifecycle.currentStateFlow, model.state) { lifecycleState, state ->
                if (lifecycleState == Lifecycle.State.CREATED && state.playerOpen && state.settings.backgroundPlayback) {
                    BackgroundMediaSelection(state.video, state.queuedNextVideo, state.resumePositionMs,
                        state.resumePlayWhenReady,
                        state.settings.autoPlayNext && !state.settings.sleepTimer.blocksAutoAdvance,
                        state.preparing, state.effectivePlaybackSpeed)
                } else null
            }.distinctUntilChanged().collect { selection ->
                if (!slotOps.isCurrent(active)) {
                    releaseHandoffLock()
                    return@collect
                }
                if (lifecycle.currentState != Lifecycle.State.CREATED || selection == null) {
                    releaseHandoffLock()
                    return@collect
                }
                if (selection.preparing && selection.playWhenReady && handoffLock == null) {
                    // ExoPlayer's wake lock is released between the old item ending and the new source buffering.
                    handoffLock = host.context.getSystemService(PowerManager::class.java)
                        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hongguo:episode-handoff")
                        ?.apply {
                            setReferenceCounted(false)
                            acquire(60_000L)
                        }
                }
                slots.boundInBackground = true
                scope.bind(active, selection.video, selection.queued, selection.positionMs,
                    selection.playWhenReady, selection.autoPlayNext, selection.speed)
                if (selection.video != null && active.playbackParameters.speed != selection.speed) {
                    active.setPlaybackSpeed(selection.speed)
                }
                if (!selection.preparing || !selection.playWhenReady) releaseHandoffLock()
            }
        } finally {
            releaseHandoffLock()
        }
    }
}

/**
 * 回到前台：把后台听剧留下的“只解码音轨”状态彻底收拾干净。
 * 后台禁着视频轨时预加载进来的下一集只有音轨，切过去就是“下一集只有声音没有画面”，
 * 所以恢复画面不只是放开轨道选择，还要重建那个被污染的预加载槽位（必要时重建当前媒体源）。
 * 播放速度与唤醒模式也在这里跟随参数同步。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoPlaybackPlatformEffects(scope: VideoPlaybackEffectScope) {
    val host = scope.host
    val session = scope.session
    val player = host.player
    val lifecycle = host.lifecycle
    val slotOps = host.slotOps
    val slots = host.slots
    val mainHandler = host.mainHandler

    LaunchedEffect(player, lifecycle) {
        val active = player ?: return@LaunchedEffect
        lifecycle.currentStateFlow.collect { state ->
            if (!state.isAtLeast(Lifecycle.State.STARTED) || player !== active) return@collect
            applyAudioOnlyMode(active, audioOnly = false)
            if (!slots.wasInBackground) return@collect
            slots.wasInBackground = false
            mainHandler.postDelayed({
                if (player !== active) return@postDelayed
                slotOps.refreshQueuedSlot(active)
                slotOps.ensureVideoRendering(active)
            }, 300L)
        }
    }

    // Updating speed must preserve the current source, position and pause intent.
    LaunchedEffect(player, session.playbackSpeed) {
        player?.setPlaybackSpeed(session.playbackSpeed)
    }

    LaunchedEffect(player, session.keepAliveInBackground) {
        player?.setWakeMode(if (session.keepAliveInBackground) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
    }
}

/** 播放进度、缓冲与定期存盘的心跳：换集后高频上报驱动预取，稳定后降频省电。 */
@Composable
internal fun VideoPlaybackProgressEffect(scope: VideoPlaybackEffectScope) {
    val host = scope.host
    val session = scope.session
    val callbacks = scope.callbacks
    val player = host.player
    val lifecycle = host.lifecycle
    val slots = host.slots
    val model = host.model

    LaunchedEffect(player, session.enabled, session.keepAliveInBackground) {
        val active = player ?: return@LaunchedEffect
        var lastSavedAt = 0L
        var lastBufferedAt = 0L
        var bufferedWindowKey: Any? = null
        var bufferedWindowStart = 0L
        fun canKeepRunning(): Boolean = session.enabled && player === active &&
            (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || session.keepAliveInBackground)
        while (canKeepRunning()) {
            val slot = slots.current
            if (slot != null) {
                val currentVideo = slot.video
                val snapshot = videoSnapshot(active, active.playWhenReady || slots.gestureHold,
                    callbacks.holdForGesture, callbacks.matchesRequest)
                if (snapshot.durationMs > 0) slots.currentDurationMs = snapshot.durationMs
                callbacks.ui.value = snapshot
                val now = android.os.SystemClock.elapsedRealtime()
                // 换集/换源后的前 6 秒必须保持 350ms 上报：下一集的预取是靠这轮回调驱动的，一旦被节流，
                // 预取就要等上滑之后才启动，用户看到的就是转圈。稳定播放后降到 500ms：
                // 比 1s 省电有限，但缓冲进度和进度条跟手的观感明显更好，取 500ms 折中。
                if (bufferedWindowKey != currentVideo.episodeId) {
                    bufferedWindowKey = currentVideo.episodeId
                    bufferedWindowStart = now
                }
                val bufferedInterval = if (now - bufferedWindowStart < 6_000L) 350L else 500L
                if (snapshot.isPlaying && now - lastBufferedAt >= bufferedInterval) {
                    lastBufferedAt = now
                    model.onPlaybackBuffered(currentVideo.episodeId, currentVideo.requestId,
                        snapshot.bufferedPositionMs - snapshot.positionMs, snapshot.durationMs - snapshot.positionMs)
                }
                if (snapshot.isPlaying && now - lastSavedAt >= 2_000 && !snapshot.ended) {
                    model.savePosition(currentVideo.episodeId, snapshot.positionMs, currentVideo.requestId,
                        snapshot.durationMs, periodic = true)
                    lastSavedAt = now
                }
            }
            // 暂停、后台听剧时画面不动，1.5s 一醒即可；缓冲中恰恰需要高频刷新状态，不能按静止处理。
            // 正常播放 500ms 一次：进度条与时间显示都是秒级，350ms 的多余唤醒在整个播放周期里
            // 累积成可观的耗电，而用户看不出差别。换集前 6 秒的 350ms 预取窗口不受影响（见上）。
            val ui = callbacks.ui.value
            val heartbeatMs = when {
                ui.isBuffering -> 350L
                ui.isPlaying -> 500L
                else -> 1_500L
            }
            delay(heartbeatMs)
        }
    }
}
