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

internal val Gold = Color(0xFFFFC56B)
internal val CoralGlow = Color(0xFFFF805F)
internal val WarmPeach = Color(0xFFFFD0B8)
internal val FeedTextShadow = Shadow(color = Color.Black.copy(alpha = 0.65f), offset = Offset(0f, 2f), blurRadius = 8f)

/** Pager position and open comments describe the feed owned by this ViewModel. */
@Composable
internal fun ImmersiveHome(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel = viewModel(),
    railClearance: Dp = 0.dp,
    onVideoSurfaceVisible: ((Boolean) -> Unit)? = null,
    onCommentsVisibilityChanged: (Boolean) -> Unit = {},
    onCommentsLogin: () -> Unit = { model.selectTab(AppTab.ACCOUNT) },
) = key(model) {
    val items = state.home.items
    val wide = isWideLayout()
    val hostedVideo = items.isNotEmpty() && LocalImmersiveSurfaceHosted.current && model.immersivePlayback.surfaceHasFrame
    val previewEnabled = LocalPageActive.current && state.tab == AppTab.HOME && state.series.selectedCard == null && !state.playerOpen
    var commentsCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var commentsRequested by rememberSaveable { mutableStateOf(false) }
    val hasCommentsCard = previewEnabled && commentsCardId != null && items.any { it.id == commentsCardId }
    val drawerFraction by animateFloatAsState(
        targetValue = if (hasCommentsCard && commentsRequested) 1f else 0f,
        animationSpec = tween(260),
        label = "immersive_comments_reveal",
        finishedListener = { if (it == 0f && !commentsRequested) commentsCardId = null },
    )
    val commentsVisible = hasCommentsCard && (commentsRequested || drawerFraction > 0f)
    var topHolding by remember { mutableStateOf(false) }
    val reportCommentsVisibility by rememberUpdatedState(onCommentsVisibilityChanged)
    LaunchedEffect(previewEnabled) {
        if (!previewEnabled) {
            commentsRequested = false
            commentsCardId = null
        }
    }
    if (commentsVisible) {
        DisposableEffect(Unit) {
            reportCommentsVisibility(true)
            onDispose { reportCommentsVisibility(false) }
        }
    }
    val dismissComments = { commentsRequested = false }
    BackHandler(enabled = commentsVisible, onBack = dismissComments)

    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (hostedVideo) Color.Transparent else Color.Black)
            .then(if (commentsVisible) Modifier.imePadding() else Modifier)
            .homeFeedSwipe(
                current = state.homeFeed,
                enabled = !commentsVisible && !topHolding,
                onSwitch = model::selectHomeFeed,
            )
            .clipToBounds()
            .testTag("immersive_home"),
    ) {
        val drawerHeight = episodeCommentsDrawerHeight(maxHeight)
        val revealHeight = if (commentsVisible) drawerHeight * drawerFraction else 0.dp
        val previewHeight = (maxHeight - revealHeight).coerceAtLeast(1.dp)
        when {
            items.isEmpty() && (state.home.loading || !state.home.loaded) -> Column(
                Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.history.firstOrNull()?.let { entry ->
                    OutlinedButton(onClick = {
                        val resume = model.immersiveHistoryFor(entry.card.id) ?: entry
                        val media = model.immersivePlayback.takeForFeed(entry.card.id, state.historyOwnerId, state.settings.playbackQuality)
                        model.playFromPreview(entry.card, resume, media = media)
                    },
                        modifier = Modifier.testTag("immersive_loading_continue")) {
                        Text("继续观看 · ${entry.card.title}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    val loadingLabel = if (state.homeFeed == HomeFeed.LIVE_ACTION) "正在加载真人剧…" else "正在查找新推荐…"
                    Text(loadingLabel, Modifier.padding(start = 12.dp), color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                }
            }
            items.isEmpty() -> Column(Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.home.error ?: "这一组暂时没有剧集", color = Color.White, fontSize = 15.sp)
                OutlinedButton(onClick = model::retryHome, modifier = Modifier.testTag("immersive_retry")) {
                    Text("重新加载", color = Color.White)
                }
            }
            else -> {
                // A saved page index belongs to the same recommendation list, including its first card.
                val pager = key(state.homeFeed, items.first().id) { rememberPagerState(pageCount = { items.size }) }
                // 从播放器回到首页时，把试播区翻到刚刚在播的那部剧：整部剧播完自动接档下一部后，
                // 首页原来那一页的预览会停在上一部，点进去又播旧剧。
                LaunchedEffect(state.feedFollowCardId, items) {
                    val followId = state.feedFollowCardId ?: return@LaunchedEffect
                    val index = items.indexOfFirst { it.id == followId }
                    if (index < 0) {
                        // 这一组推荐里没有那部剧，等它加载完就放弃这次跟随。
                        if (state.home.loaded && !state.home.loading) model.consumeFeedFollow()
                        return@LaunchedEffect
                    }
                    if (pager.currentPage != index) runCatching { pager.scrollToPage(index) }
                    model.consumeFeedFollow()
                }
                val home = state.home
                val canLoadMore = previewEnabled && home.loaded && !home.loading && !home.loadingMore &&
                    home.hasMore && home.error == null
                LaunchedEffect(pager.currentPage, items.size, canLoadMore) {
                    if (canLoadMore && pager.currentPage >= items.size - 3) model.loadMoreHome()
                }
                CoverPreloadEffect(items, { pager.currentPage }, { items.size })
                // The settled page is the only feed card that can play or claim the returned player.
                val settledPage = pager.settledPage
                val settledCard = items.getOrNull(settledPage)
                LaunchedEffect(settledCard?.id) {
                    settledCard?.id?.let(model::onHomeCardViewed)
                }
                val feedKey = items.first().id
                val preview = rememberFeedPreview(settledCard, previewEnabled, state.historyOwnerId, state.settings.playbackQuality, model,
                    feedKey = feedKey) {
                    previewEnabled && commentsCardId == null && !pager.isScrollInProgress &&
                        items.getOrNull(pager.currentPage)?.id == settledCard?.id && model.state.value.homeFeed == state.homeFeed
                }
                val app = LocalContext.current.applicationContext
                val frames = remember(feedKey, state.homeFeed, state.historyOwnerId, state.settings.playbackQuality) {
                    if (state.homeFeed == HomeFeed.GUESS) RecentFeedFrames(cacheDir = { app.cacheDir }) else null
                }
                LifecycleEventEffect(Lifecycle.Event.ON_STOP) { frames?.clear() }
                DisposableEffect(frames) { onDispose { frames?.close() } }
                val nearPage = pager.currentPage
                LaunchedEffect(frames, nearPage, items, previewEnabled) {
                    if (previewEnabled) frames?.warm(listOf(nearPage, nearPage - 1, nearPage + 1, nearPage - 2, nearPage + 2)
                        .mapNotNull { items.getOrNull(it)?.id })
                }
                val dragging = pager.isScrollInProgress
                val playingEpisodeId = preview.episode?.id
                LaunchedEffect(frames, preview.player, preview.cardId, playingEpisodeId, preview.rendered, preview.failed, dragging) {
                    val id = preview.cardId ?: return@LaunchedEffect
                    if (preview.failed) {
                        frames?.forget(id)
                    } else if (preview.rendered && preview.player != null && playingEpisodeId != null) {
                        frames?.capture(model.immersivePlayback, preview.player, id, playingEpisodeId,
                            preview.detail, model.immersiveHistoryFor(id))
                    }
                }
                RecommendationPreloadEffect(state, model) {
                    val page = pager.settledPage
                    if (preview.rendered && !pager.isScrollInProgress && items.getOrNull(page)?.id == preview.cardId)
                        items.getOrNull(page + 1)
                    else null
                }
                val commentsCard = settledCard?.takeIf { commentsVisible && it.id == commentsCardId }
                if (LocalImmersiveSurfaceHosted.current && preview.player != null && commentsCard == null) {
                    // Keep the playing page as the anchor even after the drag crosses the halfway point.
                    // Use the pager's stride, since the full-size video host can extend behind the bottom bar.
                    DisposableEffect(preview.player, pager, settledPage) {
                        val unfollow = model.immersivePlayback.followFeedPage(preview.player) {
                            val distance = settledPage - pager.currentPage - pager.currentPageOffsetFraction
                            (distance * pager.layoutInfo.pageSize).roundToInt()
                        }
                        onDispose(unfollow)
                    }
                }
                LaunchedEffect(settledCard?.id, commentsCardId) {
                    if (commentsCardId != null && commentsCardId != settledCard?.id) {
                        commentsRequested = false
                        commentsCardId = null
                    }
                }
                topHolding = preview.holding
                if (onVideoSurfaceVisible != null && previewEnabled && preview.rendered && preview.player != null) {
                    DisposableEffect(onVideoSurfaceVisible) {
                        onVideoSurfaceVisible(true)
                        onDispose { onVideoSurfaceVisible(false) }
                    }
                }
                var pagerOriginInWindow by remember { mutableStateOf(Offset.Zero) }
                VerticalPager(state = pager, modifier = Modifier.fillMaxSize()
                    .onGloballyPositioned { pagerOriginInWindow = it.positionInWindow() }.testTag("immersive_feed"), userScrollEnabled = !commentsVisible,
                    key = { items.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1) { page ->
                    val card = items.getOrNull(page) ?: return@VerticalPager
                    val watched = model.immersiveHistoryFor(card.id)
                    val drawerOpen = commentsCard?.id == card.id
                    val visible by remember(pager, page) {
                        derivedStateOf { kotlin.math.abs(pager.currentPage - page + pager.currentPageOffsetFraction) < 1f }
                    }
                    // The pager retains its full page size; only the settled player's viewport is resized.
                    Box(Modifier.fillMaxSize()) {
                        ImmersiveFeedPage(card, page, state.chaseFavorites.any { it.entry.card.id == card.id }, watched, model,
                            preview.takeIf { it.cardId == card.id }, railClearance, drawerOpen,
                            frame = frames?.find(card, watched, playingEpisodeId.takeIf { preview.cardId == card.id }),
                            pagerOriginInWindow = pagerOriginInWindow,
                            visible = visible && previewEnabled,
                            openingPlayer = state.series.selectedCard?.id == card.id && !state.playerReturnsToDetail,
                            modifier = if (drawerOpen) Modifier.fillMaxWidth().height(previewHeight) else Modifier.fillMaxSize(),
                            onDismissComments = dismissComments,
                            onOpenComments = {
                                if (previewEnabled && pager.settledPage == page && !pager.isScrollInProgress) {
                                    preview.hold(false)
                                    commentsCardId = card.id
                                    commentsRequested = true
                                }
                            })
                    }
                }
                // On the last page, say why nothing follows instead of letting the swipe silently do nothing.
                if (!commentsVisible && !home.loading && pager.currentPage >= items.lastIndex) {
                    val (message, action, onAction) = when {
                        home.error != null -> Triple(home.error, "重试",
                            if (home.hasMore) model::loadMoreHome else model::retryHome)
                        home.loadingMore -> Triple("正在加载更多…", null, {})
                        !home.hasMore -> Triple("已经看到最后一部了", "刷新", model::refreshHome)
                        else -> Triple(null, null, {})
                    }
                    if (message != null) Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 24.dp + railClearance, end = 24.dp)
                        .clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = .62f))
                        .padding(start = 16.dp, end = if (action != null) 4.dp else 16.dp).heightIn(min = 40.dp)
                        .testTag("immersive_feed_end"), verticalAlignment = Alignment.CenterVertically) {
                        Text(message, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
                        if (action != null) TextButton(onClick = onAction, modifier = Modifier.testTag("immersive_feed_end_action")) {
                            Text(action, color = Gold, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (commentsCard != null) {
                    ImmersiveEpisodeComments(
                        card = commentsCard,
                        previewDetail = preview.detail,
                        previewEpisodeId = preview.episode?.id,
                        model = model,
                        accountModel = accountModel,
                        onLogin = onCommentsLogin,
                        onDismiss = dismissComments,
                        modifier = Modifier.align(Alignment.BottomCenter).offset(y = drawerHeight - revealHeight)
                            .fillMaxWidth().height(drawerHeight),
                    )
                }
            }
        }
        if (commentsVisible) return@BoxWithConstraints
        val topBarAlpha by animateFloatAsState(if (topHolding) 0.14f else 1f, tween(200), label = "immersive_top_alpha")
        // Clean floating top bar: symmetrical refresh/search icons + centered underline channel tabs.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(topBarAlpha)
                .statusBarsPadding()
                .padding(top = if (wide) 2.dp else 6.dp, start = 10.dp + railClearance, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = model::refreshHome, modifier = Modifier.testTag("immersive_refresh")) {
                val refreshLabel = if (state.homeFeed == HomeFeed.LIVE_ACTION) "刷新真人剧" else "刷新推荐"
                Icon(AppIcons.Refresh, refreshLabel, tint = Color.White.copy(alpha = 0.92f))
            }

            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val tabs = rememberTabIndicator()
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .slidingIndicator(
                            state = tabs,
                            selected = state.homeFeed,
                            color = CoralGlow,
                            width = 18.dp,
                            height = 2.8.dp,
                            bottom = 3.dp,
                        ),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeFeedOrder.forEach { feed ->
                        val label = when (feed) {
                            HomeFeed.LIVE_ACTION -> "真人剧"
                            HomeFeed.COMIC -> "漫剧"
                            else -> "推荐"
                        }
                        val selected = state.homeFeed == feed
                        val color by animatedTabColor(selected, Color.White, Color.White.copy(alpha = 0.60f))
                        Box(
                            modifier = Modifier
                                .tabAnchor(tabs, feed)
                                .revealSelectedHomeFeed(selected)
                                .quietSelectable(selected) { model.selectHomeFeed(feed) }
                                .heightIn(min = 40.dp)
                                .padding(horizontal = 2.dp)
                                .testTag("immersive_feed_${feed.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = color,
                                fontSize = animatedTabSize(selected, 17.sp, 15.sp),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                style = TextStyle(shadow = FeedTextShadow),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            IconButton(onClick = { model.selectTab(AppTab.SEARCH) }, modifier = Modifier.testTag("immersive_search")) {
                Icon(AppIcons.Search, "搜索", tint = Color.White.copy(alpha = 0.92f))
            }
        }
    }
}

@Composable
internal fun ImmersiveEpisodeComments(
    card: DramaCard,
    previewDetail: DramaDetail?,
    previewEpisodeId: String?,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    onLogin: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val currentDetail = previewDetail?.takeIf { it.id == card.id && it.episodes.isNotEmpty() }
    var fallbackDetail by remember(card.id) { mutableStateOf<DramaDetail?>(null) }
    var failed by remember(card.id) { mutableStateOf(false) }
    var attempt by remember(card.id) { mutableIntStateOf(0) }
    LaunchedEffect(card.id, currentDetail?.id, attempt) {
        if (currentDetail != null) return@LaunchedEffect
        failed = false
        try {
            val detail = model.previewCommentsDetail(card)
            fallbackDetail = detail.takeIf { it.id == card.id && it.episodes.isNotEmpty() }
            failed = fallbackDetail == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val detail = currentDetail ?: fallbackDetail
    val episode = detail?.episodes?.let { episodes ->
        episodes.firstOrNull { it.id == previewEpisodeId } ?: episodes.firstOrNull()
    }
    if (detail == null || episode == null) {
        EpisodeCommentsDrawerPlaceholder(
            message = if (failed) "未能读取试播分集" else "正在读取试播分集…",
            loading = !failed,
            onRetry = { failed = false; attempt++ },
            onDismiss = onDismiss,
            modifier = modifier,
        )
        return
    }
    val accountState by accountModel.state.collectAsStateWithLifecycle()
    val owner = model.episodeCommentOwner.takeIf { accountState.sessionStatus == AccountSessionStatus.LOGGED_IN }
    EpisodeCommentsDrawer(
        seriesId = detail.id,
        episodeId = episode.id,
        episodeNumber = episode.index.coerceAtLeast(1),
        accountKey = owner,
        onLogin = onLogin,
        onDismiss = onDismiss,
        modifier = modifier,
        loadPage = { cursor -> model.loadEpisodeComments(detail.id, episode.id, cursor, expectedOwner = owner) },
        sendComment = { text -> model.sendEpisodeComment(detail.id, episode.id, text, expectedOwner = owner) },
    )
}

@Composable
internal fun ImmersiveFeedPage(card: DramaCard, page: Int, favorite: Boolean, watched: LibraryEntry?,
                              model: HongguoViewModel, preview: FeedPreviewUi?, railClearance: Dp,
                              commentsVisible: Boolean, frame: RecentFeedFrames.Frame?, pagerOriginInWindow: Offset, visible: Boolean,
                              openingPlayer: Boolean, modifier: Modifier,
                              onDismissComments: () -> Unit, onOpenComments: () -> Unit) {
    val playing = preview?.player
    val surfaceHosted = LocalImmersiveSurfaceHosted.current
    val sharedSurface = surfaceHosted && model.immersivePlayback.hasSurfaceFor(card.id)
    val sharedPicture = sharedSurface && model.immersivePlayback.surfaceHasFrame
    val viewport = if (sharedSurface && playing != null && commentsVisible) {
        Modifier.onGloballyPositioned {
            model.immersivePlayback.updateSurfaceViewport(playing, Rect(it.positionInRoot(), it.size.toSize()))
        }
    } else Modifier
    val wide = isWideLayout()
    val chromeAlpha by animateFloatAsState(if (preview?.holding == true) 0.14f else 1f, tween(200), label = "immersive_chrome_alpha")
    BoxWithConstraints(modifier.then(viewport).clipToBounds()
        .background(if (sharedPicture) Color.Transparent else Color.Black).testTag("immersive_page_$page")) {
        val roomy = maxHeight >= 520.dp
        val topScrim = if (wide) minOf(108.dp, maxHeight * .28f) else 108.dp
        val bottomScrim = if (wide) minOf(220.dp, maxHeight * .46f) else if (roomy) 236.dp else 196.dp
        // A prepared player may still have no visible frame. Reveal the shared surface only for this card.
        val showPoster = if (surfaceHosted) !sharedPicture
            else preview?.rendered != true && preview?.waitingForReturnedFrame != true
        if (!openingPlayer && showPoster) {
            if (frame != null && preview?.failed != true) {
                ReturnFeedFrame(frame, model.immersivePlayback.hostBoundsInWindow, pagerOriginInWindow, commentsVisible,
                    Modifier.fillMaxSize().testTag("immersive_return_frame_$page"))
                if (BuildConfig.DEBUG && visible) LaunchedEffect(card.id, frame.episodeId) {
                    Log.d("FeedPreload", "return_frame card=${card.id} episode=${frame.episodeId} page=$page")
                }
            } else {
                PosterImage(card.cover, Modifier.fillMaxSize().testTag("immersive_poster_$page"))
                if (BuildConfig.DEBUG && visible) LaunchedEffect(card.id) {
                    Log.d("FeedPreload", "poster_visible card=${card.id} page=$page")
                }
            }
        }
        if (!surfaceHosted && playing != null) VideoSurface(VideoPlaybackUi(player = playing, isPlaying = !preview.paused),
            Modifier.fillMaxSize().alpha(if (preview.rendered) 1f else 0f))
        if (commentsVisible) {
            Box(Modifier.fillMaxSize().testTag("immersive_comment_video")
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onDismissComments)
                .semantics { contentDescription = "关闭评论" })
            return@BoxWithConstraints
        }
        // Tap pauses / resumes and holding either side plays at 3×, as in the full player; the buttons drawn above
        // keep their own clicks and a vertical drag still belongs to the pager.
        if (playing != null) PlayerInteractionLayer(Modifier.fillMaxSize().testTag("immersive_preview_$page"),
            onTap = { preview.toggle() }, onHoldSpeedChange = preview.hold)
        AnimatedVisibility(preview?.holding == true, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
            enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .58f))
                .border(0.75.dp, Color.White.copy(alpha = .18f), RoundedCornerShape(50))
                .padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.FastForward, null, Modifier.size(16.dp), tint = CoralGlow)
                Text(" 3× 临时加速中", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (playing != null && preview.paused && !preview.ended) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Play, "已暂停", Modifier.size(36.dp), tint = Color.White.copy(alpha = .94f))
            }
        }
        Box(Modifier.fillMaxWidth().height(topScrim).background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = .52f), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomScrim).background(Brush.verticalGradient(
            0f to Color.Transparent, 0.44f to Color.Black.copy(alpha = .18f), 1f to Color.Black.copy(alpha = .88f))))

        // Left column: status/heat badge + title + collapsible summary + play button with full-button progress sweep.
        // The action rail sits flush with the play button.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .alpha(chromeAlpha)
                .padding(start = 16.dp + railClearance, end = 10.dp, bottom = 16.dp + LocalNavClearance.current),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = if (wide) 560.dp else Dp.Unspecified),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    FeedStatusPill(card, preview, watched)
                    FeedTitle(card, page, roomy) { model.openDrama(card) }
                    FeedPlayButton(card, page, preview, watched, roomy, model, Modifier.fillMaxWidth().padding(top = 2.dp))
                }
                FeedActionRail(card, page, favorite, preview, model, spacing = if (roomy) 14.dp else 8.dp, onOpenComments = onOpenComments)
            }
        }
    }
}
