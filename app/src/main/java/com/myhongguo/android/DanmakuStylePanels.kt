// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.myhongguo.android.danmaku.DanmakuPrefs
import com.myhongguo.android.danmaku.DanmakuSettings

@Composable
internal fun DanmakuStyleTab(
    settings: DanmakuSettings,
    onChange: (DanmakuSettings) -> Unit,
) {
    val enabled = settings.enabled
    Column(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else .52f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. 屏幕占比（方案 2：5 格可视化迷你屏占比选择器）
        DanmakuCoveragePicker(
            selected = settings.coverage,
            enabled = enabled,
            onSelect = { onChange(settings.copy(coverage = it)) },
        )

        // 2. 字体大小 / 不透明度 / 移动速度（方案 1：紧凑暗玻璃卡片 + 顺滑步进滑块）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = .055f))
                .border(1.dp, Color.White.copy(alpha = .08f), RoundedCornerShape(14.dp))
                .padding(horizontal = 13.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DanmakuSliderRow(
                label = "字体大小",
                labels = DanmakuPrefs.FONT_LABELS,
                selected = settings.font,
                enabled = enabled,
                onSelect = { onChange(settings.copy(font = it)) },
            )
            HorizontalDivider(color = Color.White.copy(alpha = .06f))
            DanmakuSliderRow(
                label = "不透明度",
                labels = DanmakuPrefs.OPACITY_LABELS,
                selected = DanmakuPrefs.opacityIndex(settings.opacity),
                enabled = enabled,
                onSelect = { onChange(settings.copy(opacity = DanmakuPrefs.OPACITY_STEPS[it])) },
            )
            HorizontalDivider(color = Color.White.copy(alpha = .06f))
            DanmakuSliderRow(
                label = "移动速度",
                labels = DanmakuPrefs.SPEED_LABELS,
                selected = settings.speed,
                enabled = enabled,
                onSelect = { onChange(settings.copy(speed = it)) },
            )
        }

        // 3. 文字效果 + 弹幕密度（方案 2：底部行内分段胶囊，窄面板自动换行）
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 306.dp) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DanmakuInlineSegment(
                        label = "文字效果",
                        labels = DanmakuPrefs.EFFECT_LABELS,
                        selected = settings.effect,
                        enabled = enabled,
                        previewEffect = true,
                        modifier = Modifier.weight(1.45f),
                        onSelect = { onChange(settings.copy(effect = it)) },
                    )
                    DanmakuInlineSegment(
                        label = "弹幕密度",
                        labels = DanmakuPrefs.DENSITY_LABELS,
                        selected = settings.density,
                        enabled = enabled,
                        previewEffect = false,
                        modifier = Modifier.weight(1f),
                        onSelect = { onChange(settings.copy(density = it)) },
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DanmakuInlineSegment(
                        label = "文字效果",
                        labels = DanmakuPrefs.EFFECT_LABELS,
                        selected = settings.effect,
                        enabled = enabled,
                        previewEffect = true,
                        modifier = Modifier.fillMaxWidth(),
                        onSelect = { onChange(settings.copy(effect = it)) },
                    )
                    DanmakuInlineSegment(
                        label = "弹幕密度",
                        labels = DanmakuPrefs.DENSITY_LABELS,
                        selected = settings.density,
                        enabled = enabled,
                        previewEffect = false,
                        modifier = Modifier.fillMaxWidth(),
                        onSelect = { onChange(settings.copy(density = it)) },
                    )
                }
            }
        }
    }
}

internal val CoverageVisualFractions = floatArrayOf(0.22f, 0.34f, 0.46f, 0.60f, 1.0f)
internal val DanmakuAccentGlow = Color(0xFFFF8659)
