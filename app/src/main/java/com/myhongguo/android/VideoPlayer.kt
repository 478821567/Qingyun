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
 * 起播音量遮罩：只遮“从静默到有声”的那一次，不参与日常播放。
 *
 * 蓝牙耳机上音频链路每次从冷状态被唤醒（新建 AudioTrack、flush 后重新出流、切集重建渲染器），
 * 都会有一记几毫秒的爆音。那是编码器启动 + 耳机功放上电的通电瞬态，
 * 压在 PCM 上没用（样本级淡入时链路瞬态仍在），所以这里改到播放器音量这一级
 * （ExoPlayer.volume → AudioSink → AudioTrack.setVolume，纯软件乘，不重建轨道）：
 * 先按到 0 静默 [HOLD_MS]，让链路把开机瞬态吐完，再用 [RAMP_STEPS] 步（每步 [STEP_MS]）滑到满音量。
 * 遮罩只在状态由“无”变“有”时武装一次，普通重缓冲恢复不会再触发，避免声音忽大忽小。
 */
internal class AudioStartMask(
    private val player: ExoPlayer,
    private val context: Context,
) : Player.Listener,
    androidx.media3.exoplayer.analytics.AnalyticsListener {
    private val handler = Handler(Looper.getMainLooper())
    private var hold: Runnable? = null
    private var step: Runnable? = null
    private var guard: Runnable? = null
    private var closed = false
    /** 本媒体项是否已经通过遮罩成功起播过；已起播后不再遮它。 */
    private var soundedThisItem = false
    /** 正在做“停播淡出”：这期间任何回调都不许把音量顶回去，否则淡出白做。 */
    private var fadingOut = false
    /** 淡出结束后要执行的停止动作（暂停/释放）；淡出期间再来的动作排队，不丢。 */
    private val pendingStops = ArrayList<() -> Unit>()
    /** AudioTrack 还没建过：首次起播按冷启动留更长的静音窗口，覆盖蓝牙链路唤醒的瞬态。 */
    private var coldAudioTrack = true

    init {
        // 还没出声就先压住，保证 AudioTrack 头几包数据是静音。
        runCatching { player.volume = 0f }
        player.addListener(this)
        runCatching { player.addAnalyticsListener(this) }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (closed || fadingOut) return
        // 换集：立刻压住（旧集尾音不甩出去、新集头几包是静音），真正出声时再走一遍短遮罩。
        soundedThisItem = false
        cancelTasks()
        runCatching { player.volume = 0f }
        if (player.playbackState == Player.STATE_READY) begin(cold = coldAudioTrack)
    }

    // 只有"本集还没成功起播过"的信号才走短遮罩；已经放出声之后的重缓冲恢复、快播完时的
    // READY 抖动只把音量还原，不再压回 0，否则一集快结尾时会突然没声。
    // 旧写法每个信号都无条件重遮一遍，正是末尾断音的来源。
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (closed || fadingOut || playbackState != Player.STATE_READY) return
        if (soundedThisItem) ensureAudible() else begin(cold = coldAudioTrack)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (closed || fadingOut || !isPlaying) return
        if (soundedThisItem) ensureAudible() else begin(cold = coldAudioTrack)
    }

    /** 已经在放音：保证音量没被别处压住，但不重新遮罩。 */
    private fun ensureAudible() {
        if (fadingOut) return
        if (hold == null && step == null) runCatching { player.volume = 1f }
    }

    private fun begin(cold: Boolean = false) {
        cancelTasks()
        runCatching { player.volume = 0f }
        // 冷启动（AudioTrack 刚建、蓝牙链路刚从 idle 唤醒）要多留一截静音，
        // 否则链路通电瞬态会顶在起播第一帧上，听起来就是那记“啪”。
        val holdMs = if (cold && isBluetoothOutput()) HOLD_MS_BLUETOOTH else HOLD_MS
        val holder = object : Runnable {
            override fun run() {
                hold = null
                if (!closed) ramp()
            }
        }
        hold = holder
        handler.postDelayed(holder, holdMs)
        // 兜底：遮罩只该遮起播那一小段，任何情况下都不允许音量长时间停在 0。
        val safety = object : Runnable {
            override fun run() {
                guard = null
                if (closed) return
                if (hold == null && step == null) {
                    soundedThisItem = true
                    coldAudioTrack = false
                    runCatching { player.volume = 1f }
                }
            }
        }
        guard = safety
        handler.postDelayed(safety, holdMs + STEP_MS * RAMP_STEPS + 600L)
    }

    private fun ramp() {
        var index = 0
        val runner = object : Runnable {
            override fun run() {
                if (closed) return
                index++
                runCatching { player.volume = (index.toFloat() / RAMP_STEPS).coerceIn(0f, 1f) }
                if (index < RAMP_STEPS) {
                    handler.postDelayed(this, STEP_MS)
                } else {
                    step = null
                    soundedThisItem = true
                    coldAudioTrack = false
                    runCatching { player.volume = 1f }
                }
            }
        }
        step = runner
        handler.postDelayed(runner, STEP_MS)
    }

    private fun cancelTasks() {
        hold?.let { handler.removeCallbacks(it) }
        hold = null
        step?.let { handler.removeCallbacks(it) }
        step = null
        guard?.let { handler.removeCallbacks(it) }
        guard = null
    }

    /**
     * 停播淡出：把音量在 [FADE_OUT_STEPS]×[FADE_OUT_STEP_MS] 内滑到 0，再执行停止动作。
     *
     * 直接 pause/release 会让 AudioTrack 在当前满增益上硬截断（release 还会 flush 掉链路里
     * 已编码的缓冲），蓝牙耳机端听到的就是一记“啪”。这里先把波形收到静音，
     * 蓝牙链路再多留 [BLUETOOTH_DRAIN_MS] 让在途的满音量数据播完，然后才停。
     */
    fun fadeOutThen(action: () -> Unit) {
        if (closed) {
            action()
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            // 音量只能在主线程调；跨线程调用保持原有语义，直接执行。
            action()
            return
        }
        pendingStops.add(action)
        if (fadingOut) return
        fadingOut = true
        soundedThisItem = false
        // 起播遮罩的 hold/ramp 必须让路，否则中途会把音量顶回满值。
        cancelTasks()
        var index = FADE_OUT_STEPS
        val runner = object : Runnable {
            override fun run() {
                if (closed) {
                    finishStops()
                    return
                }
                index--
                runCatching { player.volume = (index.toFloat() / FADE_OUT_STEPS).coerceIn(0f, 1f) }
                if (index > 0) {
                    handler.postDelayed(this, FADE_OUT_STEP_MS)
                    return
                }
                // 音量已经到 0，但链路里还压着淡出之前的满音量数据：蓝牙要多等一截再停。
                val finish = Runnable { finishStops() }
                handler.postDelayed(finish, drainDelayMs())
            }
        }
        handler.postDelayed(runner, FADE_OUT_STEP_MS)
    }

    private fun drainDelayMs(): Long = if (isBluetoothOutput()) BLUETOOTH_DRAIN_MS else DRAIN_MS

    private fun finishStops() {
        fadingOut = false
        if (pendingStops.isEmpty()) return
        val stops = pendingStops.toList()
        pendingStops.clear()
        stops.forEach { runCatching { it() } }
    }

    /** 是否走蓝牙输出：A2DP/BLE 有自己的编码缓冲与功放上电时序，静音窗口和排空时间都要更长。 */
    private fun isBluetoothOutput(): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any { device ->
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        }.getOrDefault(false)
    }

    /** 释放前调用：断开监听并把音量还原，避免释放那一刻还在满音量上硬截断。 */
    fun close() {
        if (closed) return
        closed = true
        cancelTasks()
        player.removeListener(this)
        runCatching { player.removeAnalyticsListener(this) }
        runCatching { player.volume = 0f }
        // 释放动作不能因为遮罩被关掉而丢失。
        finishStops()
    }

    /**
     * AudioTrack 被重建（声道/采样率切换、音频轨临时禁用）时播放器会把音量打回满值，
     * 通电瞬态就直接顶出去。这里重新压住，并重走一遍静音 + 短淡入。
     */
    override fun onAudioInputFormatChanged(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        format: androidx.media3.common.Format,
        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
    ) {
        rearm()
    }

    override fun onAudioDisabled(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        decoderCounters: androidx.media3.exoplayer.DecoderCounters,
    ) {
        if (closed) return
        // 淡出途中渲染器被关掉（正是 release 前那一刻）：此时绝不能把音量顶回满值。
        if (fadingOut) return
        // 渲染器被关掉说明这一刻之后本就不出声（暂停、结束、切集重建），
        // 这里还原音量并解除"已起播"标记，等真正再出声时重新走一遍遮罩。
        soundedThisItem = false
        coldAudioTrack = true
        cancelTasks()
        runCatching { player.volume = 1f }
    }

    private fun rearm() {
        if (closed || fadingOut) return
        // 链路重建后本集要重新起播一次，完整重走一遍遮罩：只压 0 不启动恢复就是死静音。
        soundedThisItem = false
        coldAudioTrack = true
        begin(cold = isBluetoothOutput())
    }

    private companion object {
        // 静默窗口只留给链路通电瞬态，太长就会被听成"开头没声音"。
        const val HOLD_MS = 80L
        // 冷启动 + 蓝牙：A2DP 链路从 idle 唤醒要更久，静音窗口短了瞬态就会漏出来。
        const val HOLD_MS_BLUETOOTH = 220L
        const val STEP_MS = 10L
        const val RAMP_STEPS = 12
        // 停播淡出：90ms 收到静音，听感上像自然收尾，不会觉得声音被掐断。
        const val FADE_OUT_STEPS = 9
        const val FADE_OUT_STEP_MS = 10L
        // 链路排空：让已经进了编码缓冲的满音量数据播完再停。
        const val DRAIN_MS = 40L
        const val BLUETOOTH_DRAIN_MS = 240L
    }
}

