package com.myhongguo.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.hongguo.api.service.Stream
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import android.os.Build
import android.os.SystemClock
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Keep the selected track when the device's first advertised decoder fails to initialize.
 * Both feed preview and full-screen playback share this audio pipeline without session-level
 * DynamicsProcessing (which declares EFFECT_FLAG_VOLUME_CTRL and overrides mixer volume scaling
 * inconsistently on Android 15+/ColorOS AIDL audio HALs).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun createVideoPlayer(context: Context, loadControl: LoadControl): ExoPlayer {
    val app = context.applicationContext
    // Keep Media3's PCM conversion and Sonic speed control. Each sink owns its gain history,
    // including when the same player moves from a preview to the episode screen.
    val renderers = object : DefaultRenderersFactory(app) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): DefaultAudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(PlaybackLoudnessProcessor()))
            .build()
    }.setEnableDecoderFallback(true)
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_NEVER)
        .build()
    // 弱网/断网时多留给 ExoPlayer 自己重试几次，别一断流就判死整集。
    val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(app)
        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))
    val created = ExoPlayer.Builder(app, renderers)
        .setLoadControl(loadControl)
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(audioAttributes, true)
        // 拔耳机/断开蓝牙的暂停交给播放页自己处理：内建策略只会暂停，从不负责在设备回来后续播。
        .setHandleAudioBecomingNoisy(false)
        .build()
    if (loadControl is DynamicLoadControl) playerLoadControls[created] = loadControl
    // 起播/换集第一次出声前先静音，把蓝牙链路的通电瞬态盖在静音里。
    AudioStartMask(created)
    return created
}

/**
 * 前台预加载下一集的预算：预读约 3 秒，手动切集/自动连播都能直接出画面。
 * 本集数据由播放器自身按 maxBuffer 连续缓冲，这里只补“下一集开头”。
 * 实测 720P 约 0.11MB/s，3 秒≈0.33MB，起播只要首帧就绪，再多只是白烧流量和弱网带宽。
 */
internal const val FOREGROUND_PRELOAD_US = 3_000_000L

/**
 * 后台听剧（只解码音轨）的预加载预算：与前台一致预读约 3 秒。
 * 音频轨数据量极小（3 秒音频不到 0.05MB），比视频省得多，
 * 但能保证后台听完整集后切下一集不空等、不卡住。
 */
internal const val BACKGROUND_PRELOAD_US = FOREGROUND_PRELOAD_US

/**
 * 网络类播放错误（IOException 家族）自动重试：起点 3 秒，按 3/6/12/24 秒退避，
 * 整个重试窗口封顶 90 秒左右。窗口内自己退避重试，超出就停手等网络广播，
 * 避免一直断网时无谓地 seek + prepare 反复烧 CPU 和电。
 */
internal const val NETWORK_RETRY_DELAY_MS = 3_000L
internal const val NETWORK_RETRY_MAX_DELAY_MS = 24_000L
internal const val NETWORK_RETRY_WINDOW_MS = 90_000L
internal const val NETWORK_RETRY_LIMIT = 8

