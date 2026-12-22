package com.myhongguo.android

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Portrait-only bottom sheets of the player: episode chooser, danmaku settings, the "more" drawer and
 * the download picker. Landscape uses the side panels instead, so every sheet here is gated on
 * `!landscape` exactly like the inline version it replaces.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodePortraitSheets(
    detail: DramaDetail,
    state: HongguoUiState,
    model: HongguoViewModel,
    selected: Int,
    landscape: Boolean,
    active: Boolean,
    showEpisodes: Boolean,
    onShowEpisodesChange: (Boolean) -> Unit,
    showDanmaku: Boolean,
    onShowDanmakuChange: (Boolean) -> Unit,
    showMore: Boolean,
    onShowMoreChange: (Boolean) -> Unit,
    moreSubview: PlayerMoreSubview,
    onMoreSubviewChange: (PlayerMoreSubview) -> Unit,
    showDownloadPicker: Boolean,
    onShowDownloadPickerChange: (Boolean) -> Unit,
    following: FollowingEntry?,
    toggleFollowing: (() -> Unit)?,
    downloadedEpisodeIds: Set<String>,
    holdSpeed: Float,
    pip: PlayerPictureInPicture,
    hasVideo: Boolean,
    portraitImmersive: Boolean,
    applyPortraitImmersive: (Boolean) -> Unit,
    applyQualitySelection: (String) -> Unit,
) {
    val context = LocalContext.current
    val dismissMore = {
        onShowMoreChange(false)
        onMoreSubviewChange(PlayerMoreSubview.MAIN)
    }

    if (showEpisodes && !landscape) {
        ModalBottomSheet(onDismissRequest = { onShowEpisodesChange(false) }, containerColor = PlayerPanelColor, contentColor = Color.White) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
                EpisodeChooser(detail, selected, maxGridHeight = (LocalConfiguration.current.screenHeightDp * .52f).dp,
                    downloadedEpisodeIds = downloadedEpisodeIds, following = following != null,
                    onToggleFollowing = toggleFollowing, newAfter = following?.baseline) { index ->
                    onShowEpisodesChange(false)
                    model.playEpisode(index)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showDanmaku && !landscape) {
        ModalBottomSheet(onDismissRequest = { onShowDanmakuChange(false) }, containerColor = PlayerPanelColor,
            contentColor = Color.White, scrimColor = Color.Transparent,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
                DanmakuSettingsPanel(state.settings.danmaku, model::setDanmaku)
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showMore && !landscape) {
        ModalBottomSheet(
            onDismissRequest = dismissMore,
            containerColor = Color(0xFF18181C),
            contentColor = Color.White,
            scrimColor = if (moreSubview == PlayerMoreSubview.DANMAKU) Color.Transparent else Color.Black.copy(alpha = 0.48f),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
                PlayerMoreContent(
                    state = state,
                    holdSpeed = holdSpeed,
                    pipSupported = pip.supported && hasVideo,
                    portraitImmersive = portraitImmersive,
                    isPortrait = true,
                    subview = moreSubview,
                    onSubviewChange = onMoreSubviewChange,
                    onSelectAspectMode = model::setPlayerAspectMode,
                    onSelectQuality = applyQualitySelection,
                    onSelectSpeed = model::setPlaybackSpeed,
                    onToggleBackgroundPlayback = { model.setBackgroundPlayback(!state.settings.backgroundPlayback) },
                    onToggleAutoPlayNext = { model.setAutoPlayNext(!state.settings.autoPlayNext) },
                    onEnterPiP = {
                        if (!pip.enter()) {
                            Toast.makeText(context, "系统未允许小窗播放，可在系统设置中为本应用开启画中画", Toast.LENGTH_LONG).show()
                        }
                    },
                    onCleanScreen = {
                        // 按钮只切换同一个沉浸状态，和点空白、返回键走同一条路径：进也一起进，退也一起退。
                        val enter = !portraitImmersive
                        applyPortraitImmersive(enter)
                        model.showPlayerNotice(if (enter) "已进入竖屏沉浸，点画面可退出" else "已退出竖屏沉浸")
                    },
                    onOpenImmersiveSetting = { onMoreSubviewChange(PlayerMoreSubview.IMMERSIVE) },
                    onSelectImmersiveIdle = model::setPortraitImmersiveIdleSeconds,
                    onSleepTimerOff = { model.setSleepTimerOff() },
                    onSleepTimerEndOfEpisode = { model.setSleepTimerEndOfEpisode() },
                    onSleepTimerPreset = { model.setSleepTimerPresetMinutes(it) },
                    onSleepTimerCustomDuration = { h, m -> model.setSleepTimerCustomDuration(h, m) },
                    onSleepTimerCustomClock = { h, m -> model.setSleepTimerCustomClock(h, m) },
                    onSleepTimerFinishEpisodeChange = { model.setSleepTimerFinishCurrentEpisode(it) },
                    onChangeDanmaku = model::setDanmaku,
                    downloadedCount = downloadedEpisodeIds.size,
                    onOpenDownload = { onShowDownloadPickerChange(true) },
                    onDismiss = dismissMore,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showDownloadPicker && active) {
        DownloadEpisodePicker(
            detail = detail,
            quality = state.settings.playbackQuality,
            manager = model.downloadManager,
            currentEpisodeIndex = selected,
            onOpenManager = {
                onShowDownloadPickerChange(false)
                model.closePlayer()
                model.openDownloadManager()
            },
            onDismiss = { onShowDownloadPickerChange(false) },
        )
    }
}
