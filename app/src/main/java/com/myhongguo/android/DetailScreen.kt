package com.myhongguo.android

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hongguo.account.AccountViewModel

internal fun DramaDetail.episodeCountLabel(fullPrefix: String = "共"): String =
    if (serializing == true) {
        val latest = episodes.lastOrNull()?.index?.takeIf { it > 0 } ?: episodes.size
        "更新至 $latest 集"
    } else "$fullPrefix ${episodes.size} 集"

/** Shared by the detail page and both player pickers. Finished shows can still be unfollowed. */
@Composable
internal fun FollowSeriesButton(
    detail: DramaDetail,
    following: Boolean,
    onToggle: () -> Unit,
) {
    var confirming by remember(detail.id, following) { mutableStateOf(false) }
    val ink = if (following) Ink else AccentInk
    Surface(
        onClick = { if (following) confirming = true else onToggle() },
        shape = CircleShape,
        color = if (following) Cream else SoftOrange,
        modifier = Modifier.testTag("follow_toggle").semantics {
            contentDescription = if (following) "取消追更" else "追更"
        },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (following) AppIcons.Check else AppIcons.Add, null, Modifier.size(16.dp), tint = ink)
            Text(if (following) "已追更" else "追更", color = ink, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("取消追更《${detail.title}》？") },
            text = { Text("收藏和观看历史会保留。") },
            confirmButton = {
                TextButton(onClick = { confirming = false; onToggle() }, modifier = Modifier.testTag("unfollow_confirm")) {
                    Text("取消追更")
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("保留追更") } },
        )
    }
}

/**
 * 柔焦铺底与居中完整海报详情页（全 3 套主题 × 深浅 6 色板统一适配）。
 * 底层使用柔焦海报铺满通顶（状态栏全程透明），前景居中完整展示无裁切海报并支持点击看原图；
 * 剧名、标签与操作按钮全部置于海报下方，零遮挡画面主体。
 */
@Composable
internal fun CinemaDetailScreen(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    rootTag: String = "detail_screen",
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // During rotation the new window bounds can arrive before the orientation changes.
        // A portrait-height measurement would clamp both landscape scroll positions.
        val wide = isWideLayout() && maxWidth >= maxHeight
        val posterWidth = if (wide) (maxHeight * .26f).coerceIn(92.dp, 124.dp) else 120.dp
        CinemaDetailContent(state, model, accountModel, rootTag, wide, posterWidth)
    }
}

