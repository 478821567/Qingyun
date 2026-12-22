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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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


@Composable
internal fun MoreImmersiveView(
    idleSeconds: Int,
    portraitImmersive: Boolean,
    onBack: () -> Unit,
    onSelect: (Int) -> Unit,
    onOpenCustom: () -> Unit,
    onExitImmersive: () -> Unit,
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
        Text("竖屏沉浸", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            PortraitImmersiveRules.badge(idleSeconds),
            color = if (PortraitImmersiveRules.isEnabled(idleSeconds)) MoreSheetAccent else Color.White.copy(alpha = 0.48f),
            fontSize = 11.sp,
            fontWeight = if (PortraitImmersiveRules.isEnabled(idleSeconds)) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.testTag("player_immersive_badge"),
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
    ) {
        TimerOptionRow("不开启", PortraitImmersiveRules.description(0), idleSeconds <= 0) { onSelect(0) }
        PortraitImmersiveRules.PRESET_SECONDS.forEach { seconds ->
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            TimerOptionRow(
                "$seconds 秒",
                PortraitImmersiveRules.description(seconds),
                idleSeconds == seconds,
            ) { onSelect(seconds) }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        val customActive = idleSeconds > 0 && idleSeconds !in PortraitImmersiveRules.PRESET_SECONDS
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("player_immersive_custom")
                .clickable(onClick = onOpenCustom)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "自定义时长",
                    color = if (customActive) MoreSheetAccent else Color.White.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    if (customActive) "当前：${idleSeconds} 秒无操作后进入沉浸" else "自己填秒数，最长 ${PortraitImmersiveRules.MAX_SECONDS} 秒",
                    color = if (customActive) MoreSheetAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.48f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (customActive) "${idleSeconds}秒" else "去设置",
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

    if (portraitImmersive) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MoreSheetCardBg)
                .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
                .testTag("player_immersive_exit")
                .clickable(onClick = onExitImmersive)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("当前正在沉浸", color = MoreSheetAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("立即退出沉浸并回到普通播放界面", color = Color.White.copy(alpha = 0.50f), fontSize = 11.sp)
            }
            Text("退出", color = MoreSheetAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    Text(
        "设为「不开启」后竖屏不再自动进入沉浸；任何时候点一下画面仍然可以手动进入或退出。",
        color = Color.White.copy(alpha = 0.45f),
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun MoreImmersiveCustomView(
    idleSeconds: Int,
    onBack: () -> Unit,
    onApply: (Int) -> Unit,
) {
    var seconds by remember {
        mutableIntStateOf(if (idleSeconds > 0) idleSeconds else PortraitImmersiveRules.CUSTOM_START_SECONDS)
    }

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
        Text("自定义沉浸时长", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(44.dp))
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MoreSheetCardBg)
            .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepperBox(
            label = "秒",
            value = "$seconds",
            onMinus = {
                seconds = PortraitImmersiveRules.clamp(seconds - PortraitImmersiveRules.STEP_SECONDS)
                    .coerceAtLeast(PortraitImmersiveRules.STEP_SECONDS)
            },
            onPlus = { seconds = PortraitImmersiveRules.clamp(seconds + PortraitImmersiveRules.STEP_SECONDS) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PortraitImmersiveRules.QUICK_SECONDS.forEach { quick ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (seconds == quick) MoreSheetAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f))
                        .clickable { seconds = quick },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${quick}秒", color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(MoreSheetAccent, MoreSheetAccentDeep)))
            .testTag("player_immersive_custom_confirm")
            .clickable { onApply(seconds) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "确认（${seconds} 秒无操作后进入沉浸）",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun MoreTimerCustomView(
    onBack: () -> Unit,
    onApplyDuration: (Int, Int) -> Unit,
    onApplyClock: (Int, Int) -> Unit,
) {
    var useClock by remember { mutableStateOf(false) }
    var durHours by remember { mutableIntStateOf(0) }
    var durMinutes by remember { mutableIntStateOf(45) }
    var clockHour by remember { mutableIntStateOf(23) }
    var clockMinute by remember { mutableIntStateOf(30) }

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
        Text("自定义关闭时间", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(44.dp))
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MoreSheetTrackBg)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MoreSegmentItem("按倒计时长", !useClock, "player_custom_timer_duration", Modifier.weight(1f)) { useClock = false }
        MoreSegmentItem("按指定时刻", useClock, "player_custom_timer_clock", Modifier.weight(1f)) { useClock = true }
    }

    val durClamped = SleepTimerRules.clampCustomDuration(durHours, durMinutes)
    val clockPreview = SleepTimerRules.clockDeadline(
        nowWallMs = System.currentTimeMillis(),
        nowElapsedMs = 0L,
        hour = clockHour,
        minute = clockMinute,
    )
    val clockRemMins = (clockPreview.remainingSeconds / 60).coerceAtLeast(1)
    val clockRemStr = if (clockRemMins >= 60) "${clockRemMins / 60} 小时 ${clockRemMins % 60} 分钟" else "$clockRemMins 分钟"

    if (!useClock) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MoreSheetCardBg)
                .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepperBox(
                    label = "小时",
                    value = "$durHours",
                    onMinus = {
                        durHours = (durHours - 1).coerceAtLeast(0)
                        if (durHours == 0 && durMinutes == 0) durMinutes = 5
                    },
                    onPlus = {
                        durHours = (durHours + 1).coerceAtMost(5)
                        if (durHours == 5) durMinutes = 0
                    },
                    modifier = Modifier.weight(1f),
                )
                StepperBox(
                    label = "分钟",
                    value = String.format(Locale.ROOT, "%02d", durMinutes),
                    onMinus = {
                        val next = SleepTimerRules.clampCustomDuration(durHours, durMinutes - 5)
                        durHours = next.hours; durMinutes = next.minutes
                    },
                    onPlus = {
                        val next = SleepTimerRules.clampCustomDuration(durHours, durMinutes + 5)
                        durHours = next.hours; durMinutes = next.minutes
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple(0, 20, "20分"), Triple(0, 45, "45分"), Triple(1, 30, "1.5小时"), Triple(2, 0, "2小时")).forEach { (h, m, label) ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { durHours = h; durMinutes = m },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MoreSheetCardBg)
                .border(1.dp, MoreSheetBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StepperBox(
                    label = "时",
                    value = String.format(Locale.ROOT, "%02d", clockHour),
                    onMinus = { clockHour = (clockHour + 23) % 24 },
                    onPlus = { clockHour = (clockHour + 1) % 24 },
                    modifier = Modifier.weight(1f),
                )
                Text(":", color = Color.White.copy(alpha = 0.55f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                StepperBox(
                    label = "分",
                    value = String.format(Locale.ROOT, "%02d", clockMinute),
                    onMinus = {
                        val total = (clockHour * 60 + clockMinute - 5 + 1440) % 1440
                        clockHour = total / 60; clockMinute = total % 60
                    },
                    onPlus = {
                        val total = (clockHour * 60 + clockMinute + 5) % 1440
                        clockHour = total / 60; clockMinute = total % 60
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "将在 ${clockPreview.label} 暂停（约 ${clockRemStr}后）",
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
    }

    val durText = if (durClamped.hours > 0) {
        "${durClamped.hours} 小时${if (durClamped.minutes > 0) " ${durClamped.minutes} 分钟" else ""}"
    } else {
        "${durClamped.totalMinutes} 分钟"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(MoreSheetAccent, MoreSheetAccentDeep)))
            .testTag("player_sleep_timer_custom_confirm")
            .clickable {
                if (!useClock) onApplyDuration(durHours, durMinutes)
                else onApplyClock(clockHour, clockMinute)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (!useClock) "确认开启（${durText}后关闭）" else "确认开启（${clockPreview.label} 关闭）",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun StepperBox(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = Color.White.copy(alpha = 0.50f), fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onMinus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Remove, contentDescription = "减少", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onPlus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Add, contentDescription = "增加", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun MoreDanmakuView(
    settings: com.myhongguo.android.danmaku.DanmakuSettings,
    onBack: () -> Unit,
    onChange: (com.myhongguo.android.danmaku.DanmakuSettings) -> Unit,
    onDismiss: () -> Unit,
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
        Text("弹幕设置", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "完成",
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onDismiss).padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
    DanmakuSettingsPanel(settings, onChange, scrollable = false)
}
