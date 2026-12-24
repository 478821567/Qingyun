package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Thin progress bar: how far into the series the saved episode is. */
@Composable
internal fun WatchProgress(entry: LibraryEntry, modifier: Modifier = Modifier, track: Color = Line, fill: Color = Orange) {
    val total = entry.card.episodeCount
    val fraction = if (total > 0) (entry.episodeIndex.coerceAtLeast(1).toFloat() / total).coerceIn(.03f, 1f) else .05f
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).clip(RoundedCornerShape(2.dp)).background(fill))
    }
}

@Composable
private fun CatalogGrid(
    feed: FeedState, grid: LazyGridState, tagPrefix: String, emptyTitle: String, emptyHint: String,
    onOpen: (DramaCard) -> Unit, onRetry: () -> Unit, onMore: () -> Unit,
    canLoadMore: Boolean = true, columns: Int = 0, skipLeading: Int = 0,
    feedTabs: (@Composable () -> Unit)? = null, header: LazyGridScope.() -> Unit,
) {
    val minimumCardWidth = if (LocalDensity.current.fontScale >= 1.5f) 184.dp else 148.dp
    val wide = isWideLayout()
    val controlsGrid = rememberLazyGridState()
    val resultColumns = if (wide) 2 else columns
    val results: @Composable () -> Unit = {
        LoadAheadEffect(feed, { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 },
            { grid.layoutInfo.totalItemsCount }, canLoadMore, onMore)
        LazyVerticalGrid(columns = if (resultColumns > 0) GridCells.Fixed(resultColumns) else GridCells.Adaptive(minimumCardWidth), state = grid,
            modifier = Modifier.fillMaxSize().testTag("${tagPrefix}_results"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp).plusNavClearance(),
            horizontalArrangement = Arrangement.spacedBy(if (resultColumns >= 3) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!wide) {
                header()
                if (feedTabs != null) item(key = "home_feeds", span = { GridItemSpan(maxLineSpan) }) { feedTabs() }
            }
            if (feed.loading && feed.items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { CatalogLoading("正在读取剧集…") }
            if (feed.loaded && !feed.loading && feed.items.isEmpty() && feed.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyPrompt(emptyTitle, emptyHint) }
            }
            itemsIndexed(feed.items.drop(skipLeading), key = { _, card -> card.id }) { index, card ->
                CatalogPoster(card, "${tagPrefix}_result_$index", tall = resultColumns >= 3, Modifier.animateItem()) { onOpen(card) }
            }
            feed.error?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FailurePanel(error, if (canLoadMore && feed.items.isNotEmpty() && feed.hasMore) onMore else onRetry, "${tagPrefix}_retry")
                }
            }
            if (feed.hasMore && feed.items.isNotEmpty() && feed.error == null) item(span = { GridItemSpan(maxLineSpan) }) {
                if (canLoadMore) LoadAheadFooter("${tagPrefix}_load_more")
                else Text("请先应用新的筛选条件", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
            }
            if (!feed.loading && !feed.hasMore && feed.items.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("已经到底了", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
            }
        }
    }
    if (wide) {
        // Each pane owns its lazy grid. Keep the home feed controls above the posters while they scroll.
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(columns = GridCells.Fixed(1), state = controlsGrid,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = header)
            Box(Modifier.width(1.dp).fillMaxHeight().background(Muted.copy(alpha = .16f)))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (feedTabs != null) Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp)) { feedTabs() }
                Box(Modifier.weight(1f)) { results() }
            }
        }
    } else {
        results()
    }
}

@Composable
private fun CatalogPoster(card: DramaCard, tag: String, tall: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Cover(card.cover, card.title, Modifier.fillMaxWidth().aspectRatio(DramaPosterRatio)
            .clip(RoundedCornerShape(if (tall) 12.dp else 16.dp)))
        Text(card.title, color = Ink, fontSize = if (tall) 13.sp else 14.sp, lineHeight = if (tall) 18.sp else 20.sp,
            fontWeight = FontWeight.Medium, maxLines = if (tall) 2 else 1, overflow = TextOverflow.Ellipsis)
        Text(if (card.episodeCount > 0) "${card.episodeCount} 集" else "查看剧集", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun CatalogLoading(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label, Modifier.padding(start = 12.dp), color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
    }
}