/** 播放器 → 起播遮罩，停播淡出要靠它拿到同一个实例（音量只能由它统一调度）。 */
private val audioStartMasks = WeakHashMap<ExoPlayer, AudioStartMask>()

/**
 * 停播前先淡出再执行动作：满音量硬截断（尤其 release 时的 flush）正是蓝牙耳机上那记“啪”。
 * 拿不到遮罩就保持原样，直接执行。
 */
internal fun fadeOutPlayerAudio(player: ExoPlayer?, action: () -> Unit) {
    val mask = player?.let { audioStartMasks[it] }
    if (mask == null) action() else mask.fadeOutThen(action)
}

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
    // 起播/换集第一次出声前先静音，把蓝牙链路的通电瞬态盖在静音里；
    // 同一实例登记下来，停播时由它统一做淡出。
    audioStartMasks[created] = AudioStartMask(created, app)
    return created
}

/**
 * 前台预加载下一集的预算：预读约 3 秒，手动切集/自动连播都能直接出画面。
 * 本集数据由播放器自身按 maxBuffer 连续缓冲，这里只补“下一集开头”。
 * 实测 720P 约 0.11MB/s，3 秒≈0.33MB，起播只要首帧就绪，再多只是白烧流量和弱网带宽。
 */
private const val FOREGROUND_PRELOAD_US = 3_000_000L

