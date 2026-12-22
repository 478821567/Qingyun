package com.myhongguo.android

import com.hongguo.account.AccountViewModel

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSessionStatus
import com.myhongguo.android.danmaku.DanmakuOverlay
import com.myhongguo.android.danmaku.DanmakuPrefs
import androidx.media3.common.Player
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


@Composable
internal fun EpisodePlayerScreen(state: HongguoUiState, model: HongguoViewModel, accountModel: AccountViewModel? = null,
                                 active: Boolean = true, onCommentsLogin: () -> Unit = {}) {
    val detail = state.series.detail ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val activity = LocalActivity.current
    // Landscape hides all system bars; portrait hides ONLY the top status bar when portrait immersive is active
    // (keeping the bottom navigation bar untouched so swipe-to-next never fights system home gestures).
    val fullScreen = playerHidesSystemBars(LocalConfiguration.current.orientation)
    // 沉浸只有「用户主动进入」这一个来源：点画面、更多设置按钮、无操作计时都改它，隐藏状态栏也只看它。
    var portraitImmersive by rememberSaveable(detail.id) { mutableStateOf(false) }
    val hideStatusBarOnly = !fullScreen && portraitImmersive
    val currentFullScreen by rememberUpdatedState(fullScreen)
    val currentHideStatusBarOnly by rememberUpdatedState(hideStatusBarOnly)
    // [active] is false while the closing player fades out: the bars and foreground state are handed back at once,
    // and taken again if the player is reopened before the fade ends.
    DisposableEffect(lifecycle, model, activity, view, active) {
        if (!active) return@DisposableEffect onDispose { }
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = controller?.isAppearanceLightStatusBars
        val lightNavigation = controller?.isAppearanceLightNavigationBars
        val barBehavior = controller?.systemBarsBehavior
        (activity as? ComponentActivity)?.applyPlayerBarStyle()
        controller?.let { applyPlayerSystemBars(it, currentFullScreen, currentHideStatusBarOnly) }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> model.onPlayerForeground(true)
                Lifecycle.Event.ON_RESUME -> controller?.let { applyPlayerSystemBars(it, currentFullScreen, currentHideStatusBarOnly) }
                Lifecycle.Event.ON_STOP -> model.onPlayerForeground(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) model.onPlayerForeground(true)
        onDispose {
            lifecycle.removeObserver(observer)
            model.onPlayerForeground(false)
            controller?.let {
                it.show(WindowInsetsCompat.Type.systemBars())
                if (lightStatus != null) it.isAppearanceLightStatusBars = lightStatus
                if (lightNavigation != null) it.isAppearanceLightNavigationBars = lightNavigation
                if (barBehavior != null) it.systemBarsBehavior = barBehavior
            }
        }
    }
    LaunchedEffect(activity, view, fullScreen, hideStatusBarOnly, active) {
        if (active) activity?.window?.let {
            applyPlayerSystemBars(WindowCompat.getInsetsController(it, view), fullScreen, hideStatusBarOnly)
        }
    }
    // 全屏观看 locks the orientation; closing the player hands back whatever the app had before.
    DisposableEffect(activity, active) {
        if (!active || activity == null) return@DisposableEffect onDispose { }
        val original = activity.requestedOrientation
        onDispose { activity.requestedOrientation = original }
    }
    key(detail.id, state.offlinePlayback) {
        EpisodePager(
            state = state,
            model = model,
            detail = detail,
            accountModel = accountModel,
            active = active,
            portraitImmersive = portraitImmersive,
            onPortraitImmersiveChange = { portraitImmersive = it },
            onCommentsLogin = onCommentsLogin,
        )
    }
}

internal data class PagerMovement(val scrolling: Boolean, val settled: Int, val synchronizing: Int?)

internal suspend fun PagerState.followLandscapeEpisodeDrag(
    startPage: Int,
    initialTranslation: Float,
    updates: ReceiveChannel<LandscapeEpisodeDrag>,
    canSelect: (Int) -> Boolean,
): Int {
    val pageSize = layoutInfo.pageSize.toFloat()
    if (pageSize <= 0f) return 0
    val minimum = if (startPage > 0) -pageSize else 0f
    val maximum = if (startPage + 1 < pageCount) pageSize else 0f
    var deferredDirection = 0
    scroll(MutatePriority.UserInput) {
        fun distance() = (currentPage - startPage + currentPageOffsetFraction) * pageSize
        fun follow(translation: Float) {
            scrollBy((-translation).coerceIn(minimum, maximum) - distance())
        }

        follow(initialTranslation)
        var target = startPage
        for (update in updates) {
            when (update) {
                is LandscapeEpisodeDrag.Move -> follow(update.translation)
                is LandscapeEpisodeDrag.Release -> {
                    follow(update.translation)
                    val candidate = startPage + update.direction
                    if (candidate in 0 until pageCount && canSelect(candidate)) target = candidate
                    else deferredDirection = update.direction
                    break
                }
                LandscapeEpisodeDrag.Cancel -> break
                is LandscapeEpisodeDrag.Start -> Unit
            }
        }
        val destination = (target - startPage) * pageSize
        val releaseDistance = distance()
        updateTargetPage(target)
        if (releaseDistance != destination) {
            animate(releaseDistance, destination, animationSpec = tween(EpisodeSlideMillis, easing = FastOutSlowInEasing)) { value, _ ->
                scrollBy(value - distance())
            }
        }
        if (currentPage != target || currentPageOffsetFraction != 0f) updateCurrentPage(target)
    }
    return deferredDirection
}

