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
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Floating panels of the player: quality/speed pickers, landscape side panels and the sleep-lock overlays.
 * Extracted from the episode pager composable to keep the pager file readable.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EpisodePlayerPanels(
    detail: DramaDetail,
    state: HongguoUiState,
    model: HongguoViewModel,
    active: Boolean,
    selected: Int,
    landscape: Boolean,
    inPip: Boolean,
    touchLocked: Boolean,
    chromeHidden: Boolean,
    sheetOpen: Boolean,
    activeVideo: PreparedVideo?,
    pip: PlayerPictureInPicture,
    holdSpeed: Float,
    following: FollowingEntry?,
    downloadedEpisodeIds: Set<String>,
    toggleFollowing: (() -> Unit)?,
    applyQualitySelection: (String) -> Unit,
    playerOrigin: Offset,
    context: android.content.Context,
    playback: VideoPlaybackUi,
    brightnessController: PlayerBrightnessController,
    volumeController: PlayerVolumeController,
    controlsTimeout: Long,
    levelControlsVisible: Boolean,
    showSpeedState: MutableState<Boolean>,
    showQualityState: MutableState<Boolean>,
    speedAnchorState: MutableState<Rect?>,
    qualityAnchorState: MutableState<Rect?>,
    showEpisodesState: MutableState<Boolean>,
    showInfoState: MutableState<Boolean>,
    showDanmakuState: MutableState<Boolean>,
    showMoreState: MutableState<Boolean>,
    moreSubviewState: MutableState<PlayerMoreSubview>,
    showDownloadPickerState: MutableState<Boolean>,
    cleanScreenState: MutableState<Boolean>,
    controlLevelState: MutableFloatState,
    levelControlState: MutableState<PlayerLevelControl?>,
    holdingLevelControlState: MutableState<PlayerLevelControl?>,
    levelPressCountState: MutableIntState,
    lockRequestedState: MutableState<Boolean>,
) {
    var showSpeed by showSpeedState
    var showQuality by showQualityState
    var speedAnchor by speedAnchorState
    var qualityAnchor by qualityAnchorState
    var showEpisodes by showEpisodesState
    var showInfo by showInfoState
    var showDanmaku by showDanmakuState
    var showMore by showMoreState
    var moreSubview by moreSubviewState
    var showDownloadPicker by showDownloadPickerState
    var cleanScreen by cleanScreenState
    var controlLevel by controlLevelState
    var levelControl by levelControlState
    var holdingLevelControl by holdingLevelControlState
    var levelPressCount by levelPressCountState
    var lockRequested by lockRequestedState

        if (showSpeed && !chromeHidden) speedAnchor?.let { anchor ->
            PlaybackOptionPicker(state.effectivePlaybackSpeed, PlaybackSpeeds.asReversed(), anchor, playerOrigin,
                tag = "player_speed", optionName = "倍速", label = ::playbackSpeedLabel,
                onSelect = { model.setPlaybackSpeed(it); showSpeed = false }, onDismiss = { showSpeed = false },
                itemMinHeight = 40.dp)
        }
        if (showQuality && !chromeHidden) qualityAnchor?.let { anchor ->
            PlaybackOptionPicker(state.settings.playbackQuality, PlaybackQualities, anchor, playerOrigin,
                tag = "player_quality", optionName = "清晰度", label = ::playbackQualityLabel,
                onSelect = { quality ->
                    applyQualitySelection(quality)
                    showQuality = false
                }, onDismiss = { showQuality = false }, itemMinHeight = 48.dp)
        }

        PlayerSidePanel(visible = landscape && showEpisodes, onDismiss = { showEpisodes = false }, tag = "player_episode_panel") {
            EpisodeChooser(detail, selected, Modifier.weight(1f), downloadedEpisodeIds = downloadedEpisodeIds,
                following = following != null, onToggleFollowing = toggleFollowing,
                newAfter = following?.baseline) { index ->
                showEpisodes = false
                model.playEpisode(index)
            }
        }
        PlayerSidePanel(visible = landscape && showInfo, onDismiss = { showInfo = false }, tag = "player_info_panel", fromStart = true) {
            DramaInfo(detail, selected, Modifier.weight(1f), onEpisodes = { showInfo = false; showEpisodes = true })
        }
        // 弹幕设置：右侧面板不压暗画面，改参数时还能看清弹幕本身的变化。
        PlayerSidePanel(visible = landscape && showDanmaku, onDismiss = { showDanmaku = false },
            tag = "player_danmaku_side", dim = false) {
            DanmakuSettingsPanel(state.settings.danmaku, model::setDanmaku)
        }
        PlayerSidePanel(visible = landscape && showMore, onDismiss = { showMore = false; moreSubview = PlayerMoreSubview.MAIN },
            tag = "player_more_side") {
            PlayerMoreContent(
                state = state,
                holdSpeed = holdSpeed,
                pipSupported = pip.supported && activeVideo != null,
                portraitImmersive = false,
                isPortrait = false,
                subview = moreSubview,
                onSubviewChange = { moreSubview = it },
                onSelectAspectMode = model::setPlayerAspectMode,
                onSelectQuality = applyQualitySelection,
                onSelectSpeed = model::setPlaybackSpeed,
                onToggleBackgroundPlayback = { model.setBackgroundPlayback(!state.settings.backgroundPlayback) },
                onToggleAutoPlayNext = { model.setAutoPlayNext(!state.settings.autoPlayNext) },
                onEnterPiP = {
                    if (!pip.enter()) Toast.makeText(context, "系统未允许小窗播放，可在系统设置中为本应用开启画中画", Toast.LENGTH_LONG).show()
                },
                onCleanScreen = { cleanScreen = true },
                onSleepTimerOff = { model.setSleepTimerOff() },
                onSleepTimerEndOfEpisode = { model.setSleepTimerEndOfEpisode() },
                onSleepTimerPreset = { model.setSleepTimerPresetMinutes(it) },
                onSleepTimerCustomDuration = { h, m -> model.setSleepTimerCustomDuration(h, m) },
                onSleepTimerCustomClock = { h, m -> model.setSleepTimerCustomClock(h, m) },
                onSleepTimerFinishEpisodeChange = { model.setSleepTimerFinishCurrentEpisode(it) },
                onChangeDanmaku = model::setDanmaku,
                downloadedCount = downloadedEpisodeIds.size,
                onOpenDownload = { showDownloadPicker = true },
                onDismiss = { showMore = false; moreSubview = PlayerMoreSubview.MAIN },
            )
        }

        if (active && landscape && !inPip && touchLocked && !sheetOpen) {
            LockedPlayerOverlay(controlsTimeout, onUnlock = {
                lockRequested = false
                cleanScreen = false
            })
        }
        if (active && landscape) {
            if (levelControlsVisible && levelControl != null) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { levelControl = null } })
            }
            AnimatedVisibility(
                visible = levelControlsVisible,
                modifier = Modifier.align(Alignment.Center),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
            ) {
                PlayerLevelControls(
                    openControl = levelControl,
                    level = controlLevel,
                    holdingControl = holdingLevelControl,
                    onToggle = { control ->
                        holdingLevelControl = null
                        if (levelControl == control) {
                            levelControl = null
                        } else {
                            controlLevel = when (control) {
                                PlayerLevelControl.BRIGHTNESS -> brightnessController.readLevel()
                                PlayerLevelControl.VOLUME -> volumeController.readLevel()
                            }
                            levelControl = control
                        }
                    },
                    onHoldStart = { control ->
                        val initial = when (control) {
                            PlayerLevelControl.BRIGHTNESS -> brightnessController.readLevel()
                            PlayerLevelControl.VOLUME -> volumeController.readLevel()
                        }
                        controlLevel = initial
                        levelControl = control
                        holdingLevelControl = control
                        initial
                    },
                    onLevelChange = { control, level ->
                        controlLevel = when (control) {
                            PlayerLevelControl.BRIGHTNESS -> brightnessController.applyLevel(level)
                            PlayerLevelControl.VOLUME -> volumeController.applyLevel(level)
                        }
                    },
                    onHoldEnd = { control, didDrag, wasOpenAtDown ->
                        if (holdingLevelControl == control) holdingLevelControl = null
                        if (didDrag) {
                            if (levelControl == control) levelControl = null
                        } else if (wasOpenAtDown && levelControl == control) {
                            levelControl = null
                        }
                    },
                    onPressingChange = { pressed ->
                        levelPressCount = (levelPressCount + if (pressed) 1 else -1).coerceAtLeast(0)
                    },
                )
            }
        }
}