/**
 * 后台听剧（只解码音轨）的预加载预算：与前台一致预读约 3 秒。
 * 音频轨数据量极小（3 秒音频不到 0.05MB），比视频省得多，
 * 但能保证后台听完整集后切下一集不空等、不卡住。
 */
private const val BACKGROUND_PRELOAD_US = FOREGROUND_PRELOAD_US

/**
 * 网络类播放错误（IOException 家族）自动重试：起点 3 秒，按 3/6/12/24 秒退避，
 * 整个重试窗口封顶 90 秒左右。窗口内自己退避重试，超出就停手等网络广播，
 * 避免一直断网时无谓地 seek + prepare 反复烧 CPU 和电。
 */
private const val NETWORK_RETRY_DELAY_MS = 3_000L
private const val NETWORK_RETRY_MAX_DELAY_MS = 24_000L
private const val NETWORK_RETRY_WINDOW_MS = 90_000L
private const val NETWORK_RETRY_LIMIT = 8

/** 缓冲卡住多久算“真的断供”（前冲数据听完、网络又断了），超时就地重连，别一直停在同一帧。 */
private const val STALL_RECOVERY_MS = 10_000L

private fun isNetworkPlaybackError(errorCode: Int): Boolean =
    errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..2999

/** 能出声的输出设备（蓝牙耳机/有线耳机/USB 声卡），用来判断“耳机又连回来了”。 */
private fun AudioDeviceInfo.isPlaybackOutput(): Boolean = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    -> true
    else -> false
}

