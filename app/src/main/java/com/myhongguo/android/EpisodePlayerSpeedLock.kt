package com.myhongguo.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/**
 * 播放器倍速锁定与播放/暂停开关。
 *
 * @property lockHint 需要提示的锁定结果，展示后 1.6 秒自动清除。
 * @property togglePlayback 播放/暂停切换。
 * @property togglePlaybackFromVideo 点画面切换，并在横屏清屏时保留清屏状态。
 * @property toggleSpeedLock 长按下滑锁定倍速，返回是否受理。
 */
internal class SpeedLockControl(
    val lockHintState: MutableState<String?>,
    val lockHint: String?,
    val togglePlayback: () -> Unit,
    val togglePlaybackFromVideo: () -> Unit,
    val toggleSpeedLock: () -> Boolean,
)

@Composable
internal fun rememberSpeedLockControl(
    active: Boolean,
    landscape: Boolean,
    sheetOpen: Boolean,
    cleanScreen: Boolean,
    doubleSpeedHeldState: MutableState<Boolean>,
    keepCleanOnPauseState: MutableState<Boolean>,
    speedLocked: Boolean,
    holdSpeed: Float,
    activeVideo: PreparedVideo?,
    playback: VideoPlaybackUi,
    model: HongguoViewModel,
    detailId: String,
): SpeedLockControl {
    var doubleSpeedHeld by doubleSpeedHeldState
    var keepCleanOnPause by keepCleanOnPauseState
    val lockHintState = remember(detailId) { mutableStateOf<String?>(null) }
    var lockHint by lockHintState
    LaunchedEffect(lockHint) {
        if (lockHint != null) {
            delay(1_600L)
            lockHint = null
        }
    }
    val toggleSpeedLock: () -> Boolean = {
        if (active && doubleSpeedHeld && !sheetOpen && activeVideo != null &&
            playback.player?.isPlaying == true && model.state.value.video?.requestId == activeVideo.requestId
        ) {
            model.togglePlaybackSpeedLock(activeVideo.requestId)
            doubleSpeedHeld = false
            lockHint = if (speedLocked) "已取消倍速锁定" else "已锁定 ${playbackSpeedLabel(holdSpeed)}"
            true
        } else {
            false
        }
    }
    val togglePlayback: () -> Unit = {
        playback.player?.let {
            if (it.playbackState == Player.STATE_ENDED) {
                it.seekTo(0)
                it.play()
            } else if (it.playWhenReady) {
                it.pause()
            } else {
                it.play()
            }
        }
        Unit
    }
    val togglePlaybackFromVideo: () -> Unit = {
        keepCleanOnPause = landscape && cleanScreen &&
            playback.player?.let { it.playWhenReady && it.playbackState != Player.STATE_ENDED } == true
        togglePlayback()
    }
    return SpeedLockControl(
        lockHintState = lockHintState,
        lockHint = lockHint,
        togglePlayback = togglePlayback,
        togglePlaybackFromVideo = togglePlaybackFromVideo,
        toggleSpeedLock = toggleSpeedLock,
    )
}
