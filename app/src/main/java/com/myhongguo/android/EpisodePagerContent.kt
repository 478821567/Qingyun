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
    val cards = rememberEpisodePagerCards(
        state = state, model = model,
        detail = detail, pager = pager,
        selected = selected, active = active,
        accountModel = accountModel,
    )
    val downloadedEpisodeIds = cards.downloadedEpisodeIds
    val latestDownloadedEpisodeIds = cards.latestDownloadedEpisodeIds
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
    val verticalGestureActiveState = remember { mutableStateOf(false) }
    var verticalGestureActive by verticalGestureActiveState
    val verticalGestureStartState = remember { mutableFloatStateOf(0f) }
    var verticalGestureStart by verticalGestureStartState
    val gestureHudTokenState = remember { mutableIntStateOf(0) }
    var gestureHudToken by gestureHudTokenState
    if (gestureHud != null) renderedGestureHud = gestureHud

    // Only finger drags move the surface. A picker jump must not slide the last frame
    // off screen or show intermediate pages while the new episode prepares.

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
    val playback = rememberVideoPlayback(
        video = activeVideo, initialPositionMs = state.resumePositionMs,
        initialPlayWhenReady = state.resumePlayWhenReady, model = model,
        enabled = active, playbackSpeed = if (holdActive) holdSpeed else state.effectivePlaybackSpeed,
        queuedNextVideo = if (activeVideo != null) state.queuedNextVideo else null,
        autoPlayNext = state.settings.autoPlayNext && !state.settings.sleepTimer.blocksAutoAdvance,
        keepAliveInBackground = state.settings.backgroundPlayback,
    )
    val loadingAllowed = rememberEpisodeLoadingAllowed(
        episodeId = selectedEpisodeId,
        firstFrameRendered = state.firstFrameRendered && state.video?.episodeId == selectedEpisodeId,
        playbackFailed = state.playbackError != null, pageSettled = selectedPageSettled && !pager.isScrollInProgress,
    )
    val keepCleanOnPauseState = remember(activeVideo?.requestId, landscape) { mutableStateOf(false) }
    val speedLock = rememberSpeedLockControl(
        active = active, landscape = landscape,
        sheetOpen = sheetOpen, cleanScreen = cleanScreen,
        doubleSpeedHeldState = doubleSpeedHeldState, keepCleanOnPauseState = keepCleanOnPauseState,
        speedLocked = speedLocked, holdSpeed = holdSpeed,
        activeVideo = activeVideo, playback = playback,
        model = model, detailId = detail.id,
    )
    val lockHintState = speedLock.lockHintState
    val lockHint = speedLock.lockHint
    val toggleSpeedLock = speedLock.toggleSpeedLock
    val togglePlayback = speedLock.togglePlayback
    val togglePlaybackFromVideo = speedLock.togglePlaybackFromVideo
    var keepCleanOnPause by keepCleanOnPauseState
    val seekDrag = rememberSeekDrag(
        playback = playback, activeVideo = activeVideo,
        state = state, model = model,
        seekingState = seekingState, seekFractionState = seekFractionState,
        dragSeekFromState = dragSeekFromState,
    )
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
    val landscapeDrag = rememberLandscapeDragControl(
        active = active, landscape = landscape,
        touchLocked = touchLocked, sheetOpen = sheetOpen,
        inPip = inPip, seeking = seeking,
        doubleSpeedHeld = doubleSpeedHeld, pager = pager,
        selected = selected, latestSelected = latestSelected,
        detail = detail, state = state,
        model = model, playback = playback,
        latestDownloadedEpisodeIds = latestDownloadedEpisodeIds, scrollSyncingState = scrollSyncingState,
    )
    val landscapeEpisodeDrag = landscapeDrag.drag
    val dragging = landscapeDrag.dragging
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
    val endedForGood = rememberEpisodePagerEffects(
        landscape = landscape, touchLocked = touchLocked,
        sheetOpen = sheetOpen, inPip = inPip,
        seeking = seeking, showComments = showComments,
        active = active, portraitImmersive = portraitImmersive,
        controlsTimeout = controlsTimeout, levelPressCount = levelPressCount,
        gestureHudToken = gestureHudToken, activeVideoRequestId = activeVideo?.requestId,
        playback = playback, state = state,
        pager = pager, model = model,
        detail = detail, selected = selected,
        applyPortraitImmersive = applyPortraitImmersive, onPortraitImmersiveChange = onPortraitImmersiveChange,
        cleanScreenState = cleanScreenState, keepCleanOnPauseState = keepCleanOnPauseState,
        verticalGestureActiveState = verticalGestureActiveState, gestureHudState = gestureHudState,
        doubleSpeedHeldState = doubleSpeedHeldState,
    )
    // Pause while a swipe is in progress (the episode must not end and autoplay mid-drag); a swipe that comes back to
    // the same episode resumes it, a swipe to another episode leaves the release to the settled page change.
    // The hold starts on the drag's first event (not a frame later) and never changes the user's pause intent.
    val frame = rememberEpisodePagerFrameState(
        detailId = detail.id, selectedEpisodeId = selectedEpisodeId,
        state = state, pager = pager,
        selected = selected, dragging = dragging,
        sharedSurface = sharedSurface, surfaceHandoff = surfaceHandoff,
    )
    val showingAdoptedPicture = frame.showingAdoptedPicture
    val waitingForEpisode = frame.waitingForEpisode
    val switching = dragging || waitingForEpisode
    val frameReady = frame.frameReady
    val failed = frame.failed
    val keepPicture = frame.keepPicture
    val showBlackCover = frame.showBlackCover
    val pictureCover = frame.pictureCover
    val videoPage = frame.videoPage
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
    val visibleIndex = cards.visibleIndex
    val visibleEpisode = cards.visibleEpisode
    val favorite = cards.favorite
    val following = cards.following
    val toggleFollowing = cards.toggleFollowing
    val favoriteBusy = cards.favoriteBusy
    val anyFavorite = cards.anyFavorite
    val card = cards.card
    // Both option lists open directly above the corresponding button.
    var playerOrigin by remember { mutableStateOf(Offset.Zero) }
    val pagerHeightPxState = remember { mutableIntStateOf(0) }
    var pagerHeightPx by pagerHeightPxState
    val landscapeVerticalDrag = rememberLandscapeVerticalDrag(
        landscape = landscape, touchLocked = touchLocked,
        sheetOpen = sheetOpen, inPip = inPip,
        seeking = seeking, doubleSpeedHeld = doubleSpeedHeld,
        pagerHeightPx = pagerHeightPx, maxSpanPx = maxVerticalGestureSpanPx,
        brightnessController = brightnessController, volumeController = volumeController,
        verticalGestureActive = verticalGestureActiveState, verticalGestureStart = verticalGestureStartState,
        gestureHud = gestureHudState, gestureHudToken = gestureHudTokenState,
    )
    val speedAnchorState = remember { mutableStateOf<Rect?>(null) }
    var speedAnchor by speedAnchorState
    val qualityAnchorState = remember { mutableStateOf<Rect?>(null) }
    var qualityAnchor by qualityAnchorState
    val qualityControl = rememberPlayerQualityControl(
        state = state, model = model,
        playback = playback, activeVideo = activeVideo,
        context = context, dramaId = detail.id,
        showQuality = showQualityState, showSpeed = showSpeedState,
        qualityAnchor = qualityAnchorState,
    )
    val applyQualitySelection = qualityControl.applyQualitySelection
    val qualityButton = qualityControl.qualityButton

    EpisodePlayerLayout(
        commentsVisible = showComments && active && !inPip, transparentVideoStage = sharedSurface,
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
                seriesId = detail.id, episodeId = episode.id,
                episodeNumber = episode.index, accountKey = owner,
                onLogin = onCommentsLogin, onDismiss = dismissComments,
                modifier = drawerModifier,
                loadPage = { cursor -> model.loadEpisodeComments(detail.id, episode.id, cursor, expectedOwner = owner) },
                sendComment = { text -> model.sendEpisodeComment(detail.id, episode.id, text, expectedOwner = owner) },
            )
        },
    ) { resizingForComments ->
        // Keep the whole frame visible in the reduced comment and picture-in-picture windows.
        EpisodePlayerInteraction(
            state = state, detail = detail,
            model = model, activeVideo = activeVideo,
            activity = activity, playback = playback,
            pager = pager, selected = selected,
            videoPage = videoPage, waitingForEpisode = waitingForEpisode,
            dragging = dragging, loadingAllowed = loadingAllowed,
            chromeHidden = chromeHidden, active = active,
            portraitImmersive = portraitImmersive, resizingForComments = resizingForComments,
            inPip = inPip, landscape = landscape,
            touchLocked = touchLocked, sheetOpen = sheetOpen,
            sharedSurface = sharedSurface, surfaceHandoff = surfaceHandoff,
            pictureCover = pictureCover, applyPortraitImmersive = applyPortraitImmersive,
            seekDrag = seekDrag, landscapeVerticalDrag = landscapeVerticalDrag,
            landscapeEpisodeDrag = landscapeEpisodeDrag, togglePlayback = togglePlayback,
            togglePlaybackFromVideo = togglePlaybackFromVideo, toggleSpeedLock = toggleSpeedLock,
            seekingState = seekingState, doubleSpeedHeldState = doubleSpeedHeldState,
            cleanScreenState = cleanScreenState, showCommentsState = showCommentsState,
            scrollSyncingState = scrollSyncingState, pagerHeightPxState = pagerHeightPxState,
        )

        EpisodePlayerOverlays(
            detail = detail, active = active,
            activeVideo = activeVideo, card = card,
            pip = pip, state = state,
            model = model, playback = playback,
            context = context, pager = pager,
            selected = selected, visibleIndex = visibleIndex,
            visibleEpisode = visibleEpisode, landscape = landscape,
            touchLocked = touchLocked, chromeHidden = chromeHidden,
            inPip = inPip, holdActive = holdActive,
            holdSpeed = holdSpeed, sheetOpen = sheetOpen,
            switching = switching, speedLocked = speedLocked,
            anyFavorite = anyFavorite, favoriteBusy = favoriteBusy,
            onPlayerBack = onPlayerBack, showEpisodesState = showEpisodesState,
            showInfoState = showInfoState, showMoreState = showMoreState,
            moreSubviewState = moreSubviewState, showCommentsState = showCommentsState,
            lockHintState = lockHintState, gestureHudState = gestureHudState,
            renderedGestureHudState = renderedGestureHudState, dragSeekFromState = dragSeekFromState,
            doubleSpeedHeldState = doubleSpeedHeldState, seekFractionState = seekFractionState,
            seekingState = seekingState,
        )

        // Keep the middle and subtitle area clear. Controls occupy only the lower edge of the frame.
        EpisodePlayerControlBar(
            detail = detail, state = state,
            model = model, playback = playback,
            activity = activity, landscape = landscape,
            touchLocked = touchLocked, chromeHidden = chromeHidden,
            selected = selected, activeVideo = activeVideo,
            togglePlayback = togglePlayback, qualityButton = qualityButton,
            seekingState = seekingState, seekFractionState = seekFractionState,
            lockRequestedState = lockRequestedState, showEpisodesState = showEpisodesState,
            showSpeedState = showSpeedState, showQualityState = showQualityState,
            speedAnchorState = speedAnchorState,
        )

        EpisodePlayerPanels(
            detail = detail, state = state,
            model = model, active = active,
            selected = selected, landscape = landscape,
            inPip = inPip, touchLocked = touchLocked,
            chromeHidden = chromeHidden, sheetOpen = sheetOpen,
            activeVideo = activeVideo, pip = pip,
            holdSpeed = holdSpeed, following = following,
            downloadedEpisodeIds = downloadedEpisodeIds, toggleFollowing = toggleFollowing,
            applyQualitySelection = applyQualitySelection, playerOrigin = playerOrigin,
            context = context, playback = playback,
            brightnessController = brightnessController, volumeController = volumeController,
            controlsTimeout = controlsTimeout, levelControlsVisible = levelControlsVisible,
            showSpeedState = showSpeedState, showQualityState = showQualityState,
            speedAnchorState = speedAnchorState, qualityAnchorState = qualityAnchorState,
            showEpisodesState = showEpisodesState, showInfoState = showInfoState,
            showDanmakuState = showDanmakuState, showMoreState = showMoreState,
            moreSubviewState = moreSubviewState, showDownloadPickerState = showDownloadPickerState,
            cleanScreenState = cleanScreenState, controlLevelState = controlLevelState,
            levelControlState = levelControlState, holdingLevelControlState = holdingLevelControlState,
            levelPressCountState = levelPressCountState, lockRequestedState = lockRequestedState,
        )
    }

    // Portrait keeps bottom sheets; full screen uses the side panels above.
    EpisodePortraitSheets(
        detail = detail, state = state,
        model = model, selected = selected,
        landscape = landscape, active = active,
        showEpisodes = showEpisodes, onShowEpisodesChange = { showEpisodes = it },
        showDanmaku = showDanmaku, onShowDanmakuChange = { showDanmaku = it },
        showMore = showMore, onShowMoreChange = { showMore = it },
        moreSubview = moreSubview, onMoreSubviewChange = { moreSubview = it },
        showDownloadPicker = showDownloadPicker, onShowDownloadPickerChange = { showDownloadPicker = it },
        following = following, toggleFollowing = toggleFollowing,
        downloadedEpisodeIds = downloadedEpisodeIds, holdSpeed = holdSpeed,
        pip = pip, hasVideo = activeVideo != null,
        portraitImmersive = portraitImmersive, applyPortraitImmersive = applyPortraitImmersive,
        applyQualitySelection = applyQualitySelection,
    )
}