package com.myhongguo.android

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel
import com.myhongguo.android.danmaku.DanmakuOverlay
import com.myhongguo.android.danmaku.DanmakuPrefs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Bottom control bar of the player: progress row, primary actions and the landscape/portrait variants.
 * Extracted from the episode pager composable so the pager file stays readable; the mutable UI state is
 * passed as [androidx.compose.runtime.MutableState] holders to keep the original inline semantics.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EpisodePlayerControlBar(
    detail: DramaDetail,
    state: HongguoUiState,
    model: HongguoViewModel,
    playback: VideoPlaybackUi,
    activity: android.app.Activity?,
    landscape: Boolean,
    touchLocked: Boolean,
    chromeHidden: Boolean,
    selected: Int,
    activeVideo: PreparedVideo?,
    togglePlayback: () -> Unit,
    qualityButton: @Composable () -> Unit,
    seekingState: MutableState<Boolean>,
    seekFractionState: MutableState<Float?>,
    lockRequestedState: MutableState<Boolean>,
    showEpisodesState: MutableState<Boolean>,
    showSpeedState: MutableState<Boolean>,
    showQualityState: MutableState<Boolean>,
    speedAnchorState: MutableState<Rect?>,
) {
    var seeking by seekingState
    var seekFraction by seekFractionState
    var lockRequested by lockRequestedState
    var showEpisodes by showEpisodesState
    var showSpeed by showSpeedState
    var showQuality by showQualityState
    var speedAnchor by speedAnchorState

        // Keep the middle and subtitle area clear. Controls occupy only the lower edge of the frame.
        if (!touchLocked) AnimatedVisibility(!chromeHidden, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        val duration = playback.durationMs
        val fraction = seekFraction ?: if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
        val displayedPosition = seekFraction?.let { (duration * it).toLong() } ?: playback.positionMs
        val bufferedFraction = if (duration > 0) playback.bufferedPositionMs.toFloat() / duration else 0f
        val player = playback.player
        val seekEnabled = duration > 0 && activeVideo != null && player != null && state.playbackError == null
        // Media3 coalesces rapid seeks and suppresses audio during scrubbing without changing
        // playWhenReady. Losing the slider (rotation, PiP, new episode) must release that suppression.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(player, activeVideo?.requestId, landscape, lifecycle) {
            fun cancelScrub() {
                if (player != null && !player.isReleased && player.isScrubbingModeEnabled) {
                    player.setScrubbingModeEnabled(false)
                    seeking = false
                    seekFraction = null
                }
            }
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) cancelScrub() }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                cancelScrub()
            }
        }
        val onSeekChanged: (Float) -> Unit = { value ->
            if (player != null && activeVideo != null && playback.matchesRequest(activeVideo.requestId)) {
                seeking = true
                seekFraction = value
                if (!player.isScrubbingModeEnabled) player.setScrubbingModeEnabled(true)
                // Let the end-of-episode action run only on release, never during a drag past the end.
                player.seekTo((value * duration).toLong().coerceIn(0L, (duration - 1).coerceAtLeast(0)))
            }
        }
        val onSeekFinished: () -> Unit = {
            val value = seekFraction
            if (player != null && !player.isReleased && player.isScrubbingModeEnabled) {
                player.setScrubbingModeEnabled(false)
                if (activeVideo != null && value != null && duration > 0 && playback.matchesRequest(activeVideo.requestId)) {
                    val target = (value * duration).toLong().coerceIn(0, duration)
                    player.seekTo(target)
                    model.savePosition(activeVideo.episodeId, target, activeVideo.requestId, duration)
                }
            }
            seeking = false
            seekFraction = null
        }
        val durationLabel = if (duration > 0) playerTime(duration) else "--:--"

        if (landscape) {
            Column(Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .74f))))
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start = 9.dp, end = 14.dp, top = 24.dp, bottom = 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(playerTime(displayedPosition), modifier = Modifier.widthIn(min = 40.dp).testTag("player_time"),
                        color = Color.White.copy(alpha = .9f), fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
                    PlayerSeekBar(
                        value = fraction,
                        bufferedFraction = bufferedFraction,
                        onValueChange = onSeekChanged,
                        onValueChangeFinished = onSeekFinished,
                        enabled = seekEnabled,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp).testTag("player_seek")
                            .semantics { contentDescription = "播放进度" },
                    )
                    Text(durationLabel, modifier = Modifier.widthIn(min = 40.dp), color = Color.White.copy(alpha = .62f),
                        fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
                }
                Row(
                    Modifier.fillMaxWidth().offset(y = (-4).dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = togglePlayback, enabled = activeVideo != null && playback.player != null,
                        modifier = Modifier.size(34.dp).testTag("player_play_pause")
                        .semantics { contentDescription = if (playback.playWhenReady && !playback.ended) "暂停" else "播放" }) {
                        Icon(if (playback.playWhenReady && !playback.ended) AppIcons.Pause else AppIcons.PlayFilled, null,
                            tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    IconButton(onClick = { model.playEpisode(selected + 1) }, enabled = selected + 1 < detail.episodes.size,
                        modifier = Modifier.size(34.dp).testTag("player_next").semantics { contentDescription = "下一集" }) {
                        Icon(AppIcons.SkipNext, null, tint = Color.White.copy(alpha = if (selected + 1 < detail.episodes.size) 1f else .35f),
                            modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { lockRequested = true },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_touch_lock")
                            .semantics { contentDescription = "锁屏" },
                    ) {
                        Icon(AppIcons.LockOpen, null, tint = Color.White.copy(alpha = .92f), modifier = Modifier.size(20.dp))
                    }
                    TextButton(
                        onClick = { showEpisodes = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.defaultMinSize(minWidth = 0.dp, minHeight = 0.dp)
                            .height(34.dp)
                            .testTag("player_episode_picker")
                            .semantics { contentDescription = "选集" },
                    ) {
                        Text("选集", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    if (!state.offlinePlayback) {
                        DanmakuControl(enabled = state.settings.danmaku.enabled, onToggle = { model.setDanmakuEnabled(!state.settings.danmaku.enabled) })
                        qualityButton()
                    }
                    TextButton(onClick = { showSpeed = !showSpeed; if (showSpeed) showQuality = false },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.defaultMinSize(minWidth = 0.dp, minHeight = 0.dp)
                            .height(34.dp)
                            .testTag("player_speed")
                        .onGloballyPositioned { speedAnchor = it.boundsInRoot() }
                        .semantics { contentDescription = "播放速度，当前${playbackSpeedLabel(state.effectivePlaybackSpeed)}" }) {
                        Text("倍速 ${playbackSpeedLabel(state.effectivePlaybackSpeed)}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    IconButton(onClick = { activity?.requestPlayerFullScreen(false) },
                        modifier = Modifier.size(34.dp).testTag("player_exit_full_screen").semantics { contentDescription = "退出全屏" }) {
                        Icon(AppIcons.FullscreenExit, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        } else {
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
                        value = fraction,
                        bufferedFraction = bufferedFraction,
                        onValueChange = onSeekChanged,
                        onValueChangeFinished = onSeekFinished,
                        enabled = seekEnabled,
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
                                .clickable(onClickLabel = "打开选集") { showEpisodes = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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
                            .onGloballyPositioned { speedAnchor = it.boundsInRoot() }
                            .clickable(onClickLabel = "播放速度") { showSpeed = !showSpeed; if (showSpeed) showQuality = false }
                            .semantics { contentDescription = "播放速度，当前${playbackSpeedLabel(state.effectivePlaybackSpeed)}" }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(playbackSpeedLabel(state.effectivePlaybackSpeed), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        }
}
