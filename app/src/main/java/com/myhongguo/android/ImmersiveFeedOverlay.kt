// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel
import com.myhongguo.android.comments.SeriesReviewFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

@Composable
internal fun FeedStatusPill(card: DramaCard, preview: FeedPreviewUi?, watched: LibraryEntry?) {
    val ended = preview?.ended == true
    val playing = preview?.player != null
    val totalEpisodes = preview?.detail?.episodes?.size?.takeIf { it > 0 } ?: card.episodeCount
    val statusText = when {
        ended -> "第 ${preview?.episode?.index ?: 1} 集已看完"
        watched != null -> "看至第 ${watched.episodeIndex} 集"
        playing -> "试播 · 第 ${preview?.episode?.index ?: 1} 集"
        totalEpisodes > 0 -> "全 $totalEpisodes 集"
        else -> "精选短剧"
    }
    val heat = preview?.detail?.let { detail ->
        when {
            detail.hotScore > 0L -> SeriesReviewFormat.compactWan(detail.hotScore)
            detail.heatText.isNotBlank() -> detail.heatText.removePrefix("红果热度值").removeSuffix("热度").trim()
            else -> ""
        }
    }.orEmpty()
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.46f))
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (ended) Gold else CoralGlow))
        Text(statusText, color = Color.White.copy(alpha = 0.92f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (heat.isNotBlank()) {
            Text("|", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp)
            Text("${heat}热播", color = WarmPeach, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun FeedTitle(card: DramaCard, page: Int, roomy: Boolean, onOpenDetail: () -> Unit) {
    var summaryExpanded by rememberSaveable(card.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = "查看详情", onClick = onOpenDetail)
            .testTag("immersive_detail_$page")
            .padding(end = 2.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = card.title,
            color = Color.White,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = FeedTextShadow),
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = .18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = .95f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
    if (roomy && card.summary.isNotBlank()) {
        Text(
            text = card.summary,
            color = Color.White.copy(alpha = .82f),
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            maxLines = if (summaryExpanded) 3 else 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = FeedTextShadow),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { summaryExpanded = !summaryExpanded },
        )
    }
}

@Composable
internal fun FeedActionRail(card: DramaCard, page: Int, favorite: Boolean, preview: FeedPreviewUi?, model: HongguoViewModel, spacing: Dp,
                           onOpenComments: () -> Unit) {
    val initialFavorite = remember(card.id) { favorite }
    val baseFavorites = preview?.detail?.favorites ?: 0L
    val favoriteDelta = when {
        favorite && !initialFavorite -> 1L
        !favorite && initialFavorite -> -1L
        else -> 0L
    }
    val favoriteCount = if (baseFavorites > 0L) (baseFavorites + favoriteDelta).coerceAtLeast(0L) else 0L
    val commentCount = preview?.episode?.commentCount?.takeIf { it > 0L } ?: card.commentCount
    Column(verticalArrangement = Arrangement.spacedBy(spacing), horizontalAlignment = Alignment.CenterHorizontally) {
        RailAction(
            icon = if (favorite) AppIcons.StarFilled else AppIcons.Star,
            label = formatRailCount(favoriteCount, if (favorite) "已收藏" else "收藏"),
            contentDescription = if (favorite) "取消收藏" else "收藏",
            tint = if (favorite) Gold else Color.White,
            tag = "immersive_favorite_$page",
        ) { model.toggleFavorite(card) }
        RailAction(
            icon = AppIconsMedia.Comment,
            label = formatRailCount(commentCount, "评论"),
            contentDescription = "评论",
            tag = "immersive_comments_$page",
            onClick = onOpenComments,
        )
        RailAction(
            icon = AppIcons.Grid,
            label = "选集",
            contentDescription = "选集",
            tag = "immersive_episodes_$page",
        ) { model.openDrama(card) }
    }
}

/** The button follows the current episode's preview progress. */
@Composable
internal fun FeedPlayButton(card: DramaCard, page: Int, preview: FeedPreviewUi?, watched: LibraryEntry?, roomy: Boolean,
                           model: HongguoViewModel, modifier: Modifier) {
    val episodes = preview?.detail?.episodes.orEmpty()
    val totalEpisodes = episodes.size.takeIf { it > 0 } ?: card.episodeCount
    val resume = if (watched != null || preview?.ended == true) feedResume(card, preview, watched) else null
    val targetEpisode = resume?.let { entry ->
        val checkpoint = historyResume(episodes, entry)
        when {
            watched == null && (checkpoint == null || checkpoint.seriesEnded) -> null
            checkpoint != null -> episodes[checkpoint.episodePosition].index
            entry.completed && entry.episodeIndex < totalEpisodes -> entry.episodeIndex + 1
            else -> entry.episodeIndex
        }
    }
    val ended = preview?.ended == true
    val scale by animateFloatAsState(if (targetEpisode != null) 1.02f else 1f, spring(dampingRatio = .6f), label = "immersive_play_scale")
    val targetProgress = preview?.progress?.coerceIn(0f, 1f) ?: 0f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(260, easing = LinearEasing),
        label = "immersive_play_progress",
    )
    val shape = RoundedCornerShape(12.dp)
    val height = if (roomy) 46.dp else 42.dp
    Surface(
        onClick = {
            val entry = feedResume(card, preview, model.immersiveHistoryFor(card.id))
            val checkpoint = entry?.let { historyResume(episodes, it) }
            val episodeId = if (checkpoint != null) episodes[checkpoint.episodePosition].id else {
                entry?.takeUnless { it.completed }?.episodeId
            }
            val media = episodeId?.let { preview?.takeMedia?.invoke(it) }
            model.playFromPreview(card, entry, preloadedDetail = preview?.detail, media = media)
        },
        shape = shape,
        color = if (ended) Orange else Color.White.copy(alpha = 0.16f),
        border = BorderStroke(
            0.75.dp,
            if (targetEpisode != null) Color(0xFFFFC58A).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.22f),
        ),
        modifier = modifier
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .testTag("immersive_play_$page"),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!ended && animatedProgress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(animatedProgress)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFC94426).copy(alpha = 0.46f),
                                    CoralGlow.copy(alpha = 0.68f),
                                    Color(0xFFFFD099).copy(alpha = 0.76f),
                                )
                            )
                        ),
                )
            }
            AnimatedContent(targetEpisode, transitionSpec = {
                (slideInVertically { it } + fadeIn()).togetherWith(slideOutVertically { -it } + fadeOut())
            }, label = "immersive_play_label") { target ->
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(if (target != null) AppIcons.SkipNext else AppIcons.Play, null, Modifier.size(18.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(if (target != null) "继续播放" else "立即播放", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    if (target != null) Text(" · 第 $target 集", fontSize = 13.sp, color = Color.White.copy(alpha = .88f))
                    else if (totalEpisodes > 0) Text(" · 全 $totalEpisodes 集", fontSize = 13.sp, color = Color.White.copy(alpha = .8f))
                }
            }
        }
    }
}

internal fun feedResume(card: DramaCard, preview: FeedPreviewUi?, saved: LibraryEntry?): LibraryEntry? {
    val episode = preview?.episode ?: return saved
    if (preview.player == null || (!preview.rendered && !preview.ended)) return saved
    if (saved != null) {
        val episodes = preview.detail?.episodes.orEmpty()
        val checkpoint = historyResume(episodes, saved)
        if (checkpoint != null) {
            if (checkpoint.seriesEnded || episodes[checkpoint.episodePosition].id != episode.id) return saved
        } else if (saved.completed || saved.episodeId != episode.id) return saved
    }
    val savedPosition = saved?.takeIf { !it.completed && it.episodeId == episode.id }?.positionMs ?: 0L
    return LibraryEntry(card, episode.id, episode.index, if (preview.ended) 0 else maxOf(savedPosition, preview.positionMs()),
        completed = preview.ended)
}

@Composable
internal fun RailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String = label,
    tint: Color = Color.White,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(tag)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(30.dp))
        Text(
            label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            style = TextStyle(shadow = FeedTextShadow),
        )
    }
}
