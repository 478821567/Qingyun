package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun CinemaPosterTile(
    progressEntry: LibraryEntry,
    following: FollowingEntry?,
    history: Boolean,
    managing: Boolean,
    itemTag: String,
    removeTag: String,
    modifier: Modifier,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val card = progressEntry.card
    val serial = following?.takeIf { it.serializing != false }
    val badgeText = when {
        serial?.isCaughtUp(progressEntry) == true -> "已追平"
        !history && serial != null -> "更新至 ${card.episodeCount} 集"
        else -> progressEntry.completedCaption
    } ?: when {
        progressEntry.episodeIndex > 0 && card.episodeCount > 0 ->
            "看至 ${progressEntry.episodeIndex}/${card.episodeCount} 集"
        progressEntry.episodeIndex > 0 ->
            "第 ${progressEntry.episodeIndex} 集 · ${libraryPositionLabel(progressEntry.positionMs)}"
        card.episodeCount > 0 ->
            "全 ${card.episodeCount} 集"
        else -> "查看剧集"
    }
    val showBar = history || progressEntry.episodeIndex > 0

    Column(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag(itemTag),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DramaPosterRatio)
                .clip(RoundedCornerShape(16.dp))
                .background(Cream),
        ) {
            Cover(card.cover, card.title, Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)))),
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.48f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, end = 6.dp, bottom = if (showBar) 8.dp else 6.dp),
            ) {
                Text(
                    text = badgeText,
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (showBar) {
                WatchProgress(
                    entry = progressEntry,
                    track = Color.White.copy(alpha = 0.3f),
                    fill = Orange,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            if (managing) {
                RemoveBadge(
                    description = if (history) "从本设备移除《${card.title}》的观看记录" else "取消收藏《${card.title}》",
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag(removeTag),
                    onClick = onRemove,
                )
            }
        }
        Text(
            text = card.title,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
internal val LibraryEntry.completedCaption: String?
    get() = when {
        seriesCompleted -> "已看完"
        completed && episodeIndex in 1 until card.episodeCount -> "接着看第 ${episodeIndex + 1} 集"
        completed && episodeIndex > 0 -> "第 $episodeIndex 集已看完"
        else -> null
    }
internal fun entryCaption(entry: LibraryEntry) = entry.completedCaption ?: when {
    entry.episodeIndex > 0 -> "第${entry.episodeIndex}集 · ${libraryPositionLabel(entry.positionMs)}"
    entry.card.episodeCount > 0 -> "${entry.card.episodeCount} 集"
    else -> "查看剧集"
}

/** One poster of the three-across library grid, shared by cloud lists and sub-pages. */
@Composable
internal fun LibraryPosterCell(
    entry: LibraryEntry,
    caption: String?,
    tag: String,
    modifier: Modifier,
    enabled: Boolean = true,
    showProgress: Boolean = false,
    onOpen: () -> Unit,
    badge: @Composable BoxScope.() -> Unit = {},
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onOpen)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(DramaPosterRatio).clip(RoundedCornerShape(14.dp))) {
            Cover(entry.card.cover, entry.card.title, Modifier.fillMaxSize())
            if (showProgress) {
                WatchProgress(
                    entry,
                    track = Color.White.copy(alpha = .3f),
                    fill = Orange,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            badge()
        }
        Text(
            entry.card.title,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (caption != null) {
            Text(
                caption,
                color = Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        footer()
    }
}
internal fun libraryPositionLabel(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}
