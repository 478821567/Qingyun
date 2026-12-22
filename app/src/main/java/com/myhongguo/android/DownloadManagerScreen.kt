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
internal fun DownloadManagerScreen(
    manager: OfflineDownloadManager,
    activeDownloadId: String?,
    onPlay: (OfflineDownload) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val downloads by manager.downloads.collectAsStateWithLifecycle()
    val settings by manager.settings.collectAsStateWithLifecycle()
    val summary by manager.summary.collectAsStateWithLifecycle()
    val errorNotice by manager.errorNotice.collectAsStateWithLifecycle()
    val navClearance = LocalNavClearance.current
    val availableBytes = remember(downloads.size, summary.totalCompletedBytes) { availableDeviceStorageBytes(context) }

    val dramas = remember(downloads) {
        downloads.groupBy { it.series.id }
            .map { (id, tasks) -> DramaDownloads(id, tasks) }
            .sortedWith(
                compareByDescending<DramaDownloads> { it.activeCount > 0 || it.queuedCount > 0 }
                    .thenByDescending { it.latestCreatedAt }
            )
    }

    val dramaListState = rememberLazyListState()
    var selectedDramaId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedDrama = dramas.firstOrNull { it.id == selectedDramaId }

    var editing by rememberSaveable(selectedDramaId) { mutableStateOf(false) }
    var gridView by rememberSaveable(selectedDramaId) { mutableStateOf(false) }
    var selectedSeriesIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var selectedTaskIds by rememberSaveable(selectedDramaId) { mutableStateOf<List<String>>(emptyList()) }

    var deleteTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteSeriesConfirmId by rememberSaveable { mutableStateOf<String?>(null) }
    var batchDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var morePickerOpen by rememberSaveable(selectedDramaId) { mutableStateOf(false) }
    var pendingRetryId by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionError by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = (editing || selectedDrama != null) && LocalPageActive.current) {
        if (editing) {
            editing = false
            selectedSeriesIds = emptyList()
            selectedTaskIds = emptyList()
        } else {
            selectedDramaId = null
        }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val id = pendingRetryId ?: return@rememberLauncherForActivityResult
        pendingRetryId = null
        if (grants.isNotEmpty() && hasLegacyDownloadStoragePermission(context)) {
            manager.retry(id)
        } else {
            permissionError = "请在系统的应用权限中允许存储访问，再重试这个下载。更改下载目录只会影响新任务。"
        }
    }

    Column(Modifier.fillMaxSize().testTag("downloads_screen").padding(horizontal = 16.dp)) {
        // Header bar with quick Edit / Settings actions
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (selectedDrama == null) {
                    PageHeader("下载管理", "返回我的", "downloads_back") {
                        selectedDramaId = null
                        onBack()
                    }
                } else {
                    PageHeader("缓存详情", "返回下载管理", "download_series_back") {
                        editing = false
                        selectedTaskIds = emptyList()
                        selectedDramaId = null
                    }
                }
            }
            if (dramas.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (editing) Orange else SoftOrange)
                        .clickable {
                            editing = !editing
                            if (!editing) {
                                selectedSeriesIds = emptyList()
                                selectedTaskIds = emptyList()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("downloads_edit_toggle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (editing) "完成" else "管理",
                        color = if (editing) OnOrange else AccentInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (selectedDrama == null && onOpenSettings != null && !editing) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Cream)
                        .clickable(onClick = onOpenSettings)
                        .testTag("downloads_open_settings"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIconsMedia.Settings, contentDescription = "下载设置", tint = Ink, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Error banner
        (permissionError ?: errorNotice)?.let { message ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StatusWarn.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message, modifier = Modifier.weight(1f).testTag("download_manager_error"), color = StatusWarn, fontSize = 12.sp)
                TextButton(onClick = {
                    if (permissionError != null) permissionError = null else manager.clearErrorNotice()
                }) { Text("关闭", fontSize = 12.sp) }
            }
        }

        // Wi-Fi gating banner
        if (summary.waitingForWifi) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SoftOrange)
                    .border(1.dp, Orange.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(AppIconsMedia.Wifi, null, Modifier.size(18.dp), tint = AccentInk)
                Text("当前为移动网络，已按设置暂停下载", color = Ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = manager::allowCellularOnce,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp).testTag("downloads_allow_cellular"),
                ) { Text("流量继续", color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        if (dramas.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Cream),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIconsMedia.Download, null, Modifier.size(30.dp), tint = Muted)
                    }
                    Text("暂无离线缓存", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("在剧集详情页或播放器的「更多设置」中即可离线缓存", color = Muted, fontSize = 13.sp)
                }
            }
        } else if (selectedDrama == null) {
            // Level 1: Global transfer control bar
            if (summary.inProgressCount > 0 || summary.pausedCount > 0 || summary.failedCount > 0) {
                GlobalTransferBar(
                    summary = summary,
                    onPauseAll = manager::pauseAll,
                    onResumeAll = manager::resumeAll,
                    onRetryFailed = { manager.retryAllFailed() },
                )
            }

            LazyColumn(
                state = dramaListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 12.dp),
            ) {
                items(dramas, key = DramaDownloads::id) { drama ->
                    val checked = drama.id in selectedSeriesIds
                    DownloadDramaCard(
                        drama = drama,
                        editing = editing,
                        checked = checked,
                        modifier = Modifier.testTag("download_series_${drama.id}"),
                        onOpen = {
                            if (editing) {
                                selectedSeriesIds = if (checked) selectedSeriesIds - drama.id else selectedSeriesIds + drama.id
                            } else {
                                selectedDramaId = drama.id
                            }
                        },
                    )
                }
            }

            if (editing) {
                BatchEditFooter(
                    selectedCount = selectedSeriesIds.size,
                    allSelected = selectedSeriesIds.size == dramas.size,
                    unitLabel = "部剧",
                    bottomClearance = navClearance,
                    onToggleAll = {
                        selectedSeriesIds = if (selectedSeriesIds.size == dramas.size) emptyList() else dramas.map(DramaDownloads::id)
                    },
                    onDelete = { if (selectedSeriesIds.isNotEmpty()) batchDeleteConfirm = true },
                )
            } else {
                StorageSummaryFooter(summary.totalCompletedBytes, availableBytes, navClearance)
            }
        } else {
            // Level 2: Single drama episode list (Hero summary card + Active tasks + Grouped/Grid completed episodes)
            val inProgressTasks = remember(selectedDrama.tasks) {
                selectedDrama.tasks.filter { it.state != DownloadState.COMPLETED }
            }
            val completedTasks = remember(selectedDrama.tasks) {
                selectedDrama.tasks.filter { it.state == DownloadState.COMPLETED }
            }
            val firstPlayable = completedTasks.firstOrNull { it.id == activeDownloadId } ?: completedTasks.firstOrNull()

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("download_episode_list"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp + if (editing) 0.dp else navClearance),
            ) {
                item(key = "series_header") {
                    SeriesDetailHeroCard(
                        drama = selectedDrama,
                        firstPlayable = firstPlayable,
                        onPlayFirst = { firstPlayable?.let(onPlay) },
                        onDownloadMore = { morePickerOpen = true },
                        onPauseSeries = { manager.pauseSeries(selectedDrama.id) },
                        onResumeSeries = { manager.resumeSeries(selectedDrama.id) },
                        onRetryFailed = { manager.retryAllFailed(selectedDrama.id) },
                        onDeleteSeries = { deleteSeriesConfirmId = selectedDrama.id },
                    )
                }

                if (inProgressTasks.isNotEmpty()) {
                    item(key = "section_active") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp, start = 2.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "缓存任务 (${inProgressTasks.size})",
                                color = Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            val activeSpeed = formatDownloadSpeed(selectedDrama.totalSpeedBytesPerSec)
                            if (activeSpeed.isNotEmpty()) {
                                Text(activeSpeed, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    items(inProgressTasks, key = OfflineDownload::id) { item ->
                        val checked = item.id in selectedTaskIds
                        ActiveDownloadTaskRow(
                            item = item,
                            editing = editing,
                            checked = checked,
                            onToggleSelect = {
                                selectedTaskIds = if (checked) selectedTaskIds - item.id else selectedTaskIds + item.id
                            },
                            onPause = { manager.pause(item.id) },
                            onResume = { manager.resume(item.id) },
                            onRetry = {
                                if (pendingRetryId == null) {
                                    permissionError = null
                                    if (item.sharedDownloads && !hasLegacyDownloadStoragePermission(context)) {
                                        pendingRetryId = item.id
                                        permissionRequest.launch(legacyDownloadStoragePermissions)
                                    } else {
                                        manager.retry(item.id)
                                    }
                                }
                            },
                            onCancel = { manager.cancel(item.id) },
                            onDelete = { deleteTaskId = item.id },
                        )
                    }
                }

                if (completedTasks.isNotEmpty()) {
                    item(key = "section_completed") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp, start = 2.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("已缓存剧集", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${completedTasks.size} 集 · ${CacheStorage.formatBytes(selectedDrama.completedBytes)}",
                                    color = Muted,
                                    fontSize = 12.sp,
                                )
                            }
                            // List / Grid view switcher
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Cream)
                                    .padding(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ViewModePill(
                                    icon = AppIconsMedia.FormatListBulleted,
                                    selected = !gridView,
                                    contentDescription = "列表视图",
                                    tag = "download_view_list",
                                    onClick = { gridView = false },
                                )
                                ViewModePill(
                                    icon = AppIcons.Grid,
                                    selected = gridView,
                                    contentDescription = "网格视图",
                                    tag = "download_view_grid",
                                    onClick = { gridView = true },
                                )
                            }
                        }
                    }

                    if (gridView) {
                        val rows = completedTasks.chunked(4)
                        items(rows, key = { "grid_${it.first().id}" }) { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowItems.forEach { item ->
                                    val checked = item.id in selectedTaskIds
                                    CompletedEpisodeGridTile(
                                        item = item,
                                        isPlaying = item.id == activeDownloadId,
                                        editing = editing,
                                        checked = checked,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (editing) {
                                                selectedTaskIds = if (checked) selectedTaskIds - item.id else selectedTaskIds + item.id
                                            } else if (item.id != activeDownloadId) {
                                                onPlay(item)
                                            }
                                        },
                                    )
                                }
                                repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        item(key = "completed_grouped_card") {
                            val shape = RoundedCornerShape(18.dp)
                            Surface(
                                shape = shape,
                                color = CardSurface,
                                modifier = Modifier.fillMaxWidth().border(1.dp, Line, shape),
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    completedTasks.forEachIndexed { idx, item ->
                                        val checked = item.id in selectedTaskIds
                                        CompletedEpisodeRow(
                                            item = item,
                                            isPlaying = item.id == activeDownloadId,
                                            editing = editing,
                                            checked = checked,
                                            onToggleSelect = {
                                                selectedTaskIds = if (checked) selectedTaskIds - item.id else selectedTaskIds + item.id
                                            },
                                            onPlay = { onPlay(item) },
                                            onDelete = { deleteTaskId = item.id },
                                        )
                                        if (idx < completedTasks.lastIndex) {
                                            HorizontalDivider(
                                                color = Line.copy(alpha = 0.55f),
                                                modifier = Modifier.padding(start = 64.dp, end = 14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (editing) {
                val allIds = selectedDrama.tasks.map(OfflineDownload::id)
                BatchEditFooter(
                    selectedCount = selectedTaskIds.size,
                    allSelected = selectedTaskIds.size == allIds.size && allIds.isNotEmpty(),
                    unitLabel = "集",
                    bottomClearance = navClearance,
                    onToggleAll = {
                        selectedTaskIds = if (selectedTaskIds.size == allIds.size) emptyList() else allIds
                    },
                    onDelete = { if (selectedTaskIds.isNotEmpty()) batchDeleteConfirm = true },
                )
            }
        }
    }

    // Download more episodes directly from series detail
    if (morePickerOpen && selectedDrama != null) {
        DownloadEpisodePicker(
            detail = selectedDrama.latestDetail,
            quality = settings.defaultQuality,
            manager = manager,
            onDismiss = { morePickerOpen = false },
        )
    }

    // Single episode delete confirmation
    val pendingDelete = downloads.firstOrNull { it.id == deleteTaskId && it.id != activeDownloadId }
    if (pendingDelete != null) {
        val completed = pendingDelete.state == DownloadState.COMPLETED
        AlertDialog(
            onDismissRequest = { deleteTaskId = null },
            title = { Text(if (completed) "删除缓存视频？" else "移除下载记录？") },
            text = { Text("《${pendingDelete.series.title}》第 ${pendingDelete.episode.index} 集") },
            confirmButton = {
                TextButton(onClick = {
                    manager.delete(pendingDelete.id)
                    deleteTaskId = null
                }) { Text("删除", color = StatusWarn) }
            },
            dismissButton = { TextButton(onClick = { deleteTaskId = null }) { Text("取消") } },
        )
    }

    // Whole series delete confirmation
    val pendingSeries = dramas.firstOrNull { it.id == deleteSeriesConfirmId }
    if (pendingSeries != null) {
        AlertDialog(
            onDismissRequest = { deleteSeriesConfirmId = null },
            title = { Text("删除整部剧缓存？") },
            text = { Text("将删除《${pendingSeries.title}》全部 ${pendingSeries.tasks.size} 条记录与已缓存视频，不可恢复。") },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("confirm_delete_series"),
                    onClick = {
                        manager.deleteSeries(pendingSeries.id)
                        deleteSeriesConfirmId = null
                        selectedDramaId = null
                    },
                ) { Text("全部删除", color = StatusWarn) }
            },
            dismissButton = { TextButton(onClick = { deleteSeriesConfirmId = null }) { Text("取消") } },
        )
    }

    // Batch delete confirmation (Level 1 series batch or Level 2 episode batch)
    if (batchDeleteConfirm) {
        val isSeriesLevel = selectedDrama == null
        val count = if (isSeriesLevel) selectedSeriesIds.size else selectedTaskIds.size
        AlertDialog(
            onDismissRequest = { batchDeleteConfirm = false },
            title = { Text(if (isSeriesLevel) "批量删除缓存剧集？" else "批量删除所选剧集？") },
            text = { Text(if (isSeriesLevel) "将删除所选 $count 部剧的全部缓存视频与下载记录。" else "将删除所选 $count 集缓存视频与下载记录。") },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("confirm_batch_delete"),
                    onClick = {
                        if (isSeriesLevel) {
                            val ids = downloads.filter { it.series.id in selectedSeriesIds }.map { it.id }
                            manager.deleteMany(ids)
                            selectedSeriesIds = emptyList()
                        } else {
                            manager.deleteMany(selectedTaskIds)
                            selectedTaskIds = emptyList()
                        }
                        editing = false
                        batchDeleteConfirm = false
                    },
                ) { Text("确认删除", color = StatusWarn) }
            },
            dismissButton = { TextButton(onClick = { batchDeleteConfirm = false }) { Text("取消") } },
        )
    }
}

