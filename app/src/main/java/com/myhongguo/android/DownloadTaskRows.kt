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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


@Composable
internal fun CompletedEpisodeRow(
    item: OfflineDownload,
    isPlaying: Boolean,
    editing: Boolean,
    checked: Boolean,
    onToggleSelect: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val rowClick = when {
        editing -> Modifier.clickable(onClick = onToggleSelect)
        !isPlaying -> Modifier.clickable(role = Role.Button, onClick = onPlay)
        else -> Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_task_${item.id}")
            .then(rowClick)
            .background(if (isPlaying) SoftOrange.copy(alpha = 0.45f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (editing) {
            SelectionCircle(checked)
        } else {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isPlaying) Orange else Cream),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    Icon(AppIcons.PlayFilled, contentDescription = "正在播放", tint = OnOrange, modifier = Modifier.size(18.dp))
                } else {
                    Text(
                        item.episode.index.toString().padStart(2, '0'),
                        color = Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "第 ${item.episode.index} 集",
                    color = if (isPlaying) AccentInk else Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isPlaying) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Orange.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text("播放中", color = AccentInk, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.quality.isNotBlank()) {
                    MetaTagChip(downloadQualityLabel(item.quality))
                }
                MetaTagChip(item.format.label)
                if (item.bytes > 0L) {
                    Text(CacheStorage.formatBytes(item.bytes), color = Muted, fontSize = 12.sp)
                }
            }
        }

        if (!editing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .clickable(role = Role.Button, onClickLabel = "删除第 ${item.episode.index} 集", onClick = onDelete),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIconsMedia.Delete, contentDescription = "删除", tint = Muted, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(SoftOrange)
                            .clickable(role = Role.Button, onClickLabel = "播放第 ${item.episode.index} 集", onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIcons.PlayFilled, contentDescription = "播放", tint = AccentInk, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CompletedEpisodeGridTile(
    item: OfflineDownload,
    isPlaying: Boolean,
    editing: Boolean,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val highlighted = isPlaying || (editing && checked)
    Surface(
        shape = shape,
        color = if (highlighted) SoftOrange else CardSurface,
        modifier = modifier
            .testTag("download_task_${item.id}")
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .border(1.dp, if (highlighted) Orange else Line, shape),
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "第 ${item.episode.index} 集",
                    color = if (highlighted) AccentInk else Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    if (isPlaying) "播放中" else if (item.bytes > 0L) CacheStorage.formatBytes(item.bytes) else item.format.label,
                    color = if (isPlaying) AccentInk else Muted,
                    fontSize = 10.sp,
                    maxLines = 1,
                )
            }
            if (editing) {
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    SelectionCircle(checked)
                }
            }
        }
    }
}

@Composable
internal fun ActiveDownloadTaskRow(
    item: OfflineDownload,
    editing: Boolean,
    checked: Boolean,
    onToggleSelect: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val active = item.state == DownloadState.DOWNLOADING
    val progress = item.progress?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_task_${item.id}")
            .clip(shape)
            .then(if (editing) Modifier.clickable(onClick = onToggleSelect) else Modifier)
            .border(1.dp, if (editing && checked) Orange else Line, shape),
        shape = shape,
        color = CardSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing) {
                SelectionCircle(checked)
            } else {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (item.state == DownloadState.FAILED) StatusWarn.copy(alpha = 0.12f) else SoftOrange),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.episode.index.toString().padStart(2, '0'),
                        color = if (item.state == DownloadState.FAILED) StatusWarn else AccentInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("第 ${item.episode.index} 集", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    val statusLabel = when {
                        active && progress != null -> "${item.stage.ifEmpty { "下载中" }} ${(progress * 100).roundToInt()}%"
                        active -> item.stage.ifEmpty { "准备中" }
                        else -> item.state.title()
                    }
                    Text(
                        statusLabel,
                        color = when (item.state) {
                            DownloadState.FAILED -> StatusWarn
                            DownloadState.PAUSED, DownloadState.CANCELLED -> Muted
                            else -> AccentInk
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                if (active) {
                    if (progress == null) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = Orange,
                            trackColor = Cream,
                            gapSize = 0.dp,
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = Orange,
                            trackColor = Cream,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                }

                val metaParts = buildList {
                    if (item.quality.isNotBlank()) add(downloadQualityLabel(item.quality))
                    add(item.format.label)
                    if (active && item.totalBytes > 0L) {
                        add("${CacheStorage.formatBytes(item.downloadedBytes)} / ${CacheStorage.formatBytes(item.totalBytes)}")
                    }
                    if (active && item.speedBytesPerSec > 0L) add(formatDownloadSpeed(item.speedBytesPerSec))
                }
                Text(metaParts.joinToString(" · "), color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

                val feedback = item.error ?: if (item.state == DownloadState.FAILED) "下载失败，请重试。" else null
                feedback?.let { Text(it, color = StatusWarn, fontSize = 11.sp) }
            }

            if (!editing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (item.state) {
                        DownloadState.QUEUED, DownloadState.DOWNLOADING -> {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(SoftOrange)
                                    .clickable(role = Role.Button, onClickLabel = "暂停", onClick = onPause),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIcons.Pause, contentDescription = "暂停", tint = AccentInk, modifier = Modifier.size(16.dp)) }
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(Cream)
                                    .clickable(role = Role.Button, onClickLabel = "取消", onClick = onCancel),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIcons.Close, contentDescription = "取消", tint = Muted, modifier = Modifier.size(15.dp)) }
                        }
                        DownloadState.PAUSED -> {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(SoftOrange)
                                    .clickable(role = Role.Button, onClickLabel = "继续", onClick = onResume),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIcons.PlayFilled, contentDescription = "继续", tint = AccentInk, modifier = Modifier.size(15.dp)) }
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(Cream)
                                    .clickable(role = Role.Button, onClickLabel = "移除", onClick = onDelete),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIconsMedia.Delete, contentDescription = "移除", tint = Muted, modifier = Modifier.size(15.dp)) }
                        }
                        DownloadState.FAILED, DownloadState.CANCELLED -> {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(SoftOrange)
                                    .clickable(role = Role.Button, onClickLabel = "重试", onClick = onRetry),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIcons.Refresh, contentDescription = "重试", tint = AccentInk, modifier = Modifier.size(16.dp)) }
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(Cream)
                                    .clickable(role = Role.Button, onClickLabel = "移除", onClick = onDelete),
                                contentAlignment = Alignment.Center,
                            ) { Icon(AppIconsMedia.Delete, contentDescription = "移除", tint = Muted, modifier = Modifier.size(15.dp)) }
                        }
                        DownloadState.COMPLETED -> {}
                    }
                }
            }
        }
    }
}
