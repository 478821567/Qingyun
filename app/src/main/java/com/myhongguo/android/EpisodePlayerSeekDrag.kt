package com.myhongguo.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 画面横向拖动进度：松手才真正跳转，进度条与中间时间提示跟随同一个状态。
 *
 * @return 手势回调，返回 true 表示事件已被处理。
 */
@Composable
internal fun rememberSeekDrag(
    playback: VideoPlaybackUi,
    activeVideo: PreparedVideo?,
    state: HongguoUiState,
    model: HongguoViewModel,
    seekingState: MutableState<Boolean>,
    seekFractionState: MutableState<Float?>,
    dragSeekFromState: MutableState<Long?>,
): (SeekDragPhase, Float) -> Boolean {
    var seeking by seekingState
    var seekFraction by seekFractionState
    var dragSeekFrom by dragSeekFromState
    // As in the official app: drag sideways across the picture to move the progress, the time shows in the middle,
    // and the jump happens on release. It shares the seek bar's state, so the bar follows and the pager stays still.
    return drag@{ phase, fraction ->
        val duration = playback.durationMs
        when (phase) {
            SeekDragPhase.START -> {
                val player = playback.player ?: return@drag false
                if (activeVideo == null || seeking || !state.firstFrameRendered || duration <= 0 ||
                    state.playbackError != null
                ) {
                    return@drag false
                }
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
                val target = if (phase == SeekDragPhase.END && from != null) {
                    dragSeekTarget(from, duration, fraction)
                } else {
                    null
                }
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
}