private val preloadBudgetByPlayer = WeakHashMap<ExoPlayer, Long>()

/** 起播/换网重连后的头几秒禁止预读下一集：首包和预加载抢同一条链路，先让首帧出来。 */
private val preloadSuspendUntil = WeakHashMap<ExoPlayer, Long>()

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun suspendPreloadFor(player: ExoPlayer, holdMs: Long = 3_000L) {
    preloadSuspendUntil[player] = SystemClock.elapsedRealtime() + holdMs
    preloadBudgetByPlayer[player] = -1L
    runCatching { player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(0L)) }
        .onFailure { preloadSuspendUntil.remove(player) }
}

/** 每个播放器当前的动态前冲档位；试播播放器被播放页接管后靠它立刻换档。 */
private val playerLoadControls = WeakHashMap<ExoPlayer, DynamicLoadControl>()

/**
 * 预加载预算跟随前后台切换，幂等写入（上层每秒调用一次，重复设置会重建预加载状态反而更费电）。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun applyPreloadBudget(player: ExoPlayer, audioOnly: Boolean) {
    val suspendUntil = preloadSuspendUntil[player] ?: 0L
    if (suspendUntil > 0L) {
        if (SystemClock.elapsedRealtime() < suspendUntil) return
        preloadSuspendUntil.remove(player)
    }
    val budget = if (audioOnly) BACKGROUND_PRELOAD_US else FOREGROUND_PRELOAD_US
    if (preloadBudgetByPlayer[player] == budget) return
    preloadBudgetByPlayer[player] = budget
    runCatching { player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(budget)) }
        .onFailure { preloadBudgetByPlayer.remove(player) }
}

/**
 * 后台听剧省电：只解码音轨时禁掉视频轨道，回到前台立刻恢复。
 * 幂等，且始终以播放器真实状态为准——不用调用方本地变量记账：
 * 协程重启 / 界面重建后本地记账会归零，视频轨就会一直保持禁用，表现为“只有声音没有画面”。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun applyAudioOnlyMode(player: Player, audioOnly: Boolean) {
    val parameters = player.trackSelectionParameters
    if (parameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO) != audioOnly) {
        runCatching {
            player.trackSelectionParameters = parameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
                .build()
        }
    }
    if (player is ExoPlayer) applyPreloadBudget(player, audioOnly)
}

internal data class VideoPlaybackUi(
    val player: ExoPlayer? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val ended: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedPositionMs: Long = 0,
    val playWhenReady: Boolean = true,
    /** Pauses for a gesture (a page swipe) without touching the user's play/pause intent, status or forced saves. */
    val holdForGesture: (Boolean) -> Unit = {},
    /** Displayed picture size (pixel aspect applied); 0 until the first video format is known. */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Checks the live media while Compose is stopped and its snapshots cannot follow background auto-next. */
    val matchesRequest: (Long) -> Boolean = { false },
)

internal fun hasBufferForNextEpisode(bufferedAheadMs: Long, remainingMs: Long): Boolean =
    bufferedAheadMs >= 3_000 || (remainingMs > 0 && bufferedAheadMs >= remainingMs - 3_000)

internal class ActiveMediaSlot(
    val video: PreparedVideo,
    val handle: VideoSourceHandle,
    val pinnedPath: String?,
    val sourceMediaId: String,
)