/**
 * One persistent player owner for the active drama. Sequential next episodes are appended to its playlist so
 * Media3 transitions gaplessly on the same decoder and surface without black frames or placeholder slides.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable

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
    var ui by remember { mutableStateOf(VideoPlaybackUi(positionMs = initialPositionMs.coerceAtLeast(0))) }
    var savedRequestId by remember { mutableStateOf<Long?>(null) }
    var lastPosition by remember { mutableStateOf(initialPositionMs.coerceAtLeast(0)) }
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

    fun isCurrent(active: ExoPlayer): Boolean =
        latestEnabled.value && player === active &&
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
            ui = VideoPlaybackUi(player = active, playWhenReady = latestWantedPlaying.value,
                holdForGesture = holdForGesture, matchesRequest = matchesRequest)
            return
        }
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        if (duration > 0) slots.currentDurationMs = duration
        applyForwardCap(active, duration)
        ui = videoSnapshot(active, active.playWhenReady || slots.gestureHold, holdForGesture, matchesRequest)
    }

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
    fun refreshQueuedSlot(active: ExoPlayer) {
        val existing = slots.queued ?: return
        val desired = existing.video
        slots.queued = null
        if (active.mediaItemCount > 1) active.removeMediaItem(1)
        releaseMediaSlot(existing)
        val acquired = runCatching { acquireMediaSlot(context, desired) }.getOrNull() ?: return
        if (player !== active) {
            releaseMediaSlot(acquired)
            return
        }
        slots.queued = acquired
        active.addMediaSource(acquired.handle.mediaSource)
    }

    /** 当前这集是在“禁视频轨”的后台状态下准备好的话，只能重建媒体源才能重新拉起视频轨。 */
    fun rebuildActiveMedia(active: ExoPlayer) {
        val current = slots.current ?: return
        val position = if (active.playbackState == Player.STATE_ENDED) 0L else active.currentPosition.coerceAtLeast(0)
        val playWhenReady = active.playWhenReady
        val replacement = runCatching { acquireMediaSlot(context, current.video) }.getOrNull() ?: return
        if (player !== active) {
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
    fun ensureVideoRendering(active: ExoPlayer, attempt: Int = 0) {
        if (player !== active || slots.current == null) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (active.playbackState == Player.STATE_IDLE) return
        if (active.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)) return
        // 片源本身只有音轨时不该重建，否则会白白打断播放。
        val hasVideoTrack = active.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
        if (!hasVideoTrack || active.videoSize.height > 0 || attempt >= 2) return
        rebuildActiveMedia(active)
        mainHandler.postDelayed({ ensureVideoRendering(active, attempt + 1) }, 1_500L)
    }

    DisposableEffect(lifecycle, enabled) {
        var frameListener: VideoFrameMetadataListener? = null
        var playerListener: Player.Listener? = null

        fun releasePlayer(returnToFeed: Boolean = false): ImmersivePlaybackMedia? {
            val active = player
            player = null // Invalidate callbacks before cancellation/release, including queued callbacks.
            slots.frameArmed.set(false)
            slots.frameTargetRequestId.set(-1L)
            val oldCurrent = slots.current
            val oldQueued = slots.queued
            slots.current = null
            slots.queued = null
            slots.boundInBackground = false
            if (active != null && oldCurrent != null) {
                val playIntent = active.playWhenReady || slots.gestureHold
                active.pause()
                updateWantedPlaying.value(playIntent)
                slots.gestureHold = false
                val ended = active.playbackState == Player.STATE_ENDED
                savedRequestId = oldCurrent.video.requestId
                lastPosition = if (ended) 0 else active.currentPosition.coerceAtLeast(0)
                val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: slots.currentDurationMs
                model.savePosition(oldCurrent.video.episodeId, lastPosition, oldCurrent.video.requestId, duration,
                    force = true, completed = ended)
            } else {
                slots.gestureHold = false
            }
            slots.currentDurationMs = 0L
            if (active != null) {
                model.reportPlayerPlaying(false)
                frameListener?.let { active.clearVideoFrameMetadataListener(it) }
                playerListener?.let { active.removeListener(it) }
                frameListener = null
                playerListener = null
                ui = ui.copy(player = null, isPlaying = false, isBuffering = false, positionMs = lastPosition)
            }
            if (returnToFeed && active != null && oldCurrent != null && active.playerError == null &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                active.currentMediaItem?.mediaId == oldCurrent.sourceMediaId &&
                (active.playbackState == Player.STATE_READY || active.playbackState == Player.STATE_ENDED)) {
                if (oldQueued != null && active.mediaItemCount > 1) active.removeMediaItem(1)
                releaseMediaSlot(oldQueued)
                active.setWakeMode(C.WAKE_MODE_NONE)
                return ImmersivePlaybackMedia(active, oldCurrent, slots.currentQuality, playerLoadControls[active])
            }
            if (active != null) model.immersivePlayback.detachSurface(active)
            // Wake blocked readers before ExoPlayer waits for its playback thread.
            runCatching { oldCurrent?.handle?.cancelActiveReads() }
            runCatching { oldQueued?.handle?.cancelActiveReads() }
            try {
                // 同上：销毁前先静音，避免满音量硬截断。
                active?.let { runCatching { it.volume = 0f } }
                active?.release()
            } finally {
                releaseMediaSlot(oldCurrent)
                releaseMediaSlot(oldQueued)
            }
            return null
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
                    if (player !== active || !isCurrent(active)) return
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
            if (!isCurrent(active)) return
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
            updateSnapshot(active)
        }

        /**
         * 换网（WLAN 与移动数据互换）后原地重连：旧连接上的读取已经废了，
         * 等它自己抛错要几十秒，这里直接记进度重新 prepare，播放位置不动。
         */
        fun onNetworkSwitched() {
            val active = player ?: return
            if (!isCurrent(active)) return
            if (active.playbackState == Player.STATE_IDLE || active.playbackState == Player.STATE_ENDED) return
            slots.current?.let {
                model.onPlaybackStatus(it.video.episodeId, it.video.requestId, "网络已切换，正在重连")
            }
            BackgroundPlaybackService.onNetworkWaiting(true)
            recoverAfterNetwork(force = true)
        }

        /**
         * 前冲数据听完又断网时，ExoPlayer 会一直挂在缓冲上等流，不会报错重试。
         * 这里盯住“连续缓冲超过 [STALL_RECOVERY_MS]”，一旦卡死就记下进度、原地重连。
         * 只挂一个看门狗，缓冲反复抖动也不会越堆越多。
         */
        fun armStallWatchdog(active: ExoPlayer) {
            if (bufferingSinceMs == 0L) bufferingSinceMs = SystemClock.elapsedRealtime()
            cancelStallWatchdog()
            val tick = object : Runnable {
                override fun run() {
                    stallWatchdog = null
                    if (player !== active || !isCurrent(active)) return
                    if (active.playbackState != Player.STATE_BUFFERING) return
                    if (SystemClock.elapsedRealtime() - bufferingSinceMs < STALL_RECOVERY_MS) return
                    val here = active.currentPosition.coerceAtLeast(0)
                    if (here > 0) recoverPositionMs = here
                    recoverPlayWhenReady = active.playWhenReady
                    slots.current?.let {
                        model.onPlaybackStatus(it.video.episodeId, it.video.requestId, "网络中断，等待恢复")
                    }
                    scheduleNetworkRecovery(active)
                }
            }
            stallWatchdog = tick
            mainHandler.postDelayed(tick, STALL_RECOVERY_MS)
        }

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
                        targetBufferBytes = DynamicLoadControl.PLAYER_TARGET_BUFFER_BYTES,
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
                    applyForwardCap(active, active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L)
                }
                applyPreloadBudget(active, audioOnly = false)
                val listener = VideoFrameMetadataListener { _, _, _, _ ->
                    if (slots.frameArmed.compareAndSet(true, false)) {
                        val targetRequestId = slots.frameTargetRequestId.get()
                        mainHandler.post {
                            if (!isCurrent(active)) return@post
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
                        if (!isCurrent(active)) return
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
                            updateSnapshot(active)
                        }
                    }

                    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                        // Publish seeks immediately so releasing the thumb never restores an old snapshot.
                        if (isCurrent(active)) updateSnapshot(active)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (!isCurrent(active)) return
                        val slot = slots.current ?: return
                        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
                        if (duration > 0) slots.currentDurationMs = duration
                        updateSnapshot(active)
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
                        if (!isCurrent(active)) return
                        model.reportPlayerPlaying(isPlaying)
                        val slot = slots.current ?: return
                        updateSnapshot(active)
                        if (slots.gestureHold) return
                        if (!isPlaying && active.playbackState != Player.STATE_ENDED)
                            model.savePosition(slot.video.episodeId, active.currentPosition, slot.video.requestId,
                                active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: slots.currentDurationMs, force = true)
                        if (active.playbackState == Player.STATE_READY) model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId,
                            if (isPlaying) "正在播放" else "已暂停")
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!isCurrent(active)) return
                        val slot = slots.current ?: return
                        if (slots.gestureHold) { updateSnapshot(active); return }
                        updateWantedPlaying.value(playWhenReady)
                        updateSnapshot(active)
                        model.onPlaybackStatus(slot.video.episodeId, slot.video.requestId,
                            if (!playWhenReady) "已暂停" else if (active.playbackState == Player.STATE_READY) "正在播放" else "正在缓冲")
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (!isCurrent(active)) return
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
                            updateSnapshot(active)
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
                            updateSnapshot(active)
                            return
                        }
                        updateSnapshot(active)
                        model.onPlaybackError(current.video.episodeId, current.video.requestId, error.errorCode in 4000..4999)
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (isCurrent(active)) updateSnapshot(active)
                    }

                    override fun onRenderedFirstFrame() {
                        if (!isCurrent(active)) return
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
                    armFirstFrame(active, video.requestId)
                    active.playWhenReady = latestWantedPlaying.value
                }
                updateSnapshot(active)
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
                if (!isCurrent(active) || !active.playWhenReady) return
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
                if (!isCurrent(active)) return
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
                    player?.let { updateSnapshot(it) }
                }
                Lifecycle.Event.ON_STOP -> {
                    slots.wasInBackground = true
                    val active = player
                    val current = model.state.value
                    val changingEpisode = current.playerOpen && current.resumePlayWhenReady &&
                        (current.preparing || current.video?.let { it.requestId != slots.current?.video?.requestId } == true)
                    val keepPlaying = latestKeepAlive.value && active != null &&
                        ((active.playWhenReady || slots.gestureHold) && active.playbackState != Player.STATE_ENDED || changingEpisode)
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

    fun bindMedia(
        active: ExoPlayer,
        video: PreparedVideo?,
        queuedNextVideo: PreparedVideo?,
        positionMs: Long,
        playWhenReady: Boolean,
        autoPlayNext: Boolean,
        speed: Float = latestSpeed.value,
    ) {
        if (video == null) {
            if (slots.current == null) return
            slots.frameArmed.set(false)
            slots.frameTargetRequestId.set(-1L)
            val oldCurrent = slots.current
            val oldQueued = slots.queued
            if (oldCurrent != null) saveCurrentSlotPosition(active)
            slots.current = null
            slots.queued = null
            slots.currentDurationMs = 0L
            slots.gestureHold = false
            active.stop()
            active.clearMediaItems()
            releaseMediaSlot(oldCurrent)
            releaseMediaSlot(oldQueued)
            updateSnapshot(active)
            return
        }
        val currentSlot = slots.current
        val queuedSlot = slots.queued
        when {
            currentSlot?.video?.requestId == video.requestId -> {
                syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                updateSnapshot(active)
            }
            queuedSlot?.video?.requestId == video.requestId -> {
                // Manual swipe or picker chose the already-queued next episode: jump directly inside the playlist.
                if (currentSlot != null) saveCurrentSlotPosition(active)
                val startPosition = if (savedRequestId == video.requestId) lastPosition else positionMs.coerceAtLeast(0)
                savedRequestId = video.requestId
                lastPosition = startPosition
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
                armFirstFrame(active, video.requestId)
                releaseMediaSlot(currentSlot)
                syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                updateSnapshot(active)
            }
            else -> {
                if (currentSlot != null) saveCurrentSlotPosition(active)
                val newSlot = try {
                    acquireMediaSlot(context, video) ?: return
                } catch (_: Exception) {
                    model.onPlaybackError(video.episodeId, video.requestId, false)
                    return
                }
                val startPosition = if (savedRequestId == video.requestId) lastPosition else positionMs.coerceAtLeast(0)
                savedRequestId = video.requestId
                lastPosition = startPosition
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
                armFirstFrame(active, video.requestId)
                releaseMediaSlot(currentSlot)
                releaseMediaSlot(queuedSlot)
                syncQueuedSlot(active, queuedNextVideo, autoPlayNext)
                updateSnapshot(active)
            }
        }
    }

    LaunchedEffect(player, video?.requestId, queuedNextVideo?.requestId, autoPlayNext, lifecycle) {
        val active = player ?: return@LaunchedEffect
        if (!isCurrent(active) || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        if (slots.boundInBackground) {
            // After ON_START, wait for the visible pager to catch up with the source already playing.
            val current = model.state.value
            if (video?.requestId != current.video?.requestId ||
                queuedNextVideo?.requestId != current.queuedNextVideo?.requestId ||
                autoPlayNext != (current.settings.autoPlayNext && !current.settings.sleepTimer.blocksAutoAdvance)) return@LaunchedEffect
            slots.boundInBackground = false
        }
        bindMedia(active, video, queuedNextVideo, initialPositionMs, latestWantedPlaying.value, autoPlayNext)
    }

    LaunchedEffect(player, model) {
        val active = player ?: return@LaunchedEffect
        model.state.map { it.settings.sleepTimerPauseToken }.distinctUntilChanged().collect { token ->
            if (token != handledSleepPauseToken && isCurrent(active)) {
                handledSleepPauseToken = token
                slots.gestureHold = false
                active.pause()
            }
        }
    }

    LaunchedEffect(player, lifecycle, model, keepAliveInBackground) {
        val active = player ?: return@LaunchedEffect
        if (!keepAliveInBackground) return@LaunchedEffect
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
                        state.resumePlayWhenReady, state.settings.autoPlayNext && !state.settings.sleepTimer.blocksAutoAdvance,
                        state.preparing, state.effectivePlaybackSpeed)
                } else null
            }.distinctUntilChanged().collect { selection ->
                if (!isCurrent(active) || lifecycle.currentState != Lifecycle.State.CREATED || selection == null) {
                    releaseHandoffLock()
                    return@collect
                }
                if (selection.preparing && selection.playWhenReady && handoffLock == null) {
                    // ExoPlayer's wake lock is released between the old item ending and the new source buffering.
                    handoffLock = context.getSystemService(PowerManager::class.java)
                        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hongguo:episode-handoff")
                        ?.apply {
                            setReferenceCounted(false)
                            acquire(60_000L)
                        }
                }
                slots.boundInBackground = true
                bindMedia(active, selection.video, selection.queued, selection.positionMs, selection.playWhenReady,
                    selection.autoPlayNext, selection.speed)
                if (selection.video != null && active.playbackParameters.speed != selection.speed) {
                    active.setPlaybackSpeed(selection.speed)
                }
                if (!selection.preparing || !selection.playWhenReady) releaseHandoffLock()
            }
        } finally {
            releaseHandoffLock()
        }
    }

    // 回到前台：把后台听剧留下的“只解码音轨”状态彻底收拾干净。
    // 后台禁着视频轨时预加载进来的下一集只有音轨，切过去就是“下一集只有声音没有画面”，
    // 所以恢复画面不只是放开轨道选择，还要重建那个被污染的预加载槽位（必要时重建当前媒体源）。
    LaunchedEffect(player, lifecycle) {
        val active = player ?: return@LaunchedEffect
        lifecycle.currentStateFlow.collect { state ->
            if (!state.isAtLeast(Lifecycle.State.STARTED) || player !== active) return@collect
            applyAudioOnlyMode(active, audioOnly = false)
            if (!slots.wasInBackground) return@collect
            slots.wasInBackground = false
            mainHandler.postDelayed({
                if (player !== active) return@postDelayed
                refreshQueuedSlot(active)
                ensureVideoRendering(active)
            }, 300L)
        }
    }

    // Updating speed must preserve the current source, position and pause intent.
    LaunchedEffect(player, playbackSpeed) {
        player?.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(player, keepAliveInBackground) {
        player?.setWakeMode(if (keepAliveInBackground) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
    }

    LaunchedEffect(player, enabled, keepAliveInBackground) {
        val active = player ?: return@LaunchedEffect
        var lastSavedAt = 0L
        var lastBufferedAt = 0L
        var bufferedWindowKey: Any? = null
        var bufferedWindowStart = 0L
        while (enabled && player === active &&
            (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || keepAliveInBackground)) {
            val slot = slots.current
            if (slot != null) {
                val currentVideo = slot.video
                val snapshot = videoSnapshot(active, active.playWhenReady || slots.gestureHold, holdForGesture, matchesRequest)
                if (snapshot.durationMs > 0) slots.currentDurationMs = snapshot.durationMs
                ui = snapshot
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
                    model.savePosition(currentVideo.episodeId, snapshot.positionMs, currentVideo.requestId, snapshot.durationMs,
                        periodic = true)
                    lastSavedAt = now
                }
            }
            // 暂停、后台听剧时画面不动，1s 一醒即可；缓冲中恰恰需要高频刷新状态，不能按静止处理。
            delay(if (ui.isPlaying || ui.isBuffering) 350L else 1_000L)
        }
    }
    return ui
}
