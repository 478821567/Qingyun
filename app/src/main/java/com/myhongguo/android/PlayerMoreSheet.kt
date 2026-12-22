// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal enum class PlayerMoreSubview {
    MAIN,
    TIMER,
    TIMER_CUSTOM,
    IMMERSIVE,
    IMMERSIVE_CUSTOM,
    DANMAKU,
}

internal val MoreSheetAccent = Color(0xFFF08058)
internal val MoreSheetAccentDeep = Color(0xFFD4522F)
internal val MoreSheetCardBg = Color.White.copy(alpha = 0.055f)
internal val MoreSheetBorder = Color.White.copy(alpha = 0.08f)
internal val MoreSheetTrackBg = Color.Black.copy(alpha = 0.34f)
internal val MoreQualityOrder = listOf("", "1080p", "720p", "480p")

/** 本集实际命中的取源线路；离线或缓存路径没有线路信息时保持原样。 */
internal fun moreSourceHint(providerLabel: String): String =
    if (providerLabel.isBlank()) "" else " · 线路 $providerLabel"

internal fun moreQualityHint(quality: String, actualDefinition: String = ""): String {
    val base = when (quality.lowercase(Locale.ROOT)) {
        "1080p" -> "超清画质 · 细节更锐利"
        "720p" -> "高清均衡 · 兼顾流量"
        "480p" -> "标清省流 · 弱网更稳"
        else -> "智能匹配当前网络"
    }
    if (quality.isNotEmpty()) return base
    // 自动档补上本集实际拿到的档位，否则用户看到「自动」也不知道当前画质。
    val actual = actualDefinition.trim()
    return if (actual.isEmpty() || actual == "?") base else "$base · 本集 $actual"
}

internal fun moreQualityShortLabel(quality: String): String =
    if (quality.isEmpty()) "自动" else quality.uppercase(Locale.ROOT)