/** Owns the player and its retained media slot until either screen claims them. */
internal class ImmersivePlaybackMedia(
    val player: ExoPlayer,
    val slot: ActiveMediaSlot,
    val quality: String,
    /** 该播放器当前的动态前冲档位；播放页接管后整体切换到“本集末尾”。 */
    val loadControl: DynamicLoadControl? = null,
) {
    private var released = false

    fun release() {
        if (released) return
        released = true
        runCatching { slot.handle.cancelActiveReads() }
        // 释放会立刻停掉 AudioTrack 并 flush 缓冲，只把音量压到 0 仍然是满幅度截断；
        // 这里交给遮罩做一小段淡出，蓝牙链路再留出排空时间，之后才真正释放。
        fadeOutPlayerAudio(player) {
            try {
                player.release()
            } finally {
                releaseMediaSlot(slot)
            }
        }
    }
}

/** Moves the current player between the visible feed and a player opened from that card. */
internal class ImmersivePlaybackHandoff {
    private data class Route(val cardId: String, val ownerId: String?)

    private var route: Route? = null
    private var offer: ImmersivePlaybackMedia? = null
    private var returned: ImmersivePlaybackMedia? = null
    private var closeActivePlayer: ((Boolean) -> ImmersivePlaybackMedia?)? = null
    var surfacePlayer: ExoPlayer? by mutableStateOf(null)
        private set
    var surfaceHasFrame: Boolean by mutableStateOf(false)
        private set
    private var surfaceCardId: String? by mutableStateOf(null)
    private var hostedView: WeakReference<PlayerView>? = null
    var hostBoundsInWindow by mutableStateOf(Rect.Zero)
        internal set
    var surfaceViewport: Rect? by mutableStateOf(null)
        private set
    var surfaceAspectMode by mutableStateOf(PlayerAspectMode.FIT)
        private set
    var feedOffsetY by mutableStateOf<(() -> Int)?>(null)
        private set

    fun isSurfaceRoute(cardId: String): Boolean = route?.cardId == cardId
    fun hasSurfaceFor(cardId: String): Boolean = surfaceCardId == cardId

    fun bindSurfaceView(view: PlayerView) {
        if (hostedView?.get() !== view) hostedView = WeakReference(view)
    }

    fun unbindSurfaceView(view: PlayerView) {
        if (hostedView?.get() === view) hostedView = null
    }

    fun renderedView(cardId: String, player: ExoPlayer): PlayerView? {
        if (!surfaceHasFrame || surfaceCardId != cardId || surfacePlayer !== player) return null
        return hostedView?.get()?.takeIf { it.player === player && it.isAttachedToWindow }
    }

    fun attachSurface(player: ExoPlayer, cardId: String) {
        if (surfacePlayer === player) return
        feedOffsetY = null
        surfaceViewport = null
        surfaceAspectMode = PlayerAspectMode.FIT
        surfaceHasFrame = false
        surfacePlayer = player
        surfaceCardId = cardId
    }

    fun surfaceFrameRendered(player: ExoPlayer) {
        if (surfacePlayer === player) surfaceHasFrame = true
    }

    /** Read the scroll position during placement, without resizing the video or recomposing on each frame. */
    fun followFeedPage(player: ExoPlayer, offsetY: () -> Int): () -> Unit {
        if (surfacePlayer !== player) return {}
        updateSurfaceViewport(player, null)
        feedOffsetY = offsetY
        return { if (feedOffsetY === offsetY) feedOffsetY = null }
    }

    // Home and the episode screen reuse one PlayerView. Returning it to Home restores the full picture.
    fun updateSurfaceViewport(player: ExoPlayer, bounds: Rect?, aspectMode: PlayerAspectMode = PlayerAspectMode.FIT) {
        if (surfacePlayer !== player) return
        feedOffsetY = null
        surfaceViewport = bounds
        surfaceAspectMode = aspectMode
    }

    fun detachSurface(player: ExoPlayer) {
        if (surfacePlayer !== player) return
        surfacePlayer = null
        surfaceCardId = null
        feedOffsetY = null
        surfaceViewport = null
        surfaceAspectMode = PlayerAspectMode.FIT
        surfaceHasFrame = false
    }

    fun releaseMedia(media: ImmersivePlaybackMedia) {
        detachSurface(media.player)
        media.release()
    }