/** Scoped to one drama by EpisodePager's key. The player attaches after the slide settles. */
@Composable
internal fun rememberEpisodeLoadingAllowed(
    episodeId: String, firstFrameRendered: Boolean, playbackFailed: Boolean, pageSettled: Boolean,
): Boolean {
    var lastRenderedEpisodeId by remember { mutableStateOf<String?>(null) }
    var switchFinished by remember(episodeId) {
        mutableStateOf(lastRenderedEpisodeId == null || lastRenderedEpisodeId == episodeId)
    }
    if (firstFrameRendered && lastRenderedEpisodeId != episodeId) {
        SideEffect { lastRenderedEpisodeId = episodeId }
    }
    if (switchFinished) return true
    if (playbackFailed || (!firstFrameRendered && lastRenderedEpisodeId == episodeId)) {
        SideEffect { switchFinished = true }
        return true
    }

    // The target page must settle before its decoder attaches. After it paints its first frame,
    // Media3 can still briefly go READY -> BUFFERING as it starts playing.
    var waitingForFrameTooLong by remember(episodeId, firstFrameRendered) { mutableStateOf(false) }
    val settled by rememberUpdatedState(pageSettled)
    LaunchedEffect(episodeId, firstFrameRendered) {
        if (!firstFrameRendered) snapshotFlow { settled }.first { it }
        delay(EpisodeSwitchLoadingDelayMillis)
        if (firstFrameRendered) switchFinished = true else waitingForFrameTooLong = true
    }
    return waitingForFrameTooLong
}



@Composable
internal fun EpisodePlayerLayout(
    commentsVisible: Boolean,
    transparentVideoStage: Boolean,
    onDismissComments: () -> Unit,
    modifier: Modifier,
    drawer: @Composable (Modifier) -> Unit,
    playback: @Composable BoxScope.(resizingForComments: Boolean) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().then(if (transparentVideoStage) Modifier else Modifier.background(Color.Black)).imePadding()
        .semantics { testTagsAsResourceId = true }) {
        val drawerHeight = episodeCommentsDrawerHeight(maxHeight)
        val commentsTransition = updateTransition(commentsVisible, label = "episode_comments")
        val resizingForComments = commentsVisible || commentsTransition.currentState || commentsTransition.isRunning
        Column(Modifier.fillMaxSize()) {
            // Resize the same video surface while the drawer opens and closes.
            Box(Modifier.weight(1f).fillMaxWidth().then(modifier)) {
                playback(resizingForComments)
                if (resizingForComments) {
                    Box(Modifier.matchParentSize().testTag("player_comment_video")
                        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onDismissComments)
                        .semantics { contentDescription = "关闭评论" })
                }
            }
            commentsTransition.AnimatedVisibility(
                visible = { it },
                enter = expandVertically(expandFrom = Alignment.Top, animationSpec = tween(260)),
                exit = shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(220)),
            ) {
                Column(Modifier.fillMaxWidth().height(drawerHeight)) {
                    drawer(Modifier.weight(1f).fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)))
                    Spacer(Modifier.fillMaxWidth().background(EpisodeCommentsFooterColor)
                        .windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
    }
}