@Composable
internal fun GlobalTransferBar(
    summary: DownloadSummary,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRetryFailed: () -> Unit,
) {
    val speedLabel = formatDownloadSpeed(summary.totalSpeedBytesPerSec)
    val headline = when {
        summary.activeCount > 0 -> buildString {
            append("正在下载 ${summary.activeCount} 集")
            if (speedLabel.isNotEmpty()) append(" · $speedLabel")
            if (summary.queuedCount > 0) append(" · 排队 ${summary.queuedCount}")
        }
        summary.queuedCount > 0 -> "排队等待 ${summary.queuedCount} 集"
        summary.pausedCount > 0 -> "已暂停 ${summary.pausedCount} 集"
        else -> "有 ${summary.failedCount} 集下载失败"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(AppIconsMedia.Download, null, Modifier.size(16.dp), tint = AccentInk)
        Text(headline, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (summary.inProgressCount > 0) {
            TextButton(
                onClick = onPauseAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp).testTag("downloads_pause_all"),
            ) { Text("全部暂停", color = AccentInk, fontSize = 12.sp) }
        } else if (summary.pausedCount > 0) {
            TextButton(
                onClick = onResumeAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp).testTag("downloads_resume_all"),
            ) { Text("全部继续", color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }
        if (summary.failedCount > 0) {
            TextButton(
                onClick = onRetryFailed,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp).testTag("downloads_retry_all"),
            ) { Text("重试失败", color = StatusWarn, fontSize = 12.sp) }
        }
    }
}
