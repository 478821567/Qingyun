package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun LazyListScope.detailLoadState(state: HongguoUiState, model: HongguoViewModel) {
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
internal fun LazyListScope.detailEpisodes(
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