    fun begin(cardId: String, ownerId: String?, media: ImmersivePlaybackMedia?) {
        clear()
        route = Route(cardId, ownerId)
        offer = media
        media?.let { updateSurfaceViewport(it.player, null) }
    }

    /** Gives the ViewModel an independent reference to the offered source. */
    fun offeredVideo(episodeId: String, quality: String): PreparedVideo? {
        val media = offer ?: return null
        val video = media.slot.video
        if (video.episodeId != episodeId || media.quality != quality || video.session?.retain() == false) {
            discardOffer()
            return null
        }
        return video
    }

    fun takeForPlayer(video: PreparedVideo, quality: String): ImmersivePlaybackMedia? {
        val media = offer ?: return null
        offer = null
        val offered = media.slot.video
        if (quality == media.quality && video.episodeId == offered.episodeId && video.path == offered.path &&
            video.session === offered.session && media.player.playerError == null &&
            media.player.currentMediaItem?.mediaId == media.slot.sourceMediaId) return media
        releaseMedia(media)
        return null
    }

    fun isReturningReadyMedia(cardId: String, ownerId: String?, quality: String): Boolean =
        route == Route(cardId, ownerId) && returned?.let {
            it.quality == quality && it.player.playerError == null && it.player.playbackState == Player.STATE_READY
        } == true

    fun takeForFeed(cardId: String, ownerId: String?, quality: String): ImmersivePlaybackMedia? {
        val media = returned ?: return null
        returned = null
        val matches = route == Route(cardId, ownerId) && media.quality == quality
        clear()
        if (matches && media.player.playerError == null) return media
        releaseMedia(media)
        return null
    }

    fun registerPlayerClose(close: (Boolean) -> ImmersivePlaybackMedia?): () -> Unit {
        closeActivePlayer = close
        return { if (closeActivePlayer === close) closeActivePlayer = null }
    }

    fun closePlayer(cardId: String?, ownerId: String?, returningToFeed: Boolean) {
        val restore = returningToFeed && cardId != null && route == Route(cardId, ownerId)
        val media = closeActivePlayer?.invoke(restore)
        if (restore) {
            if (media != null || offer != null) {
                returned?.let(::releaseMedia)
                returned = media ?: offer
                if (media != null) offer?.let(::releaseMedia)
                returned?.let { updateSurfaceViewport(it.player, null) }
            }
            offer = null
            if (returned == null) route = null
        } else {
            media?.let(::releaseMedia)
            clear()
        }
    }

    fun discardOffer() {
        val media = offer
        offer = null
        media?.let(::releaseMedia)
    }

    fun clear() {
        discardOffer()
        val media = returned
        returned = null
        route = null
        media?.let(::releaseMedia)
    }
}

private class PlaybackSlots {
    var current: ActiveMediaSlot? = null
    var queued: ActiveMediaSlot? = null
    var currentDurationMs: Long = 0L
    var currentQuality: String = ""
    var gestureHold: Boolean = false
    var boundInBackground: Boolean = false
    /** 这次播放是否经历过后台：回到前台要重建被禁轨污染的预加载槽位。 */
    var wasInBackground: Boolean = false
    val frameArmed = AtomicBoolean(false)
    val frameTargetRequestId = AtomicLong(-1L)
}

