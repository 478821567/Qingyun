// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch


@Composable
internal fun SeriesDetailHeroCard(
    drama: DramaDownloads,
    firstPlayable: OfflineDownload?,
    onPlayFirst: () -> Unit,
    onDownloadMore: () -> Unit,
    onPauseSeries: () -> Unit,
    onResumeSeries: () -> Unit,
    onRetryFailed: () -> Unit,
    onDeleteSeries: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val completionRatio = if (drama.episodeCount > 0) {
        (drama.completedCount.toFloat() / drama.episodeCount.toFloat()).coerceIn(0f, 1f)
    } else 0f
    Surface(
        shape = shape,
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(SoftOrange.copy(alpha = 0.55f), CardSurface, CardSurface),
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Cover(
                    drama.cover,
                    drama.title,
                    Modifier
                        .width(72.dp)
                        .aspectRatio(DramaPosterRatio)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Line.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .testTag("download_cover_${drama.id}"),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        drama.title,
                        color = Ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "已缓存 ${drama.completedCount}/${drama.episodeCount} 集",
                            color = Ink.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (drama.completedBytes > 0L) {
                            Text("·", color = Muted, fontSize = 12.sp)
                            Text(
                                CacheStorage.formatBytes(drama.completedBytes),
                                color = Muted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { drama.aggregateProgress ?: completionRatio },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = if (drama.activeCount > 0) Orange else StatusOk,
                        trackColor = Line.copy(alpha = 0.7f),
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                    if (drama.status.isNotEmpty()) {
                        Text(
                            drama.status,
                            color = when {
                                drama.hasFailures -> StatusWarn
                                drama.activeCount > 0 -> AccentInk
                                else -> Muted
                            },
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Primary action bar inside hero card
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (firstPlayable != null) {
                    Button(
                        onClick = onPlayFirst,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
                        modifier = Modifier.weight(1.15f).height(40.dp).testTag("download_series_play_first"),
                    ) {
                        Icon(AppIcons.PlayFilled, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("播放第 ${firstPlayable.episode.index} 集", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SoftOrange)
                        .clickable(role = Role.Button, onClick = onDownloadMore)
                        .testTag("download_series_more"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(AppIcons.Add, null, Modifier.size(16.dp), tint = AccentInk)
                    Spacer(Modifier.width(4.dp))
                    Text("缓存更多", color = AccentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Cream)
                        .clickable(role = Role.Button, onClickLabel = "删除整剧", onClick = onDeleteSeries)
                        .testTag("download_series_delete"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIconsMedia.Delete, contentDescription = "删除整剧", tint = StatusWarn, modifier = Modifier.size(18.dp))
                }
            }

            // Secondary queue controls shown only when this series has active / paused / failed tasks
            if (drama.activeCount > 0 || drama.queuedCount > 0 || drama.pausedCount > 0 || drama.failedCount > 0) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (drama.activeCount > 0 || drama.queuedCount > 0) {
                        QuickActionChip("暂停本剧", AppIcons.Pause, Ink, "download_series_pause", onPauseSeries)
                    } else if (drama.pausedCount > 0) {
                        QuickActionChip("继续本剧", AppIcons.Play, AccentInk, "download_series_resume", onResumeSeries)
                    }
                    if (drama.failedCount > 0) {
                        QuickActionChip("重试失败(${drama.failedCount})", AppIcons.Refresh, StatusWarn, "download_series_retry", onRetryFailed)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ViewModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (selected) CardSurface else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = if (selected) AccentInk else Muted, modifier = Modifier.size(15.dp))
    }
}

@Composable
internal fun QuickActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(CardSurface)
            .border(1.dp, Line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, Modifier.size(13.dp), tint = tint)
        Text(label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun StorageSummaryFooter(
    cachedBytes: Long,
    availableBytes: Long?,
    bottomClearance: androidx.compose.ui.unit.Dp,
) {
    val ratio = if (availableBytes != null && availableBytes + cachedBytes > 0L) {
        (cachedBytes.toDouble() / (availableBytes + cachedBytes).toDouble()).toFloat().coerceIn(0.015f, 1f)
    } else null
    val label = buildString {
        append("已缓存 ${CacheStorage.formatBytes(cachedBytes)}")
        if (availableBytes != null) append("  ·  手机可用 ${CacheStorage.formatBytes(availableBytes)}")
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 10.dp + bottomClearance)
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, Line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(AppIconsMedia.Storage, null, Modifier.size(14.dp), tint = Muted)
                Text(label, color = Muted, fontSize = 11.sp)
            }
        }
        if (ratio != null && cachedBytes > 0L) {
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = Orange,
                trackColor = Cream,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
internal fun BatchEditFooter(
    selectedCount: Int,
    allSelected: Boolean,
    unitLabel: String,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onToggleAll: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 12.dp + bottomClearance)
            .border(1.dp, Line, RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onToggleAll, modifier = Modifier.testTag("downloads_batch_select_all")) {
                Text(if (allSelected) "取消全选" else "全选", color = Ink, fontSize = 13.sp)
            }
            Button(
                enabled = selectedCount > 0,
                onClick = onDelete,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StatusWarn, contentColor = Color.White),
                modifier = Modifier.testTag("downloads_batch_delete"),
            ) {
                Text("删除所选 ($selectedCount $unitLabel)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

internal class DramaDownloads(val id: String, tasks: List<OfflineDownload>) {
    val latestDetail: DramaDetail = tasks.last().series
    val title = latestDetail.title
    val cover = tasks.lastOrNull { it.series.cover.isNotBlank() }?.series?.cover.orEmpty()
    val tasks = tasks.sortedBy { it.episode.index }
    val episodeCount = (latestDetail.episodes + tasks.map(OfflineDownload::episode)).distinctBy(Episode::id).size
    val completedCount = tasks.filter { it.state == DownloadState.COMPLETED }.distinctBy { it.episode.id }.size
    val completedBytes = tasks.filter { it.state == DownloadState.COMPLETED }.sumOf { it.bytes }
    val activeCount = tasks.count { it.state == DownloadState.DOWNLOADING }
    val queuedCount = tasks.count { it.state == DownloadState.QUEUED }
    val pausedCount = tasks.count { it.state == DownloadState.PAUSED }
    val failedCount = tasks.count { it.state == DownloadState.FAILED }
    val totalSpeedBytesPerSec = tasks.filter { it.state == DownloadState.DOWNLOADING }.sumOf { it.speedBytesPerSec }
    val latestCreatedAt = tasks.maxOfOrNull { it.createdAt } ?: 0L
    val aggregateProgress: Float? = if (activeCount == 0 && queuedCount == 0) null else {
        val total = tasks.size.coerceAtLeast(1)
        val doneWeight = tasks.sumOf {
            when (it.state) {
                DownloadState.COMPLETED -> 1.0
                DownloadState.DOWNLOADING -> (it.progress ?: 0f).toDouble().coerceIn(0.0, 1.0)
                else -> 0.0
            }
        }
        (doneWeight / total).toFloat().coerceIn(0f, 1f)
    }

    private val stateCounts = tasks.groupingBy(OfflineDownload::state).eachCount()
    val hasFailures = failedCount > 0
    val status = buildString {
        val parts = listOf(
            DownloadState.DOWNLOADING,
            DownloadState.QUEUED,
            DownloadState.PAUSED,
            DownloadState.FAILED,
            DownloadState.CANCELLED,
        ).mapNotNull { state -> stateCounts[state]?.let { "${state.title()} $it" } }
        append(parts.joinToString(" · "))
        val speed = formatDownloadSpeed(totalSpeedBytesPerSec)
        if (speed.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append(speed)
        }
    }
}

@Composable
internal fun DownloadDramaCard(
    drama: DramaDownloads,
    editing: Boolean,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    val action = if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen)
    Surface(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .then(action)
            .border(1.dp, if (editing && checked) Orange else Line, shape),
        shape = shape,
        color = CardSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing) {
                SelectionCircle(checked)
            }
            Cover(
                drama.cover,
                drama.title,
                Modifier
                    .width(64.dp)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(11.dp))
                    .testTag("download_cover_${drama.id}"),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    drama.title,
                    color = Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val sizeLabel = if (drama.completedBytes > 0L) " · ${CacheStorage.formatBytes(drama.completedBytes)}" else ""
                Text("已下载 ${drama.completedCount}/${drama.episodeCount} 集$sizeLabel", color = Muted, fontSize = 12.sp)
                val ratio = drama.aggregateProgress ?: if (drama.episodeCount > 0) {
                    (drama.completedCount.toFloat() / drama.episodeCount.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = if (drama.activeCount > 0) Orange else StatusOk.copy(alpha = 0.85f),
                    trackColor = Cream,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                if (drama.status.isNotEmpty()) {
                    Text(
                        drama.status,
                        color = when {
                            drama.hasFailures -> StatusWarn
                            drama.activeCount > 0 -> AccentInk
                            else -> Muted
                        },
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onOpen != null && !editing) {
                Icon(AppIcons.ChevronRight, contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun SelectionCircle(checked: Boolean) {
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) Orange else Color.Transparent)
            .border(1.5.dp, if (checked) Orange else Muted.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(AppIcons.Check, contentDescription = null, tint = OnOrange, modifier = Modifier.size(14.dp))
    }
}

@Composable
internal fun MetaTagChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Cream)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(text, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun DownloadCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Surface(modifier.fillMaxWidth().border(1.dp, Line, shape), shape = shape, color = CardSurface) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

internal fun DownloadState.title(): String = when (this) {
    DownloadState.QUEUED -> "排队中"
    DownloadState.DOWNLOADING -> "下载中"
    DownloadState.PAUSED -> "已暂停"
    DownloadState.COMPLETED -> "已完成"
    DownloadState.FAILED -> "下载失败"
    DownloadState.CANCELLED -> "已取消"
}
