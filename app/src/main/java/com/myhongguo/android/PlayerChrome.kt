package com.myhongguo.android

import com.hongguo.account.AccountViewModel

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSessionStatus
import com.myhongguo.android.danmaku.DanmakuOverlay
import com.myhongguo.android.danmaku.DanmakuPrefs
import androidx.media3.common.Player
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortraitPlayerTopBar(
    episodeIndex: Int?,
    sleepBadge: String?,
    backgroundPlayback: Boolean,
    onBack: () -> Unit,
    onSleepBadge: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeInsets = WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Row(
        modifier
            .fillMaxWidth()
            .testTag("player_top_bar")
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .50f), Color.Transparent)))
            .windowInsetsPadding(safeInsets)
            .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("player_back").semantics { contentDescription = "返回详情" },
        ) {
            Icon(AppIcons.ChevronLeft, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        if (episodeIndex != null) Text(
            "第 $episodeIndex 集",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.testTag("player_episode_label"),
        )
        if (sleepBadge != null) {
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Orange.copy(alpha = 0.42f), RoundedCornerShape(50))
                    .testTag("player_sleep_timer_badge")
                    .clickable(onClickLabel = "定时关闭：$sleepBadge", onClick = onSleepBadge)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(AppIconsMedia.Bedtime, null, tint = Orange, modifier = Modifier.size(12.dp))
                Text(sleepBadge, color = Orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        if (backgroundPlayback) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Orange.copy(alpha = 0.20f))
                    .border(1.dp, Orange.copy(alpha = 0.42f), CircleShape)
                    .testTag("player_background_badge")
                    .clickable(onClickLabel = "后台播放已开启", onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIconsMedia.Headphones, null, tint = Orange, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
        }
        IconButton(
            onClick = onMore,
            modifier = Modifier.testTag("player_more").semantics { contentDescription = "更多设置" },
        ) {
            Icon(AppIcons.MoreVert, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}


@Composable
internal fun PlayerRailAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String,
                             enabled: Boolean, onClick: () -> Unit, tint: Color = Color.White) {
    Column(Modifier.widthIn(min = 48.dp).heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).testTag(tag)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(text, fontSize = 11.sp, color = Color.White, maxLines = 1)
    }
}


/** Full screen 剧集详情: cover, title, episode count and the story, with a way on to 选集. */
@Composable
internal fun DramaInfo(detail: DramaDetail, selected: Int, modifier: Modifier = Modifier, onEpisodes: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Cover(detail.cover, detail.title, Modifier.width(84.dp).aspectRatio(DramaPosterRatio))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(detail.title, modifier = Modifier.testTag("player_info_title"), fontSize = 19.sp, lineHeight = 26.sp,
                fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("${detail.episodeCountLabel()} · 正在看第 ${detail.episodes[selected].index} 集",
                color = Color.White.copy(alpha = .62f), fontSize = 13.sp)
        }
    }
    Spacer(Modifier.height(18.dp))
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("故事简介", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(detail.summary.ifBlank { "暂无简介" }, modifier = Modifier.testTag("player_info_summary"),
            color = Color.White.copy(alpha = .72f), fontSize = 14.sp, lineHeight = 23.sp)
    }
    TextButton(onClick = onEpisodes, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("player_info_episodes")) {
        Text("选集 · ${detail.episodeCountLabel("全")}", color = Color.White, fontSize = 14.sp)
        Icon(AppIcons.ChevronRight, null, tint = Color.White.copy(alpha = .8f), modifier = Modifier.size(20.dp))
    }
}

private const val PlayerEpisodeRangeSize = 30