private data class BackgroundMediaSelection(
    val video: PreparedVideo?,
    val queued: PreparedVideo?,
    val positionMs: Long,
    val playWhenReady: Boolean,
    val autoPlayNext: Boolean,
    val preparing: Boolean,
    val speed: Float,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun acquireMediaSlot(context: Context, video: PreparedVideo): ActiveMediaSlot? {
    val session = video.session
    var pinnedPath: String? = null
    if (session != null) {
        if (!session.retain()) return null
    } else if (video.path.isNotBlank() && !video.path.startsWith("content://")) {
        Stream.pin(video.path)
        pinnedPath = video.path
    }
    return try {
        val handle = videoSourceHandleFor(video, context)
        ActiveMediaSlot(video, handle, pinnedPath, handle.mediaSource.mediaItem.mediaId)
    } catch (error: Throwable) {
        if (session != null) releaseSessionAsync(session)
        if (pinnedPath != null) Stream.unpin(pinnedPath)
        throw error
    }
}

internal fun releaseMediaSlot(slot: ActiveMediaSlot?) {
    if (slot == null) return
    runCatching { slot.handle.cancelActiveReads() }
    slot.video.session?.let { releaseSessionAsync(it) }
    slot.pinnedPath?.let { Stream.unpin(it) }
}

/** Snapshot of one player, shared by its listener and the progress loop. */
private fun videoSnapshot(
    active: ExoPlayer,
    playWhenReady: Boolean,
    holdForGesture: (Boolean) -> Unit,
    matchesRequest: (Long) -> Boolean,
): VideoPlaybackUi {
    val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
    val size = active.videoSize
    return VideoPlaybackUi(active, active.isPlaying, active.playbackState == Player.STATE_BUFFERING,
        active.playbackState == Player.STATE_ENDED, active.currentPosition.coerceAtLeast(0), duration,
        active.bufferedPosition.coerceAtLeast(0), playWhenReady, holdForGesture,
        (size.width * size.pixelWidthHeightRatio).toInt().coerceAtLeast(0), size.height.coerceAtLeast(0), matchesRequest)
}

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
    var handledSleepPauseToken by remember(model) { mutableIntStateOf(model.state.value.sleepTimerPauseToken) }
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
        syncQueuedSlot(active, state.queuedNextVideo, state.autoPlayNext && !state.sleepTimer.blocksAutoAdvance)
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
                // 退播放/切界面的停播点：先淡出再暂停，不然满幅度截断就是蓝牙耳机那声爆音。
                fadeOutPlayerAudio(active) { runCatching { active.pause() } }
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
            // 销毁前先淡出再释放：release 会把还没播完的满幅度数据直接截掉，蓝牙耳机上就是爆音。
            // 淡出是主线程分步任务，这里不等它（释放本身不依赖返回值），窗口期内音量已收到 0。
            active?.let { fadeOutPlayerAudio(it) { runCatching { it.release() } } }
            releaseMediaSlot(oldCurrent)
            releaseMediaSlot(oldQueued)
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
                val quality = model.state.value.playbackQuality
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
                val detailId = model.state.value.detail?.id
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
                slots.currentQuality = model.state.value.playbackQuality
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
                autoPlayNext != (current.autoPlayNext && !current.sleepTimer.blocksAutoAdvance)) return@LaunchedEffect
            slots.boundInBackground = false
        }
        bindMedia(active, video, queuedNextVideo, initialPositionMs, latestWantedPlaying.value, autoPlayNext)
    }

    LaunchedEffect(player, model) {
        val active = player ?: return@LaunchedEffect
        model.state.map { it.sleepTimerPauseToken }.distinctUntilChanged().collect { token ->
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
                if (lifecycleState == Lifecycle.State.CREATED && state.playerOpen && state.backgroundPlayback) {
                    BackgroundMediaSelection(state.video, state.queuedNextVideo, state.resumePositionMs,
                        state.resumePlayWhenReady, state.autoPlayNext && !state.sleepTimer.blocksAutoAdvance,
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

internal val LocalImmersiveSurfaceHosted = staticCompositionLocalOf { false }

/** Mounts one PlayerView below both scenes so changing their chrome never rebinds its video Surface. */
@Composable
internal fun ImmersiveVideoHost(handoff: ImmersivePlaybackHandoff, content: @Composable () -> Unit) {
    val player = handoff.surfacePlayer
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    Box(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned {
        origin = it.positionInRoot()
        handoff.hostBoundsInWindow = Rect(it.positionInWindow(), it.size.toSize())
    },
        contentAlignment = Alignment.TopStart) {
        val viewport = handoff.surfaceViewport
        val placement = if (viewport == null) {
            Modifier.fillMaxSize().offset { IntOffset(0, handoff.feedOffsetY?.invoke() ?: 0) }
        } else with(density) {
            Modifier.offset {
                IntOffset((viewport.left - origin.x).roundToInt(), (viewport.top - origin.y).roundToInt())
            }.requiredSize(viewport.width.toDp(), viewport.height.toDp())
        }
        Box(Modifier.fillMaxSize().background(Color.Black))
        if (player != null) {
            VideoSurface(VideoPlaybackUi(player = player, isPlaying = playing), placement, keepContentOnReset = true,
                handoff = handoff, aspectMode = handoff.surfaceAspectMode)
        }
        CompositionLocalProvider(LocalImmersiveSurfaceHosted provides true, content = content)
    }
}

/**
 * 内容帧率提示：把视频真实帧率告诉系统 Surface，让可变刷新率（LTPO）屏幕按内容帧率降下来，
 * 24/25/30fps 的剧集就不用一直跑 60/120Hz 刷新——这是全屏看剧时最直接的一块屏幕功耗。
 * 只在系统能“无缝切换”时才换，切不了就保持原样，绝不为了省电去闪屏或改判帧。
 */
private val videoFrameRateHints = WeakHashMap<android.view.SurfaceView, Float>()

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun applyVideoFrameRateHint(container: PlayerView, player: Player?) {
    if (android.os.Build.VERSION.SDK_INT < 30) return
    val surfaceView = container.videoSurfaceView as? android.view.SurfaceView ?: return
    val rawRate = (player as? ExoPlayer)?.videoFormat?.frameRate ?: 0f
    val contentRate = if (rawRate.isFinite() && rawRate >= 5f && rawRate <= 240f) rawRate else 0f
    // 高帧内容（≥48fps）直接跟随内容帧率；30fps 内容退到 60Hz——60 是 30 的整数倍，每帧复制
    // 一次，节奏均匀，弹幕仍有 60 次/秒的位移机会，看着和原来一样顺，屏幕却能少刷一半。
    // 24/25fps 保持 UI 刷新率：它们不是 60 的整数关系，压到 60Hz 会引入不均匀的复制节奏，
    // 叠在视频层上的弹幕就变成一格一格地跳（TV/车机上更明显），不值当。
    // displayRate = 0f 表示清除提示，也就是不改刷新率。
    val displayRate = when {
        contentRate >= 48f -> contentRate
        contentRate >= 29.5f && contentRate <= 30.5f -> 60f
        else -> 0f
    }
    if (videoFrameRateHints[surfaceView] == displayRate) return
    val surface = surfaceView.holder.surface ?: return
    if (!surface.isValid) return
    runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            surface.setFrameRate(displayRate, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
        } else {
            surface.setFrameRate(displayRate, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
        }
        videoFrameRateHints[surfaceView] = displayRate
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoSurface(playback: VideoPlaybackUi, modifier: Modifier = Modifier, keepContentOnReset: Boolean = false,
                          handoff: ImmersivePlaybackHandoff? = null, aspectMode: PlayerAspectMode = PlayerAspectMode.FIT) {
    AndroidView(factory = { context ->
        PlayerView(context).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            setKeepContentOnPlayerReset(keepContentOnReset)
            // 画面交给独立 SurfaceView（media3 PlayerView 的默认 surfaceType 就是 SURFACE_TYPE_SURFACE_VIEW），
            // 视频层不参与 Compose/GPU 合成，只做一次硬件 overlay 叠加，比 TextureView 管线省一截功耗。
            // 不要设纯黑 shutter：换源瞬间会变成一块黑底，观感像卡住，这里保持默认透明。
            // 视频播放不需要封面图，关掉可以少加载、少合成一层位图。
            setUseArtwork(false)
            player = playback.player
        }
    }, update = { view ->
        view.resizeMode = when (aspectMode) {
            PlayerAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            PlayerAspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        }
        view.setKeepContentOnPlayerReset(keepContentOnReset)
        if (view.player !== playback.player) view.player = playback.player
        handoff?.bindSurfaceView(view)
        view.keepScreenOn = playback.isPlaying
        applyVideoFrameRateHint(view, playback.player)
    }, onRelease = {
        handoff?.unbindSurfaceView(it)
        it.player = null
        it.keepScreenOn = false
        applyVideoFrameRateHint(it, null)
    }, modifier = modifier.testTag("player_view"))
}
