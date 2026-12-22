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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
