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
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.media3.exoplayer.DecoderReuseEvaluation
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 缓冲卡住多久算“真的断供”（前冲数据听完、网络又断了），超时就地重连，别一直停在同一帧。 */
internal const val STALL_RECOVERY_MS = 10_000L

internal fun isNetworkPlaybackError(errorCode: Int): Boolean =
    errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..2999

/** 能出声的输出设备（蓝牙耳机/有线耳机/USB 声卡），用来判断“耳机又连回来了”。 */
internal fun AudioDeviceInfo.isPlaybackOutput(): Boolean = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    -> true
    else -> false
}

internal val preloadBudgetByPlayer = WeakHashMap<ExoPlayer, Long>()

/** 起播/换网重连后的头几秒禁止预读下一集：首包和预加载抢同一条链路，先让首帧出来。 */
internal val preloadSuspendUntil = WeakHashMap<ExoPlayer, Long>()

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun suspendPreloadFor(player: ExoPlayer, holdMs: Long = 3_000L) {
    preloadSuspendUntil[player] = SystemClock.elapsedRealtime() + holdMs
    preloadBudgetByPlayer[player] = -1L
    runCatching { player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(0L)) }
        .onFailure { preloadSuspendUntil.remove(player) }
}

/** 每个播放器当前的动态前冲档位；试播播放器被播放页接管后靠它立刻换档。 */
internal val playerLoadControls = WeakHashMap<ExoPlayer, DynamicLoadControl>()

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
        try {
            // 释放会立刻停掉 AudioTrack，满音量硬截断在蓝牙上同样是“啪”一声。
            runCatching { player.volume = 0f }
            player.release()
        } finally {
            releaseMediaSlot(slot)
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

internal class PlaybackSlots {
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

internal data class BackgroundMediaSelection(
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
internal fun videoSnapshot(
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
