package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myhongguo.android.source.PlaybackProviders

/** 播放线路右侧展示值：自动命中时显示「自动 · OOIUA」，让用户知道自动落在了哪条线路。 */
internal fun playbackSourceValue(sourceId: String): String {
    val label = PlaybackProviders.optionLabel(sourceId)
    if (sourceId != PlaybackProviders.AUTO) return label
    val hit = PlaybackProviders.recentHitLabel() ?: return label
    return "$label · $hit"
}

/** 播放线路副标题：自动模式说明排序依据，并带上本次进程最近一次命中的线路。 */
internal fun playbackSourceSubtitle(sourceId: String): String {
    // 固定线路的行为必须写清楚：只走这条，失败就报错，不换线、也不把设置改回「自动」。
    if (sourceId != PlaybackProviders.AUTO) return "固定使用该线路，取源失败不自动切换、不改回自动"
    val hit = PlaybackProviders.recentHitLabel()
    return if (hit == null) "自动：按健康度依次尝试可用线路" else "自动：按健康度已命中 · $hit"
}

@Composable
internal fun PlaybackSourceCard(
    state: HongguoUiState,
    model: HongguoViewModel,
    cardShape: RoundedCornerShape,
) {
    // 播放线路：壳层不动，只切换上游取源实现；未接入的线路灰显不可选。
    Surface(
        shape = cardShape,
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Line, cardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("播放线路", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = playbackSourceSubtitle(state.settings.playbackSource),
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
                Text(
                    text = playbackSourceValue(state.settings.playbackSource),
                    color = AccentInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlaybackProviders.optionIds().forEach { sourceId ->
                    val selected = state.settings.playbackSource == sourceId
                    val usable = PlaybackProviders.isAvailable(sourceId)
                    val chipShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(chipShape)
                            .background(if (selected) SoftOrange else Canvas)
                            .border(
                                width = 1.dp,
                                color = if (selected) Orange else Color.Transparent,
                                shape = chipShape,
                            )
                            .selectable(
                                selected = selected,
                                enabled = usable,
                                role = Role.RadioButton,
                            ) { model.setPlaybackSource(sourceId) }
                            .testTag("settings_source_$sourceId"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = PlaybackProviders.optionLabel(sourceId),
                            color = when {
                                !usable -> Muted.copy(alpha = 0.55f)
                                selected -> AccentInk
                                else -> Ink
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