@Composable
internal fun PlayerMoreContent(
    state: HongguoUiState,
    holdSpeed: Float,
    pipSupported: Boolean,
    portraitImmersive: Boolean = false,
    isPortrait: Boolean = true,
    subview: PlayerMoreSubview,
    onSubviewChange: (PlayerMoreSubview) -> Unit,
    onSelectAspectMode: (PlayerAspectMode) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleBackgroundPlayback: () -> Unit,
    onToggleAutoPlayNext: () -> Unit,
    onEnterPiP: () -> Unit,
    /** 竖屏沉浸时长弹层的入口；横屏侧栏不传（那里只有清屏播放）。 */
    onOpenImmersiveSetting: () -> Unit = {},
    /** 竖屏沉浸自动进入时长（秒），0 表示不开启。 */
    onSelectImmersiveIdle: (Int) -> Unit = {},
    onCleanScreen: () -> Unit,
    onSleepTimerOff: () -> Unit,
    onSleepTimerEndOfEpisode: () -> Unit,
    onSleepTimerPreset: (Int) -> Unit,
    onSleepTimerCustomDuration: (Int, Int) -> Unit,
    onSleepTimerCustomClock: (Int, Int) -> Unit,
    onSleepTimerFinishEpisodeChange: (Boolean) -> Unit,
    onChangeDanmaku: (com.myhongguo.android.danmaku.DanmakuSettings) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    downloadedCount: Int = 0,
    onOpenDownload: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .testTag("player_more_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (subview) {
            PlayerMoreSubview.MAIN -> MoreMainView(
                state = state,
                holdSpeed = holdSpeed,
                pipSupported = pipSupported,
                portraitImmersive = portraitImmersive,
                isPortrait = isPortrait,
                onOpenTimer = { onSubviewChange(PlayerMoreSubview.TIMER) },
                onOpenDanmaku = { onSubviewChange(PlayerMoreSubview.DANMAKU) },
                onSelectAspectMode = onSelectAspectMode,
                onSelectQuality = onSelectQuality,
                onSelectSpeed = onSelectSpeed,
                onToggleBackgroundPlayback = onToggleBackgroundPlayback,
                onToggleAutoPlayNext = onToggleAutoPlayNext,
                onEnterPiP = onEnterPiP,
                onOpenImmersiveSetting = onOpenImmersiveSetting,
                onCleanScreen = onCleanScreen,
                downloadedCount = downloadedCount,
                onOpenDownload = onOpenDownload,
                onDismiss = onDismiss,
            )
            PlayerMoreSubview.TIMER -> MoreTimerView(
                sleepTimer = state.settings.sleepTimer,
                onBack = { onSubviewChange(PlayerMoreSubview.MAIN) },
                onOff = onSleepTimerOff,
                onEndOfEpisode = onSleepTimerEndOfEpisode,
                onPreset = onSleepTimerPreset,
                onOpenCustom = { onSubviewChange(PlayerMoreSubview.TIMER_CUSTOM) },
                onFinishEpisodeChange = onSleepTimerFinishEpisodeChange,
            )
            PlayerMoreSubview.TIMER_CUSTOM -> MoreTimerCustomView(
                onBack = { onSubviewChange(PlayerMoreSubview.TIMER) },
                onApplyDuration = { h, m ->
                    onSleepTimerCustomDuration(h, m)
                    onSubviewChange(PlayerMoreSubview.TIMER)
                },
                onApplyClock = { h, m ->
                    onSleepTimerCustomClock(h, m)
                    onSubviewChange(PlayerMoreSubview.TIMER)
                },
            )
            PlayerMoreSubview.IMMERSIVE -> MoreImmersiveView(
                idleSeconds = state.settings.portraitImmersiveIdleSeconds,
                portraitImmersive = portraitImmersive,
                onBack = { onSubviewChange(PlayerMoreSubview.MAIN) },
                onSelect = onSelectImmersiveIdle,
                onOpenCustom = { onSubviewChange(PlayerMoreSubview.IMMERSIVE_CUSTOM) },
                onExitImmersive = { onDismiss(); onCleanScreen() },
            )
            PlayerMoreSubview.IMMERSIVE_CUSTOM -> MoreImmersiveCustomView(
                idleSeconds = state.settings.portraitImmersiveIdleSeconds,
                onBack = { onSubviewChange(PlayerMoreSubview.IMMERSIVE) },
                onApply = {
                    onSelectImmersiveIdle(it)
                    onSubviewChange(PlayerMoreSubview.IMMERSIVE)
                },
            )
            PlayerMoreSubview.DANMAKU -> MoreDanmakuView(
                settings = state.settings.danmaku,
                onBack = { onSubviewChange(PlayerMoreSubview.MAIN) },
                onChange = onChangeDanmaku,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
internal fun MoreMainView(
    state: HongguoUiState,
    holdSpeed: Float,
    pipSupported: Boolean,
    portraitImmersive: Boolean,
    isPortrait: Boolean,
    onOpenTimer: () -> Unit,
    onOpenDanmaku: () -> Unit,
    onSelectAspectMode: (PlayerAspectMode) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleBackgroundPlayback: () -> Unit,
    onToggleAutoPlayNext: () -> Unit,
    onEnterPiP: () -> Unit,
    onOpenImmersiveSetting: () -> Unit,
    onCleanScreen: () -> Unit,
    downloadedCount: Int,
    onOpenDownload: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val summary = buildString {
        append(if (state.offlinePlayback) "离线播放" else moreQualityShortLabel(state.settings.playbackQuality))
        append(" · ")
        append(playbackSpeedLabel(state.effectivePlaybackSpeed))
        if (state.settings.sleepTimer.isActive) append(" · 定时")
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("更多设置", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(summary, color = Color.White.copy(alpha = 0.68f), fontSize = 11.sp, maxLines = 1)
            }
        }
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
                .clickable(onClickLabel = "关闭更多设置", onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Close, contentDescription = "关闭", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(16.dp))
        }
    }

    // 3x2 Control-Center rounded pill grid
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoreActionTile(
                icon = AppIconsMedia.Bedtime,
                label = state.settings.sleepTimer.badgeText ?: "定时关闭",
                active = state.settings.sleepTimer.isActive,
                tag = "player_more_sleep_timer",
                modifier = Modifier.weight(1f),
                onClick = onOpenTimer,
            )
            MoreActionTile(
                icon = AppIconsMedia.Headphones,
                label = if (state.settings.backgroundPlayback) "后台已开" else "后台播放",
                active = state.settings.backgroundPlayback,
                tag = "player_more_background_playback",
                modifier = Modifier.weight(1f),
                onClick = onToggleBackgroundPlayback,
            )
            MoreActionTile(
                icon = AppIconsMedia.Repeat,
                label = if (state.settings.autoPlayNext) "自动连播" else "连播已关",
                active = state.settings.autoPlayNext,
                tag = "player_more_auto_next",
                modifier = Modifier.weight(1f),
                onClick = onToggleAutoPlayNext,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoreActionTile(
                icon = AppIconsMedia.Subtitles,
                label = "弹幕设置",
                active = false,
                tag = "player_more_danmaku_settings",
                modifier = Modifier.weight(1f),
                onClick = onOpenDanmaku,
            )
            MoreActionTile(
                icon = AppIconsMedia.OpenInFull,
                // 竖屏：按钮显示当前时长设置，点开时长弹层；横屏：仍然是清屏播放。
                label = if (isPortrait) "竖屏沉浸 ${PortraitImmersiveRules.badge(state.settings.portraitImmersiveIdleSeconds)}" else "清屏播放",
                active = if (isPortrait) {
                    PortraitImmersiveRules.isEnabled(state.settings.portraitImmersiveIdleSeconds)
                } else {
                    portraitImmersive
                },
                tag = "player_more_clean_screen",
                modifier = Modifier.weight(1f),
                onClick = {
                    if (isPortrait) onOpenImmersiveSetting()
                    else { onDismiss(); onCleanScreen() }
                },
            )
            MoreActionTile(
                icon = AppIcons.PictureInPicture,
                label = "小窗播放",
                active = false,
                enabled = pipSupported,
                tag = "player_more_pip",
                modifier = Modifier.weight(1f),
                onClick = { onDismiss(); onEnterPiP() },
            )
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("画面比例", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.weight(1f).moreSegmentTrack(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PlayerAspectMode.entries.forEach { mode ->
                MoreSegmentItem(
                    text = mode.label,
                    selected = state.settings.playerAspectMode == mode,
                    tag = "player_aspect_${mode.key}",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectAspectMode(mode) },
                )
            }
        }
    }

    // Quality grouped card
    if (!state.offlinePlayback) Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("清晰度", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                moreQualityHint(
                    state.settings.playbackQuality,
                    state.video?.qualityLabel.orEmpty(),
                ) + moreSourceHint(state.video?.providerLabel.orEmpty()),
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
            )
        }
        Row(Modifier.fillMaxWidth().moreSegmentTrack(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MoreQualityOrder.forEach { quality ->
                val selected = state.settings.playbackQuality == quality
                MoreSegmentItem(
                    text = moreQualityShortLabel(quality),
                    selected = selected,
                    tag = "player_more_quality_${quality.ifEmpty { "auto" }}",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectQuality(quality) },
                )
            }
        }
    }

    // Speed grouped card (4x2 clean grid covering all 8 PlaybackSpeeds)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("播放倍速", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text("长按画面临时 ${playbackSpeedLabel(holdSpeed)}", color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp)
        }
        Column(Modifier.fillMaxWidth().moreSegmentTrack(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PlaybackSpeeds.chunked(4).forEach { rowSpeeds ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    rowSpeeds.forEach { speed ->
                        MoreSegmentItem(
                            text = playbackSpeedLabel(speed),
                            selected = state.effectivePlaybackSpeed == speed,
                            tag = "player_more_speed_${playbackSpeedLabel(speed)}",
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectSpeed(speed) },
                        )
                    }
                }
            }
        }
    }
}