/** Jump within the continuous grid without changing the playing episode. */
@Composable
internal fun PlayerEpisodeRanges(episodes: List<Episode>, selected: Int, grid: LazyGridState) {
    val scope = rememberCoroutineScope()
    val tabs = rememberLazyListState(initialFirstVisibleItemIndex = selected / PlayerEpisodeRangeSize)
    var target by remember(grid) { mutableIntStateOf(selected) }
    val activeRange by remember(grid, episodes.size) {
        derivedStateOf {
            val first = grid.firstVisibleItemIndex
            // A short final range cannot always scroll to the top. Keep an explicit jump highlighted there.
            val anchor = when {
                grid.canScrollForward -> first
                target >= first -> target
                else -> episodes.lastIndex
            }
            anchor / PlayerEpisodeRangeSize
        }
    }
    LaunchedEffect(activeRange) {
        val layout = tabs.layoutInfo
        if (layout.visibleItemsInfo.none {
                it.index == activeRange && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
            }) tabs.scrollToItem(activeRange)
    }
    LazyRow(Modifier.fillMaxWidth().testTag("player_episode_ranges"), state = tabs,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(episodes.lastIndex / PlayerEpisodeRangeSize + 1) { range ->
            val start = range * PlayerEpisodeRangeSize
            val end = minOf(start + PlayerEpisodeRangeSize - 1, episodes.lastIndex)
            val active = range == activeRange
            Box(
                Modifier.testTag("player_episode_range_$range")
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) Orange else Color.Transparent)
                    .quietSelectable(active) {
                        target = start
                        scope.launch { grid.scrollToItem(start) }
                    }
                    .heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${episodes[start].index}-${episodes[end].index}", color = Color.White.copy(alpha = if (active) 1f else .75f),
                    fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}


/**
 * The episode grid, current episode highlighted and scrolled into view. The grid stops at [maxGridHeight], or without
 * one fills whatever height [modifier] gives the chooser.
 */
@Composable
internal fun EpisodeChooser(detail: DramaDetail, selected: Int, modifier: Modifier = Modifier, maxGridHeight: Dp? = null,
                           downloadedEpisodeIds: Set<String> = emptySet(),
                           following: Boolean = false,
                           onToggleFollowing: (() -> Unit)? = null,
                           newAfter: Int? = null,
                           onChoose: (Int) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(detail.title, modifier = Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (onToggleFollowing != null && (detail.serializing == true || following)) {
                FollowSeriesButton(detail, following, onToggleFollowing)
            }
        }
        val cachedNote = if (downloadedEpisodeIds.isNotEmpty()) " · 已缓存 ${downloadedEpisodeIds.size} 集" else ""
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("${detail.episodeCountLabel()} · 当前第 ${detail.episodes[selected].index} 集$cachedNote",
                color = Color.White.copy(alpha = .65f), fontSize = 12.sp)
            if (detail.serializing == true && detail.updateFrequency.isNotBlank()) {
                Text(detail.updateFrequency, color = Color.White.copy(alpha = .8f), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val grid = key(detail.id, selected) { rememberLazyGridState(initialFirstVisibleItemIndex = (selected / 5) * 5) }
        if (detail.episodes.size > PlayerEpisodeRangeSize) PlayerEpisodeRanges(detail.episodes, selected, grid)
        LazyVerticalGrid(columns = GridCells.Fixed(5), state = grid,
            modifier = (if (maxGridHeight != null) Modifier.heightIn(max = maxGridHeight) else Modifier.weight(1f, fill = false))
                .fillMaxWidth().testTag("player_episode_list"),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            itemsIndexed(detail.episodes, key = { _, episode -> episode.id }) { index, episode ->
                val isCached = episode.id in downloadedEpisodeIds
                val newEpisode = following && newAfter != null && episode.index > newAfter
                val playing = index == selected
                Surface(color = if (playing) Orange else Color.White.copy(alpha = .08f), shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.height(44.dp).testTag("player_episode_$index")
                        .semantics {
                            this.selected = playing
                            when {
                                newEpisode && isCached -> stateDescription = "新集，已缓存"
                                newEpisode -> stateDescription = "新集"
                                isCached -> stateDescription = "已缓存"
                            }
                        }
                        .clip(RoundedCornerShape(11.dp)).clickable { onChoose(index) }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("${episode.index}", color = Color.White, fontSize = 14.sp)
                        if (newEpisode) {
                            Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(6.dp)
                                .clip(CircleShape).background(if (playing) Color.White else Orange))
                        }
                        if (isCached) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (playing) Color.White else StatusOk)
                            )
                        }
                    }
                }
            }
        }
    }
}


