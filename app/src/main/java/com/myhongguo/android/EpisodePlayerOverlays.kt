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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.pager.PagerState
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
 * Player overlays stacked above the video surface: seek badge, gesture hud, notices, top bar and
 * the portrait seek preview. Extracted from the episode pager composable for readability.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EpisodePlayerOverlays(
    detail: DramaDetail,
    active: Boolean,
    activeVideo: PreparedVideo?,
    card: DramaCard,
    pip: PlayerPictureInPicture,
    state: HongguoUiState,
    model: HongguoViewModel,
    playback: VideoPlaybackUi,
    context: android.content.Context,
    pager: PagerState,
    selected: Int,
    visibleIndex: Int,
    visibleEpisode: Episode,
    landscape: Boolean,
    touchLocked: Boolean,
    chromeHidden: Boolean,
    inPip: Boolean,
    holdActive: Boolean,
    holdSpeed: Float,
    sheetOpen: Boolean,
    switching: Boolean,
    speedLocked: Boolean,
    anyFavorite: Boolean,
    favoriteBusy: Boolean,
    onPlayerBack: () -> Unit,
    showEpisodesState: MutableState<Boolean>,
    showInfoState: MutableState<Boolean>,
    showMoreState: MutableState<Boolean>,
    moreSubviewState: MutableState<PlayerMoreSubview>,
    showCommentsState: MutableState<Boolean>,
    lockHintState: MutableState<String?>,
    gestureHudState: MutableState<Pair<LandscapeGestureKind, Float>?>,
    renderedGestureHudState: MutableState<Pair<LandscapeGestureKind, Float>?>,
    dragSeekFromState: MutableState<Long?>,
    doubleSpeedHeldState: MutableState<Boolean>,
    seekFractionState: MutableState<Float?>,
    seekingState: MutableState<Boolean>,
) {
    var showEpisodes by showEpisodesState
    var showInfo by showInfoState
    var showMore by showMoreState
    var moreSubview by moreSubviewState
    var showComments by showCommentsState
    var lockHint by lockHintState
    var gestureHud by gestureHudState
    var renderedGestureHud by renderedGestureHudState
    var dragSeekFrom by dragSeekFromState
    var doubleSpeedHeld by doubleSpeedHeldState
    var seekFraction by seekFractionState
    var seeking by seekingState

        val dragFrom = dragSeekFrom
        val dragFraction = seekFraction
        if (dragFrom != null && dragFraction != null && playback.durationMs > 0) {
            val target = (playback.durationMs * dragFraction).toLong()
            SeekDragBadge(target, playback.durationMs, target - dragFrom, Modifier.align(Alignment.Center))
        }
        AnimatedVisibility(
            visible = gestureHud != null && landscape && !touchLocked && !inPip && dragFrom == null,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
        ) {
            renderedGestureHud?.let { (kind, level) -> PlayerGestureHud(kind, level) }
        }
        // 长按期间常驻气泡，锁定切换时短暂提示。
        AnimatedVisibility(
            (doubleSpeedHeld || lockHint != null) && activeVideo != null && !sheetOpen,
            // 沉浸态（含长按临时加速）会隐藏状态栏，statusBarsPadding() 随之归零，
            // 提示会贴到屏幕最顶端，被刘海屏居中的摄像头挖孔挡住，所以沉浸态留出固定安全距离。
            Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .padding(top = if (chromeHidden) 44.dp else 8.dp),
            enter = fadeIn(tween(180)), exit = fadeOut(tween(180)),
        ) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .5f))
                .padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.FastForward, null, Modifier.size(16.dp), tint = Color.White)
                val label = when {
                    doubleSpeedHeld && speedLocked -> "已锁定 ${playbackSpeedLabel(holdSpeed)}，下滑解除"
                    doubleSpeedHeld -> "${playbackSpeedLabel(holdSpeed)} 临时加速中 · 下滑锁定"
                    else -> lockHint.orEmpty()
                }
                val seekHint = if (doubleSpeedHeld && !landscape) " · 横滑调进度" else ""
                Text(" $label$seekHint", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        val noticeText = state.settings.playerNotice
        AnimatedVisibility(
            visible = !holdActive && !inPip && noticeText != null,
            // 跟随加速提示的沉浸态偏移一起下移，避免两条提示在刘海屏上叠在一起。
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .padding(top = if (chromeHidden) 84.dp else 54.dp),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(180)),
        ) {
            if (noticeText != null) {
                Text(
                    noticeText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = .70f))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("player_notice"),
                )
            }
        }

        if (!touchLocked) AnimatedVisibility(!chromeHidden, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            if (landscape) {
                PlayerTopBar(episodeIndex = visibleEpisode.index.takeUnless { switching }, episodeCount = detail.episodes.size,
                    episodeCountLabel = detail.episodeCountLabel(),
                    statusBarInsets = WindowInsets(0, 0, 0, 0),
                    onBack = onPlayerBack,
                    onShowEpisodes = { showEpisodes = true },
                    title = detail.title,
                    onTitle = { showInfo = true },
                    onPictureInPicture = if (pip.supported && activeVideo != null) {
                        { if (!pip.enter()) Toast.makeText(context, "系统未允许小窗播放，可在系统设置中为本应用开启画中画", Toast.LENGTH_LONG).show() }
                    } else null,
                    showSystemStatus = true,
                    onMore = { moreSubview = PlayerMoreSubview.MAIN; showMore = true })
            } else {
                PortraitPlayerTopBar(
                    episodeIndex = visibleEpisode.index.takeUnless { switching },
                    sleepBadge = state.settings.sleepTimer.badgeText,
                    backgroundPlayback = state.settings.backgroundPlayback,
                    onBack = onPlayerBack,
                    onSleepBadge = { moreSubview = PlayerMoreSubview.TIMER; showMore = true },
                    onMore = { moreSubview = PlayerMoreSubview.MAIN; showMore = true },
                )
            }
        }

        AnimatedVisibility(!chromeHidden, Modifier.align(Alignment.BottomEnd), enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            val initialFavorite = remember(detail.id) { anyFavorite }
            val favoriteDelta = when {
                anyFavorite && !initialFavorite -> 1L
                !anyFavorite && initialFavorite -> -1L
                else -> 0L
            }
            val displayFavorites = if (detail.favorites > 0L) (detail.favorites + favoriteDelta).coerceAtLeast(0L) else 0L
            val currentEpisodeCommentCount = detail.episodes.getOrNull(selected)?.commentCount ?: 0L
            Column(Modifier.windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                .only(WindowInsetsSides.End + WindowInsetsSides.Bottom))
                .padding(end = 12.dp, bottom = if (landscape) 84.dp else 118.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                PlayerRailAction(
                    text = formatRailCount(displayFavorites, if (anyFavorite) "已收藏" else "收藏"),
                    icon = if (anyFavorite) AppIcons.StarFilled else AppIcons.Star,
                    tint = if (anyFavorite) Orange else Color.White,
                    label = if (anyFavorite) "取消收藏" else "收藏",
                    tag = "player_favorite_options",
                    enabled = !favoriteBusy && active,
                    onClick = { model.toggleFavorite(card) },
                )
                if (!state.offlinePlayback) PlayerRailAction(
                    text = formatRailCount(currentEpisodeCommentCount, "评论"),
                    icon = AppIconsMedia.Comment,
                    label = "本集评论",
                    tag = "player_episode_comments",
                    enabled = active && !sheetOpen && !pager.isScrollInProgress && visibleIndex == selected,
                    onClick = { showComments = true },
                )
            }
        }

        // Portrait floating time preview while scrubbing the ultra-thin seek bar.
        if (!landscape && seeking && dragFrom == null && playback.durationMs > 0) {
            val previewPos = seekFraction?.let { (playback.durationMs * it).toLong() } ?: playback.positionMs
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 128.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.70f))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(playerTime(previewPos), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(" / ${playerTime(playback.durationMs)}", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
            }
        }
}