@Composable
internal fun SyncEpisodeBackgroundPlayback(
    model: HongguoViewModel,
    active: Boolean,
    playback: VideoPlaybackUi,
    holdingForSwipe: Boolean,
    onTogglePlayback: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestPlayback by rememberUpdatedState(playback)
    val latestHoldingForSwipe by rememberUpdatedState(holdingForSwipe)
    val latestTogglePlayback by rememberUpdatedState(onTogglePlayback)
    val playbackEvents = remember { MutableStateFlow(0L) }

    DisposableEffect(active, model) {
        if (!active) return@DisposableEffect onDispose {}
        BackgroundPlaybackBridge.attach(object : BackgroundPlaybackBridge.Listener {
            override fun onTogglePlay() {
                if (model.state.value.preparing) model.cancelPreparation() else latestTogglePlayback()
            }
            override fun onNextEpisode() = model.nextEpisode()
            override fun onPreviousEpisode() = model.previousEpisode()
            override fun onStopBackground() {
                if (model.state.value.preparing) model.cancelPreparation()
                latestPlayback.player?.pause()
                BackgroundPlaybackService.stop()
            }
        })
        onDispose {
            BackgroundPlaybackBridge.attach(null)
            // 宽限 5 秒再停：切集、配置变更、进出画中画都不该让锁屏卡片与悬浮窗瞬间消失。
            BackgroundPlaybackService.stopDeferred()
        }
    }

    DisposableEffect(active, playback.player) {
        val player = playback.player
        if (!active || player == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { playbackEvents.update { it + 1L } }
        }
        player.addListener(listener)
        playbackEvents.update { it + 1L }
        onDispose {
            player.removeListener(listener)
            playbackEvents.update { it + 1L }
        }
    }

    // 后台听剧省电：熄屏 / 完全退到后台时只解码音轨（不进视频解码器），回到前台立刻恢复画面。
    // 同时每秒把真实进度推给 MediaSession，锁屏与超级岛的进度条和时间才会跟着走。
    LaunchedEffect(active, model, playback.player) {
        if (!active || playback.player == null) return@LaunchedEffect
        try {
            while (true) {
                val current = model.state.value
                val player = latestPlayback.player
                if (player != null) {
                    val background = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    val audioOnly = background && current.settings.backgroundPlayback
                    // 是否只解码音轨完全由当前前后台状态推导，并幂等写回播放器：
                    // 不用协程内局部变量记账，否则界面 / 播放器重建后本地记账归零，
                    // 视频轨会一直停留在禁用状态，切到下一集就是“只有声音没有画面”。
                    applyAudioOnlyMode(player, audioOnly)
                    if (audioOnly && current.playerOpen) {
                        val duration = player.duration
                        if (duration > 0L) {
                            runCatching {
                                BackgroundPlaybackService.updateProgress(
                                    positionMs = player.currentPosition.coerceAtLeast(0L),
                                    durationMs = duration,
                                    speed = player.playbackParameters.speed,
                                )
                            }
                        }
                    }
                }
                delay(1_000L)
            }
        } finally {
            // 离开播放页时兜底恢复视频轨，避免禁轨状态被主界面预览或下一集继承。
            latestPlayback.player?.let { applyAudioOnlyMode(it, audioOnly = false) }
        }
    }

    LaunchedEffect(active, model, lifecycle, context) {
        if (!active) return@LaunchedEffect
        var notifiedSeriesId: String? = null
        var sleepTimerPauseToken = model.state.value.settings.sleepTimerPauseToken
        var stoppingForTimer = false
        fun syncPlayback() {
            val current = model.state.value
            val detail = current.series.detail
            val episode = detail?.episodes?.getOrNull(current.episodePosition)
            val player = latestPlayback.player
            if (current.settings.sleepTimerPauseToken != sleepTimerPauseToken) {
                sleepTimerPauseToken = current.settings.sleepTimerPauseToken
                stoppingForTimer = true
            }
            if (stoppingForTimer || !current.settings.backgroundPlayback || !current.playerOpen || detail == null ||
                episode == null || current.playbackError != null) {
                notifiedSeriesId = null
                BackgroundPlaybackService.stop()
                if (player?.playWhenReady != true) stoppingForTimer = false
                return
            }

            val foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            val requestId = current.video?.requestId
            val currentMedia = requestId != null && latestPlayback.matchesRequest(requestId)
            val requestedPlaying = player?.playWhenReady == true ||
                (foreground && latestHoldingForSwipe && latestPlayback.playWhenReady)
            val playing = currentMedia && requestedPlaying && player != null && player.playerError == null &&
                (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
            val pausedInBackground = !foreground && currentMedia && !requestedPlaying &&
                notifiedSeriesId == detail.id && player?.playbackState == Player.STATE_READY
            if (playing || pausedInBackground) {
                notifiedSeriesId = detail.id
                val sleepLabel = current.settings.sleepTimer.badgeText?.let { " · 定时 $it" }.orEmpty()
                BackgroundPlaybackService.sync(
                    context = context,
                    title = detail.title,
                    subtitle = "第 ${episode.index} 集 / 共 ${detail.episodes.size} 集$sleepLabel",
                    playing = playing,
                    hasPrev = current.episodePosition > 0,
                    hasNext = current.episodePosition < detail.episodes.lastIndex,
                    // 熄屏时也要能重建前台服务，否则后台切集后锁屏卡片会永久消失。
                    canStart = true,
                    positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                    durationMs = player?.duration?.takeIf { it > 0L } ?: 0L,
                    speed = player?.playbackParameters?.speed ?: 1f,
                )
            } else {
                // Keep the existing notification through the media handoff and change it when the next source is attached.
                val awaitingMedia = current.resumePlayWhenReady && (current.preparing || (requestId != null && !currentMedia))
                if (notifiedSeriesId != detail.id || !awaitingMedia) {
                    notifiedSeriesId = null
                    BackgroundPlaybackService.stopDeferred()
                }
            }
        }

        // Media progress can arrive from IO even after ON_STOP. Always read ExoPlayer on its main looper.
        withContext(Dispatchers.Main.immediate) {
            combine(model.state, playbackEvents, lifecycle.currentStateFlow) { _, _, _ -> Unit }
                .collect { syncPlayback() }
        }
    }
}