@Composable
private fun CinemaDetailContent(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    rootTag: String,
    wide: Boolean,
    posterWidth: Dp,
) {
    val card = state.series.selectedCard ?: return
    val detail = state.series.detail
    val pageActive = LocalPageActive.current
    LaunchedEffect(card.id, detail?.id, pageActive) {
        if (pageActive && detail?.id == card.id) model.preloadReviewSummary(card.id)
    }
    val coverUrl = detail?.cover?.takeIf { it.isNotBlank() } ?: card.cover
    val title = detail?.title?.takeIf { it.isNotBlank() } ?: card.title
    val totalEpisodes = detail?.episodes?.size ?: card.episodeCount
    val favorite = state.chaseFavorites.any { it.entry.card.id == card.id }
    val following = state.following.firstOrNull { it.card.id == card.id }

    var range by rememberSaveable(card.id) { mutableIntStateOf(-1) }
    var reverseOrder by rememberSaveable(card.id) { mutableStateOf(false) }
    var summaryExpanded by rememberSaveable(card.id) { mutableStateOf(false) }
    var posterPreviewOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var reviewsOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var downloadPickerOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    // Adaptive portrait ratio matching the poster's intrinsic ratio (defaults to 3:4 = 0.75f).
    var posterRatio by remember(coverUrl) { mutableFloatStateOf(0.75f) }

    val portraitList = rememberLazyListState()
    val wideInfoList = rememberLazyListState()
    val wideEpisodeList = rememberLazyListState()
    val infoList = if (wide) wideInfoList else portraitList
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val posterTop = statusTop + 52.dp
    val posterHeight = posterWidth / posterRatio
    val backdropHeight = posterTop + posterHeight + 24.dp
    val episodeLabel = detail?.episodes?.getOrNull(state.episodePosition)?.index
        ?: detail?.episodes?.firstOrNull()?.index

    val allDownloads by model.downloadManager.downloads.collectAsStateWithLifecycle()
    val downloadedEpisodeIds = remember(card.id, allDownloads) {
        allDownloads.filter { it.series.id == card.id && it.state == DownloadState.COMPLETED }
            .mapTo(HashSet()) { it.episode.id }
    }
    val activeDownloadCount = remember(card.id, allDownloads) {
        allDownloads.count { it.series.id == card.id && it.state in setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING) }
    }

    val episodes: LazyListScope.() -> Unit = {
        if (detail != null) {
            detailEpisodes(
                detail = detail,
                episodePosition = state.episodePosition,
                newAfter = following?.baseline,
                range = range,
                reverseOrder = reverseOrder,
                downloadedEpisodeIds = downloadedEpisodeIds,
                activeDownloadCount = activeDownloadCount,
                onRange = { range = it },
                onToggleSort = {
                    reverseOrder = !reverseOrder
                    range = -1
                },
                onPlay = model::playEpisode,
                onDownload = { downloadPickerOpen = true },
            )
        }
    }
    val infoPane: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (wide) Modifier else Modifier.testTag(rootTag)),
                state = infoList,
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. C1 Hero: Full-bleed blurred ambient backdrop + Centered uncut 3:4 framed poster
                item(key = "hero") {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Ambient blurred backdrop running edge-to-edge under the transparent status bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(backdropHeight)
                                .clip(RoundedCornerShape(0.dp)),
                        ) {
                            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.24f
                                        scaleY = 1.24f
                                    }
                                    .blur(28.dp)
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.18f
                                        scaleY = 1.18f
                                        alpha = 0.55f
                                    }
                            }
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current).data(coverUrl).crossfade(true).build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = blurModifier,
                                )
                            } else {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Brush.verticalGradient(listOf(Color(0xFF4A251D), Canvas))),
                                )
                            }
                            // Soft ambient vignette & seamless bottom melt into current theme Canvas
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Black.copy(alpha = 0.36f),
                                            0.48f to Color.Black.copy(alpha = 0.16f),
                                            1.0f to Canvas,
                                        ),
                                    ),
                            )
                        }

                        // Foreground A1 Hero: Left uncut vertical poster + Right title, single-line meta & 2+1 stats bento
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = posterTop, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            val posterShape = RoundedCornerShape(14.dp)
                            Box(
                                modifier = Modifier
                                    .width(posterWidth)
                                    .aspectRatio(posterRatio)
                                    .shadow(
                                        elevation = 16.dp,
                                        shape = posterShape,
                                        ambientColor = Color.Black.copy(alpha = 0.42f),
                                        spotColor = Color.Black.copy(alpha = 0.42f),
                                    )
                                    .clip(posterShape)
                                    .background(Color(0xFF1C1715))
                                    .border(1.dp, Color.White.copy(alpha = 0.24f), posterShape)
                                    .testTag("detail_poster")
                                    .clickable(enabled = coverUrl.isNotBlank()) { posterPreviewOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current).data(coverUrl).crossfade(true).build(),
                                        contentDescription = "$title 完整海报",
                                        contentScale = ContentScale.Fit,
                                        onSuccess = { result ->
                                            val w = result.painter.intrinsicSize.width
                                            val h = result.painter.intrinsicSize.height
                                            if (w > 0f && h > 0f && w.isFinite() && h.isFinite()) {
                                                posterRatio = (w / h).coerceIn(0.62f, 0.85f)
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.54f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = "看原图",
                                            color = Color.White.copy(alpha = 0.92f),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    Cover("", title, Modifier.fillMaxSize())
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = posterHeight),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = title,
                                        color = Ink,
                                        fontSize = 19.sp,
                                        lineHeight = 25.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = when {
                                                detail?.serializing == true -> detail.episodeCountLabel()
                                                totalEpisodes > 0 -> "全 $totalEpisodes 集"
                                                state.series.loadingDetail -> "正在读取剧集"
                                                else -> "短剧详情"
                                            },
                                            color = Muted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                        )
                                        if (episodeLabel != null) {
                                            Text("·", color = Muted, fontSize = 12.sp)
                                            Text(
                                                text = "看至第 $episodeLabel 集",
                                                color = AccentInk,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                if (detail?.id == card.id) {
                                    SeriesReviewStats(
                                        detail = detail,
                                        reviewCount = state.reviewCount,
                                        onReviews = { reviewsOpen = true },
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Primary Action Row cleanly below the Hero
                item(key = "title_and_actions") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        DetailActions(card, detail, favorite, episodeLabel, state.series.loadingDetail, model, accountModel)
                        if (state.followingReady && detail != null && (detail.serializing == true || following != null)) {
                            val status = when (detail.serializing) {
                                true -> listOf("连载中", detail.updateFrequency).filter { it.isNotBlank() }.joinToString(" · ")
                                false -> "已完结"
                                null -> "我的追更"
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(status, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                FollowSeriesButton(detail, following != null) { model.toggleFollowing(detail) }
                            }
                        }
                    }
                }

                if (!wide) detailLoadState(state, model)

                if (detail != null) {
                    if (detail.summary.isNotBlank()) {
                        item(key = "summary") {
                            DetailSummary(
                                detail.summary, summaryExpanded, { summaryExpanded = !summaryExpanded },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    if (state.series.related.isNotEmpty()) {
                        item(key = "related") {
                            RelatedWorksSection(state, model, accountModel, horizontalPadding = 16)
                        }
                    }

                    if (detail.cast.isNotEmpty()) {
                        item(key = "cast") {
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                CastSection(detail.cast)
                            }
                        }
                    }

                    if (!wide) episodes()
                }
            }

            // Pinned frosted back button over the transparent status bar
            IconButton(
                onClick = model::closeDetail,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f))
                    .testTag("detail_back"),
            ) {
                Icon(AppIcons.ArrowBack, contentDescription = "返回", tint = Color.White)
            }

            // Keep light status-bar icons while the blurred backdrop or landscape poster lightbox is behind the bar.
            DetailStatusBar(infoList, backdropHeight - 48.dp, forceUnderBar = wide && posterPreviewOpen)
        }
    }

    if (wide) {
        Row(Modifier.fillMaxSize().background(Canvas).testTag(rootTag)) {
            Box(Modifier.weight(1f).fillMaxHeight()) { infoPane() }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Muted.copy(alpha = .16f)))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                state = wideEpisodeList,
                contentPadding = PaddingValues(top = statusTop + 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                detailLoadState(state, model)
                episodes()
            }
        }
    } else {
        infoPane()
    }

    if (detail != null && detail.id == card.id) {
        SeriesReviewsOverlay(
            seriesId = detail.id, seriesTitle = title, landscape = wide, visible = reviewsOpen && pageActive,
            initialPage = state.series.reviewFirstPage, onDismiss = { reviewsOpen = false },
            pageLoader = { offset -> model.loadSeriesReviews(card.id, offset) },
        )
        if (downloadPickerOpen && pageActive && detail.episodes.isNotEmpty()) {
            val downloadDetail = if (detail.cover == coverUrl) detail else detail.copy(cover = coverUrl)
            DownloadEpisodePicker(
                detail = downloadDetail,
                quality = state.settings.playbackQuality,
                manager = model.downloadManager,
                currentEpisodeIndex = state.episodePosition.coerceAtLeast(0),
                onOpenManager = {
                    downloadPickerOpen = false
                    model.closeDetail()
                    model.openDownloadManager()
                },
                onDismiss = { downloadPickerOpen = false },
            )
        }
    }

    if (posterPreviewOpen && coverUrl.isNotBlank()) {
        DetailPosterLightbox(
            url = coverUrl,
            title = title,
            wide = wide,
            onDismiss = { posterPreviewOpen = false },
        )
    }
}

