package com.myhongguo.android

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * 播放器的界面自动收起与竖屏沉浸副作用：控制栏计时收起、长时间无操作进入沉浸、手势残留清理。
 *
 * @return 当前是否「彻底播完且不会自动续播」，调用方仍需用它做按钮状态判断。
 */
@Composable
internal fun rememberEpisodePagerEffects(
    landscape: Boolean,
    touchLocked: Boolean,
    sheetOpen: Boolean,
    inPip: Boolean,
    seeking: Boolean,
    showComments: Boolean,
    active: Boolean,
    portraitImmersive: Boolean,
    controlsTimeout: Long,
    levelPressCount: Int,
    gestureHudToken: Int,
    activeVideoRequestId: Long?,
    playback: VideoPlaybackUi,
    state: HongguoUiState,
    pager: PagerState,
    model: HongguoViewModel,
    detail: DramaDetail,
    selected: Int,
    applyPortraitImmersive: (Boolean) -> Unit,
    onPortraitImmersiveChange: (Boolean) -> Unit,
    cleanScreenState: MutableState<Boolean>,
    keepCleanOnPauseState: MutableState<Boolean>,
    verticalGestureActiveState: MutableState<Boolean>,
    gestureHudState: MutableState<Pair<LandscapeGestureKind, Float>?>,
    doubleSpeedHeldState: MutableState<Boolean>,
): Boolean {
    var cleanScreen by cleanScreenState
    var keepCleanOnPause by keepCleanOnPauseState
    var verticalGestureActive by verticalGestureActiveState
    var gestureHud by gestureHudState
    var doubleSpeedHeld by doubleSpeedHeldState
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
    LaunchedEffect(
        landscape,
        cleanScreen,
        playback.isPlaying,
        seeking,
        verticalGestureActive,
        sheetOpen,
        levelButtonPressing,
        touchLocked,
        controlsTimeout,
    ) {
        if (landscape && !touchLocked && !cleanScreen && playback.isPlaying && !seeking && !verticalGestureActive &&
            !sheetOpen && !levelButtonPressing
        ) {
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
        if ((!playback.playWhenReady && !keepCleanOnPause) || endedForGood || state.playbackError != null) {
            cleanScreen = false
        }
        keepCleanOnPause = false
    }
    // 竖屏无操作自动进入沉浸，时长来自「更多设置 → 竖屏沉浸」（默认 90 秒，可设 0 关闭）。
    // 只挂一个 delay，没有轮询、没有定时器池：
    // 任何会改变交互的状态（切集滑动、弹层、手势、暂停、退出沉浸）都会让这个 effect 取消重建，
    // 于是「点空白退出 → 重新计时」天然成立，播放器不在前台时也不会空转。
    LaunchedEffect(
        landscape,
        portraitImmersive,
        cleanScreen,
        active,
        sheetOpen,
        showComments,
        seeking,
        touchLocked,
        inPip,
        verticalGestureActive,
        pager.isScrollInProgress,
        playback.isPlaying,
        endedForGood,
        state.playbackError,
        state.settings.portraitImmersiveIdleSeconds,
    ) {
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
    LaunchedEffect(activeVideoRequestId, playback.playWhenReady, playback.ended, sheetOpen) {
        if (activeVideoRequestId == null || !playback.playWhenReady || playback.ended || sheetOpen) {
            doubleSpeedHeld = false
        }
    }
    return endedForGood
}
