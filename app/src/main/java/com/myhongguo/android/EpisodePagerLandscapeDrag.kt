package com.myhongguo.android

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.interaction.DragInteraction
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * 横屏剧集左右滑动切集：手指拖动期间保持当前集画面、松手后按落点切集，
 * 同时负责把页码与选中集对齐，以及竖屏下用户滑动翻页的播放同步。
 *
 * @property drag 横屏滑动事件入口，返回 true 表示事件已被消费。
 * @property dragging 当前是否处于用户滑动中。
 */
internal class LandscapeDragControl(
    val drag: (LandscapeEpisodeDrag) -> Boolean,
    val dragging: Boolean,
)

@Composable
internal fun rememberLandscapeDragControl(
    active: Boolean,
    landscape: Boolean,
    touchLocked: Boolean,
    sheetOpen: Boolean,
    inPip: Boolean,
    seeking: Boolean,
    doubleSpeedHeld: Boolean,
    pager: PagerState,
    selected: Int,
    latestSelected: androidx.compose.runtime.State<Int>,
    detail: DramaDetail,
    state: HongguoUiState,
    model: HongguoViewModel,
    playback: VideoPlaybackUi,
    latestDownloadedEpisodeIds: androidx.compose.runtime.State<Set<String>>,
    scrollSyncingState: MutableState<Int?>,
): LandscapeDragControl {
    var scrollSyncing by scrollSyncingState
    val landscapeDragScope = rememberCoroutineScope()
    var landscapeDragJob by remember { mutableStateOf<Job?>(null) }
    var landscapeDragUpdates by remember { mutableStateOf<Channel<LandscapeEpisodeDrag>?>(null) }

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
                if (movement.synchronizing == null && movement.settled != latestSelected.value) {
                    model.playEpisode(movement.settled)
                }
            }
        }
    }

    // The hold starts on the drag's first event (not a frame later) and never changes the user's pause intent.
    val hold = rememberUpdatedState(playback.holdForGesture)
    val drag: (LandscapeEpisodeDrag) -> Boolean = drag@{ event ->
        if (event !is LandscapeEpisodeDrag.Start) {
            return@drag landscapeDragUpdates?.trySend(event)?.isSuccess == true
        }
        if (!active || !landscape || touchLocked || sheetOpen || inPip || seeking || doubleSpeedHeld ||
            scrollSyncing != null || pager.isScrollInProgress || landscapeDragUpdates != null ||
            pager.currentPage != selected
        ) {
            return@drag false
        }

        val updates = Channel<LandscapeEpisodeDrag>(Channel.CONFLATED)
        landscapeDragUpdates = updates
        hold.value(true)
        landscapeDragJob = landscapeDragScope.launch {
            try {
                val deferredDirection = pager.followLandscapeEpisodeDrag(selected, event.translation, updates) { page ->
                    !state.offlinePlayback || detail.episodes[page].id in latestDownloadedEpisodeIds.value
                }
                if (pager.settledPage != selected) {
                    model.playEpisode(pager.settledPage)
                } else if (state.offlinePlayback) {
                    // Keep offline skipping and end-of-list notices when the adjacent episode is unavailable.
                    if (deferredDirection > 0) model.nextEpisode() else if (deferredDirection < 0) model.previousEpisode()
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
        if (dragging) hold.value(true) else if (pager.settledPage == latestSelected.value) hold.value(false)
    }
    return LandscapeDragControl(drag = drag, dragging = dragging)
}