private fun LazyListScope.detailLoadState(state: HongguoUiState, model: HongguoViewModel) {
    if (state.series.loadingDetail) {
        item(key = "loading") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AccentInk)
                Text("正在获取完整选集…", Modifier.padding(start = 10.dp), color = Muted, fontSize = 14.sp)
            }
        }
    }

    state.series.detailError?.let { error ->
        item(key = "error") {
            Box(Modifier.padding(horizontal = 16.dp)) { FailurePanel(error, model::retryDetails) }
        }
    }
}

/**
 * 选集：范围 Tab、正序 / 倒序与 6 列网格。竖屏作为主列表的分节，横屏放进右栏列表，
 * 两种布局共用这一份实现（避免复制两份选集网格）。
 */
private fun LazyListScope.detailEpisodes(
    detail: DramaDetail,
    episodePosition: Int,
    newAfter: Int?,
    range: Int,
    reverseOrder: Boolean,
    downloadedEpisodeIds: Set<String>,
    activeDownloadCount: Int,
    onRange: (Int) -> Unit,
    onToggleSort: () -> Unit,
    onPlay: (Int) -> Unit,
    onDownload: () -> Unit,
) {
    if (detail.episodes.isEmpty()) return
    val orderedIndices = if (reverseOrder) detail.episodes.indices.reversed() else detail.episodes.indices.toList()
    val ranges = orderedIndices.chunked(30)
    val currentRange = if (range in ranges.indices) range
    else ranges.indexOfFirst { episodePosition in it }.coerceAtLeast(0)

    item(key = "episode_header") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("选集", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ranges.size > 1) {
                    ranges.forEachIndexed { i, indices ->
                        val selected = i == currentRange
                        Text(
                            text = "${detail.episodes[indices.first()].index}-${detail.episodes[indices.last()].index}",
                            color = if (selected) AccentInk else Muted,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .quietSelectable(selected) { onRange(i) }
                                .heightIn(min = 36.dp)
                                .wrapContentHeight()
                                .testTag("episode_range_$i"),
                        )
                    }
                }
            }
            if (detail.episodes.size > 1) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggleSort)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("detail_episode_sort"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(AppIcons.SwapVert, null, Modifier.size(14.dp), tint = Muted)
                    Text(if (reverseOrder) "倒序" else "正序", color = Muted, fontSize = 12.sp)
                }
            }
            val downloadLabel = when {
                activeDownloadCount > 0 -> "缓存中"
                downloadedEpisodeIds.isNotEmpty() -> "已下${downloadedEpisodeIds.size}"
                else -> "下载"
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SoftOrange)
                    .clickable(onClick = onDownload)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("detail_download"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(AppIconsMedia.Download, null, Modifier.size(14.dp), tint = AccentInk)
                Text(downloadLabel, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }

    val activeIndices = ranges.getOrElse(currentRange) { emptyList() }
    items(activeIndices.chunked(6), key = { "ep_row_${it.first()}_$reverseOrder" }) { row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.forEach { index ->
                val selected = episodePosition == index
                val cached = detail.episodes[index].id in downloadedEpisodeIds
                val newEpisode = newAfter != null && detail.episodes[index].index > newAfter
                Surface(
                    onClick = { onPlay(index) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) Orange else Cream,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("episode_$index")
                        .semantics { if (newEpisode) stateDescription = if (cached) "新集，已缓存" else "新集" },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "${detail.episodes[index].index}",
                            color = if (selected) OnOrange else Ink,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                        if (newEpisode) {
                            Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(6.dp)
                                .clip(CircleShape).background(if (selected) OnOrange else Orange))
                        }
                        if (cached) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) OnOrange else StatusOk)
                            )
                        }
                    }
                }
            }
            repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
