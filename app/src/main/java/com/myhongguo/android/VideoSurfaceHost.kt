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
