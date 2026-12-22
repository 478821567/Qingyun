package com.myhongguo.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun LazyListScope.searchResultItems(
    state: HongguoUiState,
    model: HongguoViewModel,
    trending: List<DramaCard>,
    onOpen: (DramaCard) -> Unit,
    onPlay: (DramaCard) -> Unit,
    onPickHistory: ((String) -> Unit)? = null,
) {
    val search = state.search
    val historyReady = !search.searching && search.searchHistory.isNotEmpty()
    val showHistory = historyReady && search.searchedQuery.isBlank() && onPickHistory != null
    if (showHistory) {
        item(key = "search_history") {
            SearchHistorySection(
                history = state.search.searchHistory,
                onPick = onPickHistory,
                onRemove = model::removeSearchHistory,
                onClear = model::clearSearchHistory,
            )
        }
    }
    val emptyResults = search.results.isEmpty() && !search.searching && search.searchError == null
    if (emptyResults && search.searchedQuery.isBlank() && trending.isNotEmpty()) {
        item(key = "search_trending_block") {
            SearchTrendingSection(trending = trending, onOpen = onOpen)
        }
    } else if (emptyResults &&
        (search.searchedQuery.isNotBlank() || search.searchHistory.isEmpty())
    ) {
        item(key = "search_empty") {
            EmptyPrompt(
                if (search.searchedQuery.isBlank()) "搜索你想看的短剧" else "没有找到相关剧集",
                if (search.searchedQuery.isBlank()) {
                    "输入剧名或关键词，查看完整选集。"
                } else {
                    "试试缩短关键词，或换个剧名再搜索。"
                },
            )
        }
    }
    itemsIndexed(state.search.results, key = { _, item -> item.id }) { index, card ->
        DramaResult(
            card = card,
            index = index,
            highlightQuery = state.search.searchedQuery,
            onPlay = { onPlay(card) },
            onClick = { onOpen(card) },
        )
    }
    state.search.searchError?.let { error ->
        item(key = "search_error") {
            FailurePanel(error, onRetry = if (state.search.results.isEmpty()) model::search else model::loadMore)
        }
    }
    if (state.search.hasMore && state.search.searchError == null) {
        item(key = "search_load_more") { LoadAheadFooter("search_load_more") }
    }
    if (state.search.results.isNotEmpty() && !state.search.hasMore && !state.search.loadingMore) {
        item(key = "search_end") {
            Text(
                "已经到底了",
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                color = Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun DramaResult(
    card: DramaCard,
    index: Int,
    tag: String = "result_$index",
    highlightQuery: String = "",
    onPlay: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream),
            ) {
                Cover(card.cover, card.title, Modifier.fillMaxSize())
                if (card.episodeCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                    )
                    Text(
                        text = "全${card.episodeCount}集",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f).heightIn(min = 106.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = highlightQueryText(card.title, highlightQuery, AccentText),
                    color = Ink,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.summary.isNotBlank()) {
                    Text(
                        text = card.summary,
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("详情", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Icon(AppIcons.ChevronRight, contentDescription = null, tint = Muted, modifier = Modifier.size(15.dp))
                    }
                    if (onPlay != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Orange)
                                .clickable(role = Role.Button, onClick = onPlay)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(AppIcons.PlayFilled, contentDescription = null, tint = OnOrange, modifier = Modifier.size(13.dp))
                                Text("立即看", color = OnOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else if (card.episodeCount > 0) {
                        Text("全 ${card.episodeCount} 集", color = AccentText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
