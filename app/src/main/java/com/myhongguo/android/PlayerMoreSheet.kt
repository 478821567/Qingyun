// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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
                active = if (isPortrait) PortraitImmersiveRules.isEnabled(state.settings.portraitImmersiveIdleSeconds) else portraitImmersive,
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
            Text(moreQualityHint(state.settings.playbackQuality, state.video?.qualityLabel.orEmpty()) + moreSourceHint(state.video?.providerLabel.orEmpty()), color = Color.White.copy(alpha = 0.50f), fontSize = 11.sp)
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

@Composable
internal fun MoreActionTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showDot: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = if (active) MoreSheetAccent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f)
    val border = if (active) MoreSheetAccent.copy(alpha = 0.42f) else MoreSheetBorder
    val fg = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        active -> MoreSheetAccent
        else -> Color.White.copy(alpha = 0.88f)
    }
    Box(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .testTag(tag)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showDot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(MoreSheetAccent)
            )
        }
    }
}

internal fun Modifier.moreSegmentTrack() = this
    .selectableGroup()
    .clip(RoundedCornerShape(12.dp))
    .background(MoreSheetTrackBg)
    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
    .padding(4.dp)

@Composable
internal fun MoreSegmentItem(
    text: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier
            .height(32.dp)
            .clip(shape)
            .then(
                if (selected) Modifier.background(Brush.linearGradient(listOf(MoreSheetAccent, MoreSheetAccentDeep)))
                else Modifier
            )
            .testTag(tag)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
internal fun MoreTimerView(
    sleepTimer: SleepTimerUiState,
    onBack: () -> Unit,
    onOff: () -> Unit,
    onEndOfEpisode: () -> Unit,
    onPreset: (Int) -> Unit,
    onOpenCustom: () -> Unit,
    onFinishEpisodeChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.ChevronLeft, contentDescription = "返回", tint = Color.White.copy(alpha = 0.82f), modifier = Modifier.size(20.dp))
            Text("返回", color = Color.White.copy(alpha = 0.82f), fontSize = 13.sp)
        }
        Text("定时关闭", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            sleepTimer.detailedStatusText,
            color = if (sleepTimer.isActive) MoreSheetAccent else Color.White.copy(alpha = 0.48f),
            fontSize = 11.sp,
            fontWeight = if (sleepTimer.isActive) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
    ) {
        TimerOptionRow("不开启", "持续播放，不自动暂停", sleepTimer.mode == SleepTimerMode.Off, onOff)
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        TimerOptionRow("播完本集关闭", "当前集播放结束后自动暂停", sleepTimer.mode == SleepTimerMode.EndOfEpisode, onEndOfEpisode)
        SleepTimerRules.PRESET_MINUTES.forEach { mins ->
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            val desc = when (mins) {
                15 -> "适合午休或睡前小听一会"
                30 -> "睡前推荐时长"
                else -> "完整连播约 20～30 集"
            }
            TimerOptionRow("$mins 分钟", desc, sleepTimer.activePresetMinutes == mins) { onPreset(mins) }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        val customActive = sleepTimer.customLabel != null
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("player_sleep_timer_custom")
                .clickable(onClick = onOpenCustom)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "自定义关闭时间",
                    color = if (customActive) MoreSheetAccent else Color.White.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    if (customActive) "已设定：${sleepTimer.customLabel}（剩余 ${SleepTimerRules.formatCountdown(sleepTimer.remainingSeconds)}）"
                    else "自由选择倒计时长或指定时刻",
                    color = if (customActive) MoreSheetAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (customActive) sleepTimer.customLabel.orEmpty() else "去设置",
                    color = if (customActive) MoreSheetAccent else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.sp,
                )
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (customActive) MoreSheetAccent else Color.White.copy(alpha = 0.48f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }

    // Finish current episode after countdown switch card
    val isEndOfEp = sleepTimer.mode == SleepTimerMode.EndOfEpisode
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (isEndOfEp) 0.45f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("计时结束播完当前集再关闭", color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                when {
                    isEndOfEp -> "当前已选「播完本集关闭」，无需叠加"
                    sleepTimer.finishCurrentEpisodeAfterCountdown -> "倒计时归零后，等该集播完再自动暂停"
                    else -> "倒计时归零后立即暂停播放"
                },
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
            )
        }
        Switch(
            checked = sleepTimer.finishCurrentEpisodeAfterCountdown,
            onCheckedChange = onFinishEpisodeChange,
            modifier = Modifier.scale(0.85f).testTag("player_sleep_timer_finish_episode"),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MoreSheetAccent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.20f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.30f),
            ),
        )
    }

    Text(
        "到时或播完本集后自动暂停并保存当前进度；若开启了「后台播放」会同步停止音频。",
        color = Color.White.copy(alpha = 0.45f),
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun TimerOptionRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = if (selected) MoreSheetAccent else Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
            Text(subtitle, color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp)
        }
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) MoreSheetAccent else Color.Transparent)
                .border(1.5.dp, if (selected) MoreSheetAccent else Color.White.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(AppIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}
