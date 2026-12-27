package com.myhongguo.android

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player

/**
 * 清晰度选择所需的控制与锚点状态集合。
 *
 * @property applyQualitySelection 切换清晰度并保留当前播放进度的回调。
 * @property qualityButton 播放器控制条上的清晰度按钮。
 */
internal class PlayerQualityControl(
    val applyQualitySelection: (String) -> Unit,
    val qualityButton: @Composable () -> Unit,
)

/**
 * 构建播放器清晰度按钮与切换逻辑，负责在切换后提示兜底清晰度。
 */
@Composable
internal fun rememberPlayerQualityControl(
    state: HongguoUiState,
    model: HongguoViewModel,
    playback: VideoPlaybackUi,
    activeVideo: PreparedVideo?,
    context: Context,
    dramaId: String,
    showQuality: MutableState<Boolean>,
    showSpeed: MutableState<Boolean>,
    qualityAnchor: MutableState<Rect?>,
): PlayerQualityControl {
    var pendingQualityNotice by remember(dramaId) { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(activeVideo?.requestId) {
        val pending = pendingQualityNotice ?: return@LaunchedEffect
        val video = activeVideo ?: return@LaunchedEffect
        if (video.requestId != pending.first) {
            pendingQualityNotice = null
            qualityFallbackNotice(pending.second, video.qualityLabel)?.let {
                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val applyQualitySelection: (String) -> Unit = { quality ->
        if (quality != state.settings.playbackQuality) {
            val player = playback.player.takeIf { activeVideo != null }
            val ended = player?.playbackState == Player.STATE_ENDED
            val positionMs = when {
                player == null -> -1L
                ended -> 0L
                else -> player.currentPosition
            }
            val playWhenReady = when {
                player == null -> state.resumePlayWhenReady
                ended -> true
                else -> player.playWhenReady
            }
            pendingQualityNotice =
                if (quality.isNotEmpty()) (activeVideo?.requestId ?: -1L) to quality else null
            model.setPlaybackQuality(quality, positionMs, playWhenReady)
        }
    }
    val qualityButton: @Composable () -> Unit = {
        val currentQuality =
            playbackQualityDisplay(state.settings.playbackQuality, activeVideo?.qualityLabel.orEmpty())
        TextButton(
            onClick = { showQuality.value = !showQuality.value; if (showQuality.value) showSpeed.value = false },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            modifier = Modifier.defaultMinSize(minWidth = 0.dp, minHeight = 0.dp)
                .height(34.dp)
                .testTag("player_quality")
                .onGloballyPositioned { qualityAnchor.value = it.boundsInRoot() }
                .semantics { contentDescription = "清晰度，当前$currentQuality" },
        ) {
            Text(
                currentQuality,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
    return PlayerQualityControl(applyQualitySelection, qualityButton)
}