/** Stable safe area: transient system bars must never move these controls into the status bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerTopBar(
    episodeIndex: Int?,
    episodeCount: Int,
    onBack: () -> Unit,
    onShowEpisodes: () -> Unit,
    modifier: Modifier = Modifier,
    statusBarInsets: WindowInsets = WindowInsets.statusBarsIgnoringVisibility,
    cutoutInsets: WindowInsets = WindowInsets.displayCutout,
    /** Shown in full screen, where the drama title is otherwise out of sight. */
    title: String? = null,
    /** 小窗播放; null where the device has no picture-in-picture. */
    onPictureInPicture: (() -> Unit)? = null,
    /** Whether the drama is in either favorites list; drives the star shown with [onFavorites]. */
    favorite: Boolean = false,
    /** 收藏选项; only full screen passes it, portrait keeps 收藏 beside the title above the seek bar. */
    onFavorites: (() -> Unit)? = null,
    /** Opens the drama's detail page from [title]; only the title's words and chevron respond. */
    onTitle: (() -> Unit)? = null,
    /** Shows live system clock and battery in landscape full screen while the system status bar is hidden. */
    showSystemStatus: Boolean = false,
    /** Opens the More settings side panel in landscape full screen. */
    onMore: (() -> Unit)? = null,
    episodeCountLabel: String = "共 $episodeCount 集",
) {
    val safeInsets = statusBarInsets.union(cutoutInsets).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(modifier.fillMaxWidth().testTag("player_top_bar")
        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .48f), Color.Transparent)))
        .windowInsetsPadding(safeInsets).padding(start = 9.dp, end = 14.dp, top = if (title != null) 6.dp else 9.dp, bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("player_back")
                .semantics { contentDescription = if (title != null) "退出全屏" else "返回详情" }) {
                Icon(AppIcons.ChevronLeft, null, tint = Color.White, modifier = Modifier.size(34.dp))
            }
            val labelSize = if (LocalConfiguration.current.screenWidthDp < 360) 14.sp else 16.sp
            Row(Modifier.weight(1f).testTag("player_episode_label"), verticalAlignment = Alignment.CenterVertically) {
                if (title != null) {
                    // The episode count keeps its width; a long title gives way with an ellipsis.
                    Row(Modifier.weight(1f, fill = false).heightIn(min = 44.dp).testTag("player_top_title")
                        .then(if (onTitle != null) Modifier.clickable(onClickLabel = "打开短剧详情", onClick = onTitle) else Modifier),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(title, modifier = Modifier.weight(1f, fill = false), color = Color.White, fontSize = labelSize,
                            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (onTitle != null) Icon(AppIcons.ChevronRight, null, tint = Color.White.copy(alpha = .8f),
                            modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                if (episodeIndex != null) Text("第 $episodeIndex 集 / $episodeCountLabel", color = Color.White, fontSize = labelSize,
                    fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }
            if (onFavorites != null) IconButton(onClick = onFavorites,
                modifier = Modifier.testTag("player_favorite_options").semantics { contentDescription = if (favorite) "取消收藏" else "收藏" }) {
                Icon(if (favorite) AppIcons.StarFilled else AppIcons.Star, null,
                    tint = if (favorite) Orange else Color.White, modifier = Modifier.size(24.dp))
            }
            if (showSystemStatus) {
                Spacer(Modifier.width(6.dp))
                PlayerSystemStatusIndicator()
            }
            if (onMore != null) IconButton(
                onClick = onMore,
                modifier = Modifier.testTag("player_more").semantics { contentDescription = "更多设置" },
            ) {
                Icon(AppIcons.MoreVert, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}


@Composable
internal fun SeekDragBadge(targetMs: Long, durationMs: Long, deltaMs: Long, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = .55f))
        .padding(horizontal = 20.dp, vertical = 12.dp).testTag("player_drag_seek"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${playerTime(targetMs)} / ${playerTime(durationMs)}", color = Color.White, fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold)
        val seconds = kotlin.math.abs(deltaMs) / 1000
        Text(if (deltaMs >= 0) "快进 $seconds 秒" else "快退 $seconds 秒", color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
    }
}


/** While locked, tapping the video or pressing Back reveals the one control that can unlock it. */
@Composable
internal fun LockedPlayerOverlay(timeout: Long, onUnlock: () -> Unit) {
    var revealCount by remember { mutableIntStateOf(0) }
    var showUnlock by remember(revealCount) { mutableStateOf(true) }
    LaunchedEffect(revealCount, timeout) {
        delay(timeout)
        showUnlock = false
    }
    BackHandler { revealCount++ }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().testTag("player_locked_surface").clickable(
            interactionSource = null,
            indication = null,
            onClickLabel = "显示解锁按钮",
            onClick = { revealCount++ },
        ))
        if (showUnlock) {
            PlayerLockButton(locked = true, modifier = Modifier.align(Alignment.CenterStart), onClick = onUnlock)
        }
    }
}


@Composable
internal fun PlayerLockButton(locked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = if (locked) "解锁" else "锁屏"
    Surface(
        onClick = onClick,
        modifier = modifier
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
            .padding(start = 12.dp)
            .testTag(if (locked) "player_touch_unlock" else "player_touch_lock"),
        color = Color.Black.copy(alpha = .54f),
        contentColor = Color.White,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.size(width = 42.dp, height = 44.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(if (locked) AppIcons.Lock else AppIcons.LockOpen, null, Modifier.size(17.dp))
            Text(label, fontSize = 10.sp)
        }
    }
}

internal const val EpisodeSlideMillis = 320
internal const val EpisodeSwitchLoadingDelayMillis = 300L
internal const val FullScreenControlsMillis = 4_000L


@Composable
internal fun EpisodePlaceholder(index: Int) {
    CircularProgressIndicator(
        modifier = Modifier.size(32.dp).testTag("episode_placeholder_$index")
            .semantics { contentDescription = "正在切换剧集" },
        color = Color.White, strokeWidth = 2.dp,
    )
}


internal fun playerTime(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}


internal fun preparationLabel(stage: String): String = when {
    stage.contains("download", true) || stage.contains("下载") -> "正在缓冲本集视频"
    stage.contains("decrypt", true) || stage == "processing" || stage.contains("解密") -> "正在准备画面"
    stage.contains("remux", true) || stage.contains("strip", true) || stage.contains("封装") -> "即将开始播放"
    stage == "ready" || stage == "cached" -> "即将开始播放"
    // 取源阶段偶发抖动时这里会多停几百毫秒：给一句“正在连接片源”，比笼统的“正在加载视频”更像在干活。
    stage.contains("resolv", true) || stage.contains("解析", true) -> "正在连接片源"
    else -> "正在加载视频"
}
