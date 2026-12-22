package com.myhongguo.android

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.runtime.SideEffect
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EpisodePager(state: HongguoUiState, model: HongguoViewModel, detail: DramaDetail, accountModel: AccountViewModel?,
                         active: Boolean, portraitImmersive: Boolean, onPortraitImmersiveChange: (Boolean) -> Unit,
                         onCommentsLogin: () -> Unit) {
    if (detail.episodes.isEmpty()) return
    val selected = state.episodePosition.coerceIn(detail.episodes.indices)
    val pager = rememberPagerState(initialPage = selected, pageCount = { detail.episodes.size })
    val latestSelected = rememberUpdatedState(selected)
    val landscapeDragScope = rememberCoroutineScope()
    var landscapeDragJob by remember { mutableStateOf<Job?>(null) }
    var landscapeDragUpdates by remember { mutableStateOf<Channel<LandscapeEpisodeDrag>?>(null) }
    val scrollSyncingState = remember { mutableStateOf<Int?>(null) }
    var scrollSyncing by scrollSyncingState
    val showEpisodesState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showEpisodes by showEpisodesState
    val showSpeedState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showSpeed by showSpeedState
    val showQualityState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showQuality by showQualityState
    val showDanmakuState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showDanmaku by showDanmakuState
    val showCommentsState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showComments by showCommentsState
    val dismissComments = { showComments = false }
    val showMoreState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showMore by showMoreState
    val showDownloadPickerState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var showDownloadPicker by showDownloadPickerState
    val moreSubviewState = rememberSaveable(detail.id) { mutableStateOf(PlayerMoreSubview.MAIN) }
    var moreSubview by moreSubviewState
    val allDownloads by model.downloadManager.downloads.collectAsStateWithLifecycle()
    val downloadedEpisodeIds = remember(detail.id, allDownloads) {
        allDownloads.filter { it.series.id == detail.id && it.state == DownloadState.COMPLETED }
            .mapTo(HashSet()) { it.episode.id }
    }
    val latestDownloadedEpisodeIds = rememberUpdatedState(downloadedEpisodeIds)
    val doubleSpeedHeldState = remember(state.video?.requestId) { mutableStateOf(false) }
    var doubleSpeedHeld by doubleSpeedHeldState
    val seekingState = remember(state.video?.requestId) { mutableStateOf(false) }
    var seeking by seekingState
    val seekFractionState = remember(state.video?.requestId) { mutableStateOf<Float?>(null) }
    var seekFraction by seekFractionState
    // 清屏: only the picture remains until a tap or back brings the controls back.
    val cleanScreenState = rememberSaveable(detail.id) { mutableStateOf(false) }
    var cleanScreen by cleanScreenState
    // 竖屏沉浸只保留一个真实状态：portraitImmersive。控制栏隐藏(cleanScreen)必须跟着它一起变，
    // 否则「点空白退出」只改了 cleanScreen，更多设置里的按钮就会显示成还在沉浸。
    // 所有入口（点空白、更多设置按钮、返回键、无操作计时）都走这里，状态永远闭环。
    val applyPortraitImmersive: (Boolean) -> Unit = { on ->
        onPortraitImmersiveChange(on)
        cleanScreen = on
    }
    // Where a sideways drag across the picture began; non-null while that drag moves the progress.
    val dragSeekFromState = remember(state.video?.requestId) { mutableStateOf<Long?>(null) }
    var dragSeekFrom by dragSeekFromState
    val brightnessController = rememberPlayerBrightnessController(active)
    val volumeController = rememberPlayerVolumeController()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Full screen: the drama's details beside the title instead of leaving the player for its page.
    val showInfoState = rememberSaveable(detail.id, landscape) { mutableStateOf(false) }
    var showInfo by showInfoState
    val levelControlState = remember(detail.id, landscape) { mutableStateOf<PlayerLevelControl?>(null) }
    var levelControl by levelControlState
    val holdingLevelControlState = remember(detail.id, landscape) { mutableStateOf<PlayerLevelControl?>(null) }
    var holdingLevelControl by holdingLevelControlState
    val levelPressCountState = remember(detail.id, landscape) { mutableIntStateOf(0) }
    var levelPressCount by levelPressCountState
    val controlLevelState = remember { mutableFloatStateOf(0f) }
    var controlLevel by controlLevelState
    val gestureDensity = LocalDensity.current
    val maxVerticalGestureSpanPx = remember(gestureDensity) { with(gestureDensity) { 360.dp.toPx() } }
    val gestureHudState = remember { mutableStateOf<Pair<LandscapeGestureKind, Float>?>(null) }
    var gestureHud by gestureHudState
    val renderedGestureHudState = remember { mutableStateOf<Pair<LandscapeGestureKind, Float>?>(null) }
    var renderedGestureHud by renderedGestureHudState
    var verticalGestureActive by remember { mutableStateOf(false) }
    var verticalGestureStart by remember { mutableFloatStateOf(0f) }
    var gestureHudToken by remember { mutableIntStateOf(0) }
    if (gestureHud != null) renderedGestureHud = gestureHud

    // Only finger drags move the surface. A picker jump must not slide the last frame
    // off screen or show intermediate pages while the new episode prepares.
    LaunchedEffect(selected, detail.id, state.episodeTransitionToken) {
        if (landscapeDragJob != null || pager.currentPage != selected || pager.settledPage != selected) {
            scrollSyncing = selected
            try {
                landscapeDragJob?.cancelAndJoin()
                pager.scrollToPage(selected)
            } finally {
                scrollSyncing = null
            }
        }
    }
    LaunchedEffect(pager, detail.id, landscape) {
        if (landscape) return@LaunchedEffect
        var userScrollArmed = false
        snapshotFlow { PagerMovement(pager.isScrollInProgress, pager.settledPage, scrollSyncing) }.collect { movement ->
            if (movement.scrolling && movement.synchronizing == null) userScrollArmed = true
            if (!movement.scrolling && userScrollArmed) {
                userScrollArmed = false
                if (movement.synchronizing == null && movement.settled != latestSelected.value)
                    model.playEpisode(movement.settled)
            }
        }
    }

    // The current episode stays attached while the user drags, so its picture slides away with the page instead of
    // vanishing at drag start. Automatic sequential transitions stay attached continuously without waiting on a slide.
    val selectedEpisodeId = detail.episodes[selected].id
    val surfaceHosted = LocalImmersiveSurfaceHosted.current
    val surfaceHandoff = model.immersivePlayback
    val sharedSurface = remember(surfaceHosted, surfaceHandoff, detail.id) {
        surfaceHosted && surfaceHandoff.isSurfaceRoute(detail.id)
    }
    val selectedPageSettled = state.lastTransitionAutomatic || pager.settledPage == selected
    val activeVideo = state.video?.takeIf { selectedPageSettled && it.episodeId == selectedEpisodeId }
    // A temporary drag disables the owner without discarding this request's pause/resume intent.
    val playerPanelOpen = showEpisodes || showSpeed || showQuality || (landscape && showInfo) || showDanmaku || showComments || showMore || showDownloadPicker
    val sheetOpen = playerPanelOpen || levelControl != null
    val holdActive = doubleSpeedHeld && activeVideo != null && !sheetOpen
    // 长按下滑锁定会话倍速，再次下滑解除。
    val speedLocked = state.settings.sessionPlaybackSpeed != null
    val holdSpeed = state.holdPlaybackSpeed
    val lockHintState = remember(detail.id) { mutableStateOf<String?>(null) }
    var lockHint by lockHintState
    LaunchedEffect(lockHint) {
        if (lockHint != null) {
            delay(1_600L)
            lockHint = null
        }
    }
    val playback = rememberVideoPlayback(
        video = activeVideo,
        initialPositionMs = state.resumePositionMs,
        initialPlayWhenReady = state.resumePlayWhenReady,
        model = model,
        enabled = active,
        playbackSpeed = if (holdActive) holdSpeed else state.effectivePlaybackSpeed,
        queuedNextVideo = if (activeVideo != null) state.queuedNextVideo else null,
        autoPlayNext = state.settings.autoPlayNext && !state.settings.sleepTimer.blocksAutoAdvance,
        keepAliveInBackground = state.settings.backgroundPlayback,
    )
    val toggleSpeedLock: () -> Boolean = {
        if (active && doubleSpeedHeld && !sheetOpen && activeVideo != null &&
            playback.player?.isPlaying == true && model.state.value.video?.requestId == activeVideo.requestId
        ) {
            model.togglePlaybackSpeedLock(activeVideo.requestId)
            doubleSpeedHeld = false
            lockHint = if (speedLocked) "已取消倍速锁定" else "已锁定 ${playbackSpeedLabel(holdSpeed)}"
            true
        } else false
    }
    val loadingAllowed = rememberEpisodeLoadingAllowed(
        episodeId = selectedEpisodeId,
        firstFrameRendered = state.firstFrameRendered && state.video?.episodeId == selectedEpisodeId,
        playbackFailed = state.playbackError != null,
        pageSettled = selectedPageSettled && !pager.isScrollInProgress,
    )
    var keepCleanOnPause by remember(activeVideo?.requestId, landscape) { mutableStateOf(false) }
    val togglePlayback = {
        playback.player?.let {
            if (it.playbackState == Player.STATE_ENDED) { it.seekTo(0); it.play() } else if (it.playWhenReady) it.pause() else it.play()
        }
        Unit
    }
    val togglePlaybackFromVideo = {
        keepCleanOnPause = landscape && cleanScreen &&
            playback.player?.let { it.playWhenReady && it.playbackState != Player.STATE_ENDED } == true
        togglePlayback()
    }
    // As in the official app: drag sideways across the picture to move the progress, the time shows in the middle,
    // and the jump happens on release. It shares the seek bar's state, so the bar follows and the pager stays still.
    val seekDrag: (SeekDragPhase, Float) -> Boolean = drag@{ phase, fraction ->
        val duration = playback.durationMs
        when (phase) {
            SeekDragPhase.START -> {
                val player = playback.player ?: return@drag false
                if (activeVideo == null || seeking || !state.firstFrameRendered || duration <= 0 || state.playbackError != null)
                    return@drag false
                dragSeekFrom = player.currentPosition
                seeking = true
                seekFraction = (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
                true
            }
            SeekDragPhase.MOVE -> {
                val from = dragSeekFrom ?: return@drag false
                dragSeekTarget(from, duration, fraction)?.let { seekFraction = it.toFloat() / duration }
                true
            }
            SeekDragPhase.END, SeekDragPhase.CANCEL -> {
                val from = dragSeekFrom
                val video = activeVideo
                val target = if (phase == SeekDragPhase.END && from != null) dragSeekTarget(from, duration, fraction) else null
                if (target != null && video != null && kotlin.math.abs(target - from!!) > 200) {
                    playback.player?.seekTo(target)
                    model.savePosition(video.episodeId, target, video.requestId, duration)
                }
                dragSeekFrom = null
                seeking = false
                seekFraction = null
                true
            }
        }
    }
    val activity = LocalActivity.current
    val context = LocalContext.current
    val lockRequestedState = rememberSaveable(detail.id, landscape) { mutableStateOf(false) }
    var lockRequested by lockRequestedState
    val touchLocked = landscape && lockRequested
    val pip = rememberPlayerPictureInPicture(
        autoEnterEnabled = state.settings.autoPictureInPicture && !state.settings.backgroundPlayback && active && activeVideo != null && !sheetOpen,
        playing = playback.isPlaying, videoWidth = playback.videoWidth, videoHeight = playback.videoHeight,
        onTogglePlay = togglePlayback)
    // The small window shows only the picture.
    val inPip = pip.active
    SyncEpisodeBackgroundPlayback(model, active, playback, pager.isScrollInProgress && scrollSyncing == null, togglePlayback)
    val controlsTimeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        FullScreenControlsMillis, containsIcons = true, containsText = true, containsControls = true,
    ) ?: FullScreenControlsMillis
    val chromeHidden = cleanScreen || holdActive || inPip || touchLocked || showComments
    val levelControlsVisible = landscape && active && !chromeHidden && !playerPanelOpen && !seeking && !verticalGestureActive
    LaunchedEffect(levelControlsVisible) {
        if (!levelControlsVisible) {
            levelControl = null
            holdingLevelControl = null
            levelPressCount = 0
        }
    }
    // 返回键只负责一件事：把沉浸收回来（沉浸时控制栏是隐藏的），再让系统处理返回。
    BackHandler(enabled = (!landscape && portraitImmersive) || cleanScreen) {
        if (!landscape && portraitImmersive) {
            applyPortraitImmersive(false)
            model.showPlayerNotice("已退出竖屏沉浸")
        } else {
            // 横屏只是清屏，不能提示成竖屏沉浸。
            cleanScreen = false
        }
    }
    val onPlayerBack: () -> Unit = {
        if (landscape && backReturnsToPortrait(activity?.requestedOrientation)) {
            activity?.requestPlayerFullScreen(false)
        } else {
            model.closePlayer()
        }
    }
    BackHandler(enabled = landscape && !touchLocked, onBack = onPlayerBack)
    BackHandler(enabled = active && showComments && !inPip, onBack = dismissComments)
    BackHandler(enabled = active && levelControl != null) { levelControl = null }
    LaunchedEffect(landscape) {
        cleanScreen = false
        // 旋转回竖屏不带沉浸进来：横屏的清屏状态不能被当成竖屏沉浸。
        if (!landscape && portraitImmersive) onPortraitImmersiveChange(false)
    }
    LaunchedEffect(landscape, touchLocked, sheetOpen, inPip) {
        if (!landscape || touchLocked || sheetOpen || inPip) {
            verticalGestureActive = false
            gestureHud = null
        }
    }
    LaunchedEffect(verticalGestureActive, gestureHudToken) {
        if (!verticalGestureActive && gestureHud != null) {
            delay(750)
            gestureHud = null
        }
    }
    // In full screen the controls step aside after a few seconds of playback.
    val levelButtonPressing = levelPressCount > 0
    LaunchedEffect(landscape, cleanScreen, playback.isPlaying, seeking, verticalGestureActive, sheetOpen, levelButtonPressing, touchLocked, controlsTimeout) {
        if (landscape && !touchLocked && !cleanScreen && playback.isPlaying && !seeking && !verticalGestureActive && !sheetOpen && !levelButtonPressing) {
            delay(controlsTimeout)
            cleanScreen = true
        }
    }
    // Anything the viewer has to act on brings the controls back: an error, a pause they did not ask for, or an
    // ending with nothing playing next. Pinching while already paused stays clean, since this only runs on a change.
    val endedForGood = playback.ended && !(state.settings.autoPlayNext && selected + 1 < detail.episodes.size)
    LaunchedEffect(playback.playWhenReady, endedForGood, state.playbackError) {
        // 竖屏沉浸也需要让位：暂停、出错、播完都要把控制栏还回来，状态和按钮才是一回事。
        if (!landscape && portraitImmersive &&
            (!playback.playWhenReady || endedForGood || state.playbackError != null)
        ) {
            applyPortraitImmersive(false)
        }
        if ((!playback.playWhenReady && !keepCleanOnPause) || endedForGood || state.playbackError != null) cleanScreen = false
        keepCleanOnPause = false
    }
    // 竖屏无操作自动进入沉浸，时长来自「更多设置 → 竖屏沉浸」（默认 90 秒，可设 0 关闭）。
    // 只挂一个 delay，没有轮询、没有定时器池：
    // 任何会改变交互的状态（切集滑动、弹层、手势、暂停、退出沉浸）都会让这个 effect 取消重建，
    // 于是「点空白退出 → 重新计时」天然成立，播放器不在前台时也不会空转。
    LaunchedEffect(landscape, portraitImmersive, cleanScreen, active, sheetOpen, showComments, seeking, touchLocked,
        inPip, verticalGestureActive, pager.isScrollInProgress, playback.isPlaying, endedForGood, state.playbackError,
        state.settings.portraitImmersiveIdleSeconds) {
        val idleMillis = state.settings.portraitImmersiveIdleSeconds * 1_000L
        if (idleMillis <= 0L) return@LaunchedEffect
        if (landscape || portraitImmersive || cleanScreen || !active || sheetOpen || showComments || seeking ||
            touchLocked || inPip || verticalGestureActive || pager.isScrollInProgress || !playback.isPlaying ||
            endedForGood || state.playbackError != null
        ) return@LaunchedEffect
        delay(idleMillis)
        applyPortraitImmersive(true)
        model.showPlayerNotice("长时间无操作，已进入竖屏沉浸")
    }
    // 暂停与切集保留锁定，退出播放器时由 ViewModel 清理。
    LaunchedEffect(activeVideo?.requestId, playback.playWhenReady, playback.ended, sheetOpen) {
        if (activeVideo == null || !playback.playWhenReady || playback.ended || sheetOpen) doubleSpeedHeld = false
    }
    // Pause while a swipe is in progress (the episode must not end and autoplay mid-drag); a swipe that comes back to
    // the same episode resumes it, a swipe to another episode leaves the release to the settled page change.
    // The hold starts on the drag's first event (not a frame later) and never changes the user's pause intent.
    val hold = rememberUpdatedState(playback.holdForGesture)
    val landscapeEpisodeDrag: (LandscapeEpisodeDrag) -> Boolean = drag@{ event ->
        if (event !is LandscapeEpisodeDrag.Start) {
            return@drag landscapeDragUpdates?.trySend(event)?.isSuccess == true
        }
        if (!active || !landscape || touchLocked || sheetOpen || inPip || seeking || doubleSpeedHeld ||
            scrollSyncing != null || pager.isScrollInProgress || landscapeDragUpdates != null || pager.currentPage != selected
        ) return@drag false

        val updates = Channel<LandscapeEpisodeDrag>(Channel.CONFLATED)
        landscapeDragUpdates = updates
        hold.value(true)
        landscapeDragJob = landscapeDragScope.launch {
            try {
                val deferredDirection = pager.followLandscapeEpisodeDrag(selected, event.translation, updates) { page ->
                    !state.offlinePlayback || detail.episodes[page].id in latestDownloadedEpisodeIds.value
                }
                if (pager.settledPage != selected) model.playEpisode(pager.settledPage)
                else if (state.offlinePlayback) {
                    // Keep offline skipping and end-of-list notices when the adjacent episode is unavailable.
                    if (deferredDirection > 0) model.nextEpisode()
                    else if (deferredDirection < 0) model.previousEpisode()
                }
            } finally {
                updates.close()
                landscapeDragUpdates = null
                landscapeDragJob = null
                if (pager.settledPage == latestSelected.value) hold.value(false)
            }
        }
        true
    }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) hold.value(true) }
    }
    val dragging = pager.isScrollInProgress && scrollSyncing == null
    LaunchedEffect(dragging, playback.player) {
        if (playback.player == null) return@LaunchedEffect
        if (dragging) hold.value(true)
        else if (pager.settledPage == latestSelected.value) hold.value(false)
    }
    // The shared preview may already have painted a frame before we receive the first request.
    val adoptedPicture = remember(detail.id) { sharedSurface && surfaceHandoff.surfaceHasFrame }
    var openingRequestId by remember(detail.id) { mutableStateOf(state.video?.requestId) }
    state.video?.let { if (openingRequestId == null) openingRequestId = it.requestId }
    val showingAdoptedPicture = adoptedPicture && openingRequestId == state.video?.requestId
    var previousEpisodeId by remember { mutableStateOf(selectedEpisodeId) }
    val changedEpisode =
        remember(selectedEpisodeId, state.episodeTransitionToken) { previousEpisodeId != selectedEpisodeId }
    var hasPicture by remember { mutableStateOf(adoptedPicture) }
    val frameReady = state.firstFrameRendered && state.video?.episodeId == selectedEpisodeId
    val failed = state.playbackError != null
    SideEffect {
        previousEpisodeId = selectedEpisodeId
        if (failed) hasPicture = false else if (frameReady) hasPicture = true
    }
    val waitingForEpisode = changedEpisode && !frameReady && !failed
    val switching = dragging || waitingForEpisode
    val keepPicture = showingAdoptedPicture || (hasPicture && (changedEpisode || state.lastTransitionAutomatic))
    val showBlackCover = failed || (!frameReady && !keepPicture)
    val pictureCover = animateFloatAsState(
        targetValue = if (showBlackCover) 1f else 0f,
        animationSpec = tween(if (showBlackCover || state.lastTransitionAutomatic) 0 else 240),
        label = "first_frame_fade",
    )
    // Pin the picture to the visible page for the frame before scrollToPage catches up.
    val videoPage = if (dragging) selected else pager.currentPage
    val view = LocalView.current
    // A sheet owns another window and can reveal system bars or change their icons without resuming the Activity.
    // Orientation and portrait immersive changes are applied by EpisodePlayerScreen.
    var wasSheetOpen by remember(activity, view, active) { mutableStateOf(false) }
    LaunchedEffect(sheetOpen, activity, view, active) {
        val sheetClosed = wasSheetOpen && !sheetOpen
        wasSheetOpen = sheetOpen
        if (active && sheetClosed) activity?.window?.let {
            // 与 hideStatusBarOnly 同源：只有竖屏沉浸成立才隐藏状态栏，弹层收起后不会把状态栏重新露出来。
            applyPlayerSystemBars(WindowCompat.getInsetsController(it, view), landscape,
                !landscape && portraitImmersive)
        }
    }
    val visibleIndex = (if (state.lastTransitionAutomatic && !pager.isScrollInProgress) selected else pager.currentPage)
        .coerceIn(detail.episodes.indices)
    val visibleEpisode = detail.episodes[visibleIndex]
    val favorite = state.chaseFavorites.any { it.entry.card.id == detail.id }
    val following = state.following.firstOrNull { it.card.id == detail.id }
    val toggleFollowing: (() -> Unit)? = if (active && state.followingReady) {
        { model.toggleFollowing(detail) }
    } else null
    val cloudState = accountModel?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(active, cloudState?.message) {
        val msg = cloudState?.message ?: return@LaunchedEffect
        if (active) {
            accountModel.consumeMessage()
            model.showPlayerNotice(msg)
        }
    }
    val favoriteBusy = cloudState?.favoriteBusyIds?.contains(detail.id) == true
    val anyFavorite = favorite || (cloudState?.let { account ->
        account.sessionStatus == AccountSessionStatus.LOGGED_IN && account.favorites.any { it.card.id == detail.id }
    } == true)
    val card = state.series.selectedCard ?: DramaCard(detail.id, detail.title, detail.cover, detail.episodes.size, detail.summary)
    // Both option lists open directly above the corresponding button.
    var playerOrigin by remember { mutableStateOf(Offset.Zero) }
    val pagerHeightPxState = remember { mutableIntStateOf(0) }
    var pagerHeightPx by pagerHeightPxState
    val landscapeVerticalDrag: (LandscapeGestureKind, LandscapeDragPhase, Float) -> Boolean = vertical@{ kind, phase, totalDy ->
        if (!landscape || touchLocked || sheetOpen || inPip) return@vertical false
        when (phase) {
            LandscapeDragPhase.START -> {
                if (seeking || doubleSpeedHeld) return@vertical false
                val start = when (kind) {
                    LandscapeGestureKind.BRIGHTNESS -> brightnessController.readLevel()
                    LandscapeGestureKind.VOLUME -> volumeController.readLevel()
                    LandscapeGestureKind.HORIZONTAL_SEEK, LandscapeGestureKind.SWITCH_EPISODE -> return@vertical false
                }
                verticalGestureStart = start
                verticalGestureActive = true
                gestureHud = kind to start
                true
            }
            LandscapeDragPhase.MOVE -> {
                if (!verticalGestureActive) return@vertical false
                val next = adjustedVerticalGestureLevel(
                    startLevel = verticalGestureStart,
                    totalDy = totalDy,
                    containerHeight = pagerHeightPx.coerceAtLeast(1).toFloat(),
                    maxSpanPx = maxVerticalGestureSpanPx,
                )
                val applied = when (kind) {
                    LandscapeGestureKind.BRIGHTNESS -> brightnessController.applyLevel(next)
                    LandscapeGestureKind.VOLUME -> volumeController.applyLevel(next)
                    LandscapeGestureKind.HORIZONTAL_SEEK, LandscapeGestureKind.SWITCH_EPISODE -> return@vertical false
                }
                gestureHud = kind to applied
                true
            }
            LandscapeDragPhase.END, LandscapeDragPhase.CANCEL -> {
                verticalGestureActive = false
                gestureHudToken++
                true
            }
        }
    }
    val speedAnchorState = remember { mutableStateOf<Rect?>(null) }
    var speedAnchor by speedAnchorState
    val qualityAnchorState = remember { mutableStateOf<Rect?>(null) }
    var qualityAnchor by qualityAnchorState
    val qualityControl = rememberPlayerQualityControl(
        state = state,
        model = model,
        playback = playback,
        activeVideo = activeVideo,
        context = context,
        dramaId = detail.id,
        showQuality = showQualityState,
        showSpeed = showSpeedState,
        qualityAnchor = qualityAnchorState,
    )
    val applyQualitySelection = qualityControl.applyQualitySelection
    val qualityButton = qualityControl.qualityButton

    EpisodePlayerLayout(
        commentsVisible = showComments && active && !inPip,
        transparentVideoStage = sharedSurface,
        onDismissComments = dismissComments,
        modifier = Modifier.clipToBounds().testTag("player_video_stage")
            .onGloballyPositioned {
                playerOrigin = it.positionInRoot()
                pagerHeightPx = it.size.height
            },
        drawer = { drawerModifier ->
            val episode = detail.episodes[selected]
            val commentAccount by model.episodeCommentAccount.collectAsStateWithLifecycle()
            val owner = model.episodeCommentOwner.takeIf { commentAccount.sessionStatus == AccountSessionStatus.LOGGED_IN }
            EpisodeCommentsDrawer(
                seriesId = detail.id,
                episodeId = episode.id,
                episodeNumber = episode.index,
                accountKey = owner,
                onLogin = onCommentsLogin,
                onDismiss = dismissComments,
                modifier = drawerModifier,
                loadPage = { cursor -> model.loadEpisodeComments(detail.id, episode.id, cursor, expectedOwner = owner) },
                sendComment = { text -> model.sendEpisodeComment(detail.id, episode.id, text, expectedOwner = owner) },
            )
        },
    ) { resizingForComments ->
        // Keep the whole frame visible in the reduced comment and picture-in-picture windows.
        EpisodePlayerInteraction(
            state = state,
            detail = detail,
            model = model,
            activeVideo = activeVideo,
            activity = activity,
            playback = playback,
            pager = pager,
            selected = selected,
            videoPage = videoPage,
            waitingForEpisode = waitingForEpisode,
            dragging = dragging,
            loadingAllowed = loadingAllowed,
            chromeHidden = chromeHidden,
            active = active,
            portraitImmersive = portraitImmersive,
            resizingForComments = resizingForComments,
            inPip = inPip,
            landscape = landscape,
            touchLocked = touchLocked,
            sheetOpen = sheetOpen,
            sharedSurface = sharedSurface,
            surfaceHandoff = surfaceHandoff,
            pictureCover = pictureCover,
            applyPortraitImmersive = applyPortraitImmersive,
            seekDrag = seekDrag,
            landscapeVerticalDrag = landscapeVerticalDrag,
            landscapeEpisodeDrag = landscapeEpisodeDrag,
            togglePlayback = togglePlayback,
            togglePlaybackFromVideo = togglePlaybackFromVideo,
            toggleSpeedLock = toggleSpeedLock,
            seekingState = seekingState,
            doubleSpeedHeldState = doubleSpeedHeldState,
            cleanScreenState = cleanScreenState,
            showCommentsState = showCommentsState,
            scrollSyncingState = scrollSyncingState,
            pagerHeightPxState = pagerHeightPxState,
        )

        EpisodePlayerOverlays(
            detail = detail,
            active = active,
            activeVideo = activeVideo,
            card = card,
            pip = pip,
            state = state,
            model = model,
            playback = playback,
            context = context,
            pager = pager,
            selected = selected,
            visibleIndex = visibleIndex,
            visibleEpisode = visibleEpisode,
            landscape = landscape,
            touchLocked = touchLocked,
            chromeHidden = chromeHidden,
            inPip = inPip,
            holdActive = holdActive,
            holdSpeed = holdSpeed,
            sheetOpen = sheetOpen,
            switching = switching,
            speedLocked = speedLocked,
            anyFavorite = anyFavorite,
            favoriteBusy = favoriteBusy,
            onPlayerBack = onPlayerBack,
            showEpisodesState = showEpisodesState,
            showInfoState = showInfoState,
            showMoreState = showMoreState,
            moreSubviewState = moreSubviewState,
            showCommentsState = showCommentsState,
            lockHintState = lockHintState,
            gestureHudState = gestureHudState,
            renderedGestureHudState = renderedGestureHudState,
            dragSeekFromState = dragSeekFromState,
            doubleSpeedHeldState = doubleSpeedHeldState,
            seekFractionState = seekFractionState,
            seekingState = seekingState,
        )

        // Keep the middle and subtitle area clear. Controls occupy only the lower edge of the frame.
        EpisodePlayerControlBar(
            detail = detail,
            state = state,
            model = model,
            playback = playback,
            activity = activity,
            landscape = landscape,
            touchLocked = touchLocked,
            chromeHidden = chromeHidden,
            selected = selected,
            activeVideo = activeVideo,
            togglePlayback = togglePlayback,
            qualityButton = qualityButton,
            seekingState = seekingState,
            seekFractionState = seekFractionState,
            lockRequestedState = lockRequestedState,
            showEpisodesState = showEpisodesState,
            showSpeedState = showSpeedState,
            showQualityState = showQualityState,
            speedAnchorState = speedAnchorState,
        )

        EpisodePlayerPanels(
            detail = detail,
            state = state,
            model = model,
            active = active,
            selected = selected,
            landscape = landscape,
            inPip = inPip,
            touchLocked = touchLocked,
            chromeHidden = chromeHidden,
            sheetOpen = sheetOpen,
            activeVideo = activeVideo,
            pip = pip,
            holdSpeed = holdSpeed,
            following = following,
            downloadedEpisodeIds = downloadedEpisodeIds,
            toggleFollowing = toggleFollowing,
            applyQualitySelection = applyQualitySelection,
            playerOrigin = playerOrigin,
            context = context,
            playback = playback,
            brightnessController = brightnessController,
            volumeController = volumeController,
            controlsTimeout = controlsTimeout,
            levelControlsVisible = levelControlsVisible,
            showSpeedState = showSpeedState,
            showQualityState = showQualityState,
            speedAnchorState = speedAnchorState,
            qualityAnchorState = qualityAnchorState,
            showEpisodesState = showEpisodesState,
            showInfoState = showInfoState,
            showDanmakuState = showDanmakuState,
            showMoreState = showMoreState,
            moreSubviewState = moreSubviewState,
            showDownloadPickerState = showDownloadPickerState,
            cleanScreenState = cleanScreenState,
            controlLevelState = controlLevelState,
            levelControlState = levelControlState,
            holdingLevelControlState = holdingLevelControlState,
            levelPressCountState = levelPressCountState,
            lockRequestedState = lockRequestedState,
        )
    }

    // Portrait keeps bottom sheets; full screen uses the side panels above.
    EpisodePortraitSheets(
        detail = detail,
        state = state,
        model = model,
        selected = selected,
        landscape = landscape,
        active = active,
        showEpisodes = showEpisodes,
        onShowEpisodesChange = { showEpisodes = it },
        showDanmaku = showDanmaku,
        onShowDanmakuChange = { showDanmaku = it },
        showMore = showMore,
        onShowMoreChange = { showMore = it },
        moreSubview = moreSubview,
        onMoreSubviewChange = { moreSubview = it },
        showDownloadPicker = showDownloadPicker,
        onShowDownloadPickerChange = { showDownloadPicker = it },
        following = following,
        toggleFollowing = toggleFollowing,
        downloadedEpisodeIds = downloadedEpisodeIds,
        holdSpeed = holdSpeed,
        pip = pip,
        hasVideo = activeVideo != null,
        portraitImmersive = portraitImmersive,
        applyPortraitImmersive = applyPortraitImmersive,
        applyQualitySelection = applyQualitySelection,
    )
}