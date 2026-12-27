package com.myhongguo.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 播放器首帧过渡状态：切集时是否继续沿用上一帧、黑场遮罩是否需要淡入。
 *
 * @property showingAdoptedPicture 复用了共享预览已画好的那一帧。
 * @property changedEpisode 当前页与上一帧记录的不是同一集。
 * @property frameReady 当前集首帧已就绪。
 * @property failed 播放失败。
 * @property waitingForEpisode 已切集但首帧还没到。
 * @property keepPicture 画面需要保留（不立刻黑场）。
 * @property showBlackCover 需要显示黑场。
 * @property pictureCover 黑场遮罩透明度。
 * @property videoPage 画面需要贴在的页码。
 */
internal class EpisodePagerFrameState(
    val showingAdoptedPicture: Boolean,
    val changedEpisode: Boolean,
    val frameReady: Boolean,
    val failed: Boolean,
    val waitingForEpisode: Boolean,
    val keepPicture: Boolean,
    val showBlackCover: Boolean,
    val pictureCover: State<Float>,
    val videoPage: Int,
)

/**
 * 推导首帧过渡与黑场遮罩相关的派生状态。
 */
@Composable
internal fun rememberEpisodePagerFrameState(
    detailId: String,
    selectedEpisodeId: String,
    state: HongguoUiState,
    pager: PagerState,
    selected: Int,
    dragging: Boolean,
    sharedSurface: Boolean,
    surfaceHandoff: ImmersivePlaybackHandoff,
): EpisodePagerFrameState {
    // The shared preview may already have painted a frame before we receive the first request.
    val adoptedPicture = remember(detailId) { sharedSurface && surfaceHandoff.surfaceHasFrame }
    var openingRequestId by remember(detailId) { mutableStateOf(state.video?.requestId) }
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
    val keepPicture = showingAdoptedPicture || (hasPicture && (changedEpisode || state.lastTransitionAutomatic))
    val showBlackCover = failed || (!frameReady && !keepPicture)
    val pictureCover = animateFloatAsState(
        targetValue = if (showBlackCover) 1f else 0f,
        animationSpec = tween(if (showBlackCover || state.lastTransitionAutomatic) 0 else 240),
        label = "first_frame_fade",
    )
    // Pin the picture to the visible page for the frame before scrollToPage catches up.
    val videoPage = if (dragging) selected else pager.currentPage
    return EpisodePagerFrameState(
        showingAdoptedPicture = showingAdoptedPicture,
        changedEpisode = changedEpisode,
        frameReady = frameReady,
        failed = failed,
        waitingForEpisode = waitingForEpisode,
        keepPicture = keepPicture,
        showBlackCover = showBlackCover,
        pictureCover = pictureCover,
        videoPage = videoPage,
    )
}
