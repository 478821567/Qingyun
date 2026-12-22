package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Seek values and callbacks shared by the in-player control bars. */
internal class PlayerSeekUi(
    val fraction: Float,
    val bufferedFraction: Float,
    val seekEnabled: Boolean,
    val onSeekChanged: (Float) -> Unit,
    val onSeekFinished: () -> Unit,
)

/** Control panel toggles owned by the player screen. */
internal class PlayerControlFlags(
    val lockRequested: MutableState<Boolean>,
    val showEpisodes: MutableState<Boolean>,
    val showSpeed: MutableState<Boolean>,
    val showQuality: MutableState<Boolean>,
    val speedAnchor: MutableState<Rect?>,
)

/** Portrait bottom bar: drama title -> thin seek bar -> episode/danmaku/speed strip. */
internal class PortraitControlsScope(
    val detail: DramaDetail,
    val state: HongguoUiState,
    val model: HongguoViewModel,
    val seek: PlayerSeekUi,
    val flags: PlayerControlFlags,
)

@Composable
internal fun PortraitPlayerControls(scope: PortraitControlsScope) {
    val detail = scope.detail
    val state = scope.state
    val model = scope.model
    val seek = scope.seek
    val flags = scope.flags
    // Portrait Hongguo Plan B bottom: left-aligned drama title -> ultra-thin seek bar -> dark episode/danmaku/speed strip.
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .72f))))
            .padding(top = 18.dp)) {
            Row(
                Modifier
                    .padding(start = 16.dp, end = 72.dp)
                    .heightIn(min = 36.dp)
                    .testTag("player_drama_title")
                    .clickable(onClickLabel = "打开短剧详情") { model.showDetailFromPlayer() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    detail.title,
                    modifier = Modifier.weight(1f, fill = false),
                    color = Color.White,
                    fontSize = if (LocalConfiguration.current.screenWidthDp < 380) 15.sp else 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(AppIcons.ChevronRight, null, tint = Color.White.copy(alpha = .82f), modifier = Modifier.size(20.dp))
            }
            ThinPortraitSeekBar(
                value = seek.fraction,
                bufferedFraction = seek.bufferedFraction,
                onValueChange = seek.onSeekChanged,
                onValueChangeFinished = seek.onSeekFinished,
                enabled = seek.seekEnabled,
                modifier = Modifier.padding(horizontal = 16.dp).testTag("player_seek")
                    .semantics { contentDescription = "播放进度" },
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xF20E0E11))
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f).testTag("player_chapters")) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .testTag("player_episode_picker")
                        .clickable(onClickLabel = "打开选集") { flags.showEpisodes.value = true }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(AppIconsMedia.FormatListBulleted, null, tint = Orange, modifier = Modifier.size(16.dp))
                        Text("选集 · ${detail.episodeCountLabel()}", color = Color.White, fontSize = 12.sp,
                            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(AppIcons.ExpandLess, null, tint = Color.White.copy(alpha = 0.62f), modifier = Modifier.size(18.dp))
                }
            }
            // Quick Danmaku toggle
            Row(
                Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    // 开启弹幕时不再铺橙色底+橙色描边，只靠「弹」字和图标变色表示状态。
                    .background(Color.White.copy(alpha = 0.10f))
                    .testTag("player_danmaku")
                    .clickable(onClickLabel = if (state.settings.danmaku.enabled) "关闭弹幕" else "开启弹幕") {
                        model.setDanmakuEnabled(!state.settings.danmaku.enabled)
                    }
                    .semantics { contentDescription = if (state.settings.danmaku.enabled) "关闭弹幕" else "开启弹幕" }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DanmakuGlyph(
                    enabled = state.settings.danmaku.enabled,
                    tint = if (state.settings.danmaku.enabled) Orange else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    "弹",
                    color = if (state.settings.danmaku.enabled) Orange else Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            // Quick Speed picker anchor
            Box(
                Modifier
                    .height(38.dp)
                    .widthIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .testTag("player_speed")
                    .onGloballyPositioned { flags.speedAnchor.value = it.boundsInRoot() }
                    .clickable(onClickLabel = "播放速度") {
                        flags.showSpeed.value = !flags.showSpeed.value
                        if (flags.showSpeed.value) flags.showQuality.value = false
                    }
                    .semantics { contentDescription = "播放速度，当前${playbackSpeedLabel(state.effectivePlaybackSpeed)}" }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    playbackSpeedLabel(state.effectivePlaybackSpeed),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
