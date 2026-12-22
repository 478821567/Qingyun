package com.myhongguo.android

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel
import com.myhongguo.android.danmaku.DanmakuOverlay
import com.myhongguo.android.danmaku.DanmakuPrefs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Video stage interaction layer of the player: surface sizing, pointer gestures and gesture hand-off.
 * Extracted from the episode pager composable to keep the pager file readable.
 */
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EpisodePlayerInteraction(
    state: HongguoUiState,
    detail: DramaDetail,
    model: HongguoViewModel,
    activeVideo: PreparedVideo?,
    activity: Activity?,
    playback: VideoPlaybackUi,
    pager: PagerState,
    selected: Int,
    videoPage: Int,
    waitingForEpisode: Boolean,
    dragging: Boolean,
    loadingAllowed: Boolean,
    chromeHidden: Boolean,
    active: Boolean,
    portraitImmersive: Boolean,
    resizingForComments: Boolean,
    inPip: Boolean,
    landscape: Boolean,
    touchLocked: Boolean,
    sheetOpen: Boolean,
    sharedSurface: Boolean,
    surfaceHandoff: ImmersivePlaybackHandoff,
    pictureCover: State<Float>,
    applyPortraitImmersive: (Boolean) -> Unit,
    seekDrag: (SeekDragPhase, Float) -> Boolean,
    landscapeVerticalDrag: (LandscapeGestureKind, LandscapeDragPhase, Float) -> Boolean,
    landscapeEpisodeDrag: (LandscapeEpisodeDrag) -> Boolean,
    togglePlayback: () -> Unit,
    togglePlaybackFromVideo: () -> Unit,
    toggleSpeedLock: () -> Boolean,
    seekingState: MutableState<Boolean>,
    doubleSpeedHeldState: MutableState<Boolean>,
    cleanScreenState: MutableState<Boolean>,
    showCommentsState: MutableState<Boolean>,
    scrollSyncingState: MutableState<Int?>,
    pagerHeightPxState: MutableIntState,
) {
    var seeking by seekingState
    var doubleSpeedHeld by doubleSpeedHeldState
    var cleanScreen by cleanScreenState
    var showComments by showCommentsState
    var scrollSyncing by scrollSyncingState
    var pagerHeightPx by pagerHeightPxState

        val aspectMode = if (inPip || resizingForComments) PlayerAspectMode.FIT else state.settings.playerAspectMode
        // One persistent surface across the drama; moves with the active page during manual drags and stays
        // completely untouched during automatic sequential连播.
        if (playback.player != null) {
            val shouldTrackViewport = sharedSurface && active &&
                (resizingForComments || pager.isScrollInProgress || pager.currentPage != videoPage)
            if (sharedSurface && active && !shouldTrackViewport) {
                SideEffect { surfaceHandoff.updateSurfaceViewport(playback.player, null, aspectMode) }
            }
            val placement = Modifier.fillMaxSize().offset {
                val offsetPages = if (dragging) (videoPage - pager.currentPage) - pager.currentPageOffsetFraction else 0f
                val y = if (pagerHeightPx > 0) (offsetPages * pagerHeightPx).roundToInt() else 0
                IntOffset(0, y)
            }.then(if (shouldTrackViewport) Modifier.onGloballyPositioned { coordinates ->
                val topLeft = coordinates.positionInRoot()
                val bottomRight = coordinates.localToRoot(Offset(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
                surfaceHandoff.updateSurfaceViewport(playback.player, Rect(topLeft, bottomRight), aspectMode)
            } else Modifier)
            Box(placement) {
                if (!sharedSurface) VideoSurface(playback, Modifier.fillMaxSize(), keepContentOnReset = true, aspectMode = aspectMode)
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = pictureCover.value }.background(Color.Black))
            }
        }
        // Keep landscape touch coordinates fixed while the pager carries the active picture away.
        val landscapeInteraction = landscape && !showComments && !touchLocked && activeVideo != null && playback.player != null
        PlayerInteractionLayer(
            modifier = if (landscapeInteraction) Modifier.testTag("player_toggle") else Modifier,
            available = landscapeInteraction,
            enabled = active && !sheetOpen && !inPip,
            onTap = { cleanScreen = !cleanScreen },
            onDoubleTap = { togglePlaybackFromVideo() },
            onHoldSpeedChange = { holding -> doubleSpeedHeld = holding && playback.isPlaying && !sheetOpen },
            onHoldSwipeDown = toggleSpeedLock,
            tapLabel = if (playback.playWhenReady && !playback.ended) "暂停" else "播放",
            onAccessibilityClick = togglePlaybackFromVideo,
            accessibilityActions = listOf(
                (if (cleanScreen) "显示控制栏" else "隐藏控制栏") to { cleanScreen = !cleanScreen },
            ),
            onSeekDrag = seekDrag,
            landscapeGestures = state.settings.playerGestures,
            onLandscapeVerticalDrag = landscapeVerticalDrag,
            onLandscapeEpisodeDrag = landscapeEpisodeDrag,
        ) {
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize().testTag("episode_pager"),
                key = { detail.episodes[it].id }, beyondViewportPageCount = 1,
                userScrollEnabled = active && scrollSyncing == null && !sheetOpen && !seeking &&
                    !landscape && !inPip) { page ->
                val isVideoPage = page == videoPage
                Box(Modifier.fillMaxSize().then(if (isVideoPage) Modifier else Modifier.background(Color.Black))
                    .testTag("episode_page_$page"), Alignment.Center) {
                    if (isVideoPage && activeVideo != null && playback.player != null) {
                        // 弹幕在画面之上、透明交互层之下：开关和设置都不影响单击、双击与横滑手势。
                        // 位置只跟顶栏和状态栏有关，竖屏从标题下方开始，横屏贴顶部，底部信息区不受影响。
                        if (!state.offlinePlayback && state.settings.danmaku.enabled && !inPip) {
                            // 弹幕带按页面高度取占比，从顶栏下方开始铺：竖屏放横向视频时上方是黑边，
                            // 弹幕就落在这块空区里，不会被框进画面里一条窄带；横屏无顶栏，直接贴顶。
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                // 播放页是满屏绘制（含状态栏区域），顶栏「第 N 集 / 共 M 集」大约占到 88dp，
                                // 弹幕带从它下方起步：竖屏横向视频时正好落进上方黑边里，竖屏竖视频则贴着标题下方。
                                val headerPad = when {
                                    landscape -> 5.dp
                                    showComments -> WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 5.dp
                                    else -> 80.dp
                                }
                                // 竖屏底部改为红果极简选集条 + 细进度条 + 剧名，留白收紧至 112dp。
                                val footerPad = if (landscape || showComments) 0.dp else 112.dp
                                val bandHeight = ((maxHeight - headerPad - footerPad) *
                                    DanmakuPrefs.coverageFraction(state.settings.danmaku.coverage)).coerceAtLeast(0.dp)
                                if (bandHeight > 0.dp) {
                                    // 行距固定，最后一行可能多顶出半行，所以视图要比带子再高 0.6 行，
                                    // 否则多出来的那一行会被自身边界裁掉；多出的部分透明、不挡操作。
                                    val density = LocalDensity.current
                                    val bandPx = with(density) { bandHeight.toPx() }
                                    val slackPx = with(density) {
                                        (18.dp * DanmakuPrefs.fontScale(state.settings.danmaku.font)).toPx() * 0.8f
                                    }
                                    DanmakuOverlay(seriesId = detail.id, episodeId = detail.episodes[selected].id,
                                        durationMs = playback.durationMs, player = playback.player, settings = state.settings.danmaku,
                                        bandHeightPx = bandPx,
                                        modifier = Modifier.fillMaxWidth()
                                            .height(with(density) { (bandPx + slackPx).toDp() })
                                            .align(Alignment.TopCenter).offset(y = headerPad))
                                }
                            }
                        }
                        // Normal portrait swipes belong to the pager. Hold first to scrub the picture.
                        if (!landscape && !showComments && !touchLocked) PlayerInteractionLayer(modifier = Modifier.fillMaxSize().testTag("player_toggle"),
                            enabled = !sheetOpen && !inPip, onTap = { applyPortraitImmersive(!portraitImmersive) },
                            onDoubleTap = { togglePlaybackFromVideo() },
                            onHoldSpeedChange = { holding ->
                                // Holding a paused video must not resume it or change the saved speed.
                                doubleSpeedHeld = holding && playback.isPlaying && !sheetOpen
                            },
                            onHoldSwipeDown = toggleSpeedLock,
                            tapLabel = if (playback.playWhenReady && !playback.ended) "暂停" else "播放",
                            onAccessibilityClick = togglePlaybackFromVideo,
                            accessibilityActions = listOf(
                                (if (portraitImmersive) "退出竖屏沉浸" else "进入竖屏沉浸") to
                                    { applyPortraitImmersive(!portraitImmersive) },
                            ), onSeekDrag = seekDrag)
                        // A drag starting on this button must still reach the parent episode pager.
                        if (!landscape && !chromeHidden && state.firstFrameRendered && state.playbackError == null &&
                            !pager.isScrollInProgress && isLandscapeVideo(playback.videoWidth, playback.videoHeight)
                        ) BoxWithConstraints(Modifier.fillMaxSize()) {
                            val top =
                                fullScreenButtonTop(maxWidth.value, maxHeight.value, playback.videoWidth, playback.videoHeight, 14f)
                            FullScreenWatchButton(onClick = { activity?.requestPlayerFullScreen(true) },
                                overPicture = aspectMode == PlayerAspectMode.ZOOM,
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = top.dp))
                        }
                    }
                    when {
                        // The small window shows only the picture, or a small spinner while the next one loads.
                        inPip -> if (isVideoPage && loadingAllowed && (state.preparing || playback.player == null || (playback.isBuffering && playback.playWhenReady)))
                            CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                        // While dragging, the incoming page has no decoder yet. Once settled, keep
                        // the previous frame and delay the spinner for fast switches.
                        !isVideoPage -> if (dragging) EpisodePlaceholder(detail.episodes[page].index)
                        waitingForEpisode -> if (loadingAllowed) EpisodePlaceholder(detail.episodes[page].index)
                        dragging || seeking -> Unit
                        // Only the picture while it can show; loading with no picture and errors still appear.
                        chromeHidden && !state.preparing && activeVideo != null && playback.player != null && state.playbackError == null -> Unit
                        state.playbackError != null -> Column(Modifier.padding(horizontal = 34.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(state.playbackError.orEmpty(), color = Color.White, fontSize = 14.sp, lineHeight = 23.sp,
                                modifier = Modifier.testTag("media_status"))
                            if (!touchLocked) Button(onClick = model::retryPlayback, modifier = Modifier.testTag("retry_playback"), shape = RoundedCornerShape(13.dp)) { Text("重新播放") }
                        }
                        state.preparing || (activeVideo != null && playback.player == null) || (playback.isBuffering && playback.playWhenReady) -> if (loadingAllowed) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(13.dp)) {
                                CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 2.dp)
                                val loadingText = when {
                                    state.preparing && state.offlinePlayback -> "正在读取下载文件"
                                    state.preparing -> preparationLabel(state.preparationStage)
                                    else -> "正在缓冲"
                                }
                                Text(loadingText, color = Color.White.copy(alpha = .85f), fontSize = 12.sp,
                                    modifier = Modifier.testTag("media_status"))
                                if (state.preparing && !touchLocked) TextButton(onClick = { model.closePlayer() }) { Text(if (state.playerReturnsToDetail) "返回详情" else "返回", color = Color.White.copy(alpha = .75f)) }
                            }
                        }
                        activeVideo != null && playback.player != null && (!playback.playWhenReady || playback.ended) -> {
                            IconButton(onClick = togglePlayback, modifier = Modifier.size(84.dp).testTag("player_resume")
                                .semantics { contentDescription = if (playback.ended) "重新播放" else "继续播放" }) {
                                RoundedPlayIcon(size = 64.dp)
                            }
                        }
                    }
                }
            }
        }
}
