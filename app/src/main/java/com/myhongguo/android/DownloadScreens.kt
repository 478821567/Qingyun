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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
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

internal val DownloadQualityOptions = listOf("", "1080p", "720p", "480p")

internal fun downloadQualityLabel(quality: String): String = when (quality.trim().lowercase(Locale.ROOT)) {
    "1080p" -> "1080P"
    "720p" -> "720P"
    "480p" -> "480P"
    else -> "自动"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadEpisodePicker(
    detail: DramaDetail,
    quality: String,
    manager: OfflineDownloadManager,
    currentEpisodeIndex: Int = 0,
    onOpenManager: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by manager.settings.collectAsStateWithLifecycle()
    val downloads by manager.downloads.collectAsStateWithLifecycle()
    val summary by manager.summary.collectAsStateWithLifecycle()
    val availableBytes = remember { availableDeviceStorageBytes(context) }

    val existingByEpisode = remember(detail.id, downloads, settings.format) {
        downloads.filter { it.series.id == detail.id && it.format == settings.format }
            .associateBy { it.episode.id }
    }
    val lockedStates = remember { setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.COMPLETED) }
    val selectableEpisodes = remember(detail.episodes, existingByEpisode) {
        detail.episodes.filter { existingByEpisode[it.id]?.state !in lockedStates }
    }

    var chosenQuality by rememberSaveable(detail.id) {
        mutableStateOf(settings.defaultQuality.ifBlank { quality }.trim().lowercase(Locale.ROOT))
    }
    var selectedIds by rememberSaveable(detail.id) { mutableStateOf<List<String>>(emptyList()) }
    var activeRange by rememberSaveable(detail.id) { mutableIntStateOf(0) }
    var submitting by remember { mutableStateOf(false) }
    var awaitingPermission by rememberSaveable(detail.id) { mutableStateOf(false) }
    var error by rememberSaveable(detail.id) { mutableStateOf<String?>(null) }

    val selection = selectableEpisodes.filter { it.id in selectedIds }
    val busy = submitting || awaitingPermission
    val ranges = remember(detail.episodes) { detail.episodes.chunked(30) }
    val safeRange = activeRange.coerceIn(0, (ranges.size - 1).coerceAtLeast(0))
    val displayedEpisodes = ranges.getOrElse(safeRange) { detail.episodes }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun enqueueSelection() {
        submitting = true
        error = null
        scope.launch {
            try {
                val count = manager.enqueue(detail, selection, chosenQuality)
                val message = if (count > 0) "已将 $count 集加入离线缓存" else "所选剧集已在缓存队列或已完成"
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                onDismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (storage: DownloadStorageException) {
                error = storage.localizedMessage ?: "无法访问下载目录，请检查权限或选择其他文件夹。"
            } catch (_: Exception) {
                error = "无法保存下载任务，请检查设备存储空间后重试。"
            } finally {
                submitting = false
            }
        }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (!awaitingPermission) return@rememberLauncherForActivityResult
        awaitingPermission = false
        if (grants.isNotEmpty() && hasLegacyDownloadStoragePermission(context)) {
            enqueueSelection()
        } else {
            error = "请在系统应用权限中允许存储访问，或前往「下载设置」选择其他文件夹。"
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        containerColor = CardSurface,
        contentColor = Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp)
                .testTag("download_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("离线缓存", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val freeLabel = availableBytes?.let { " · 可用 ${CacheStorage.formatBytes(it)}" }.orEmpty()
                    Text(
                        "${settings.format.label} · ${settings.directoryName}$freeLabel",
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(enabled = !busy, onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(AppIcons.Close, contentDescription = "关闭", tint = Muted, modifier = Modifier.size(18.dp))
                }
            }

            // Quality segmented selector
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("画质", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp))
                DownloadQualityOptions.forEach { option ->
                    val active = chosenQuality == option
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) CardSurface else Color.Transparent)
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) Line else Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                            )
                            .clickable(enabled = !busy) { chosenQuality = option }
                            .padding(vertical = 6.dp)
                            .testTag("download_picker_quality_${option.ifEmpty { "auto" }}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            downloadQualityLabel(option),
                            color = if (active) AccentInk else Muted,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            error?.let { Text(it, color = StatusWarn, fontSize = 12.sp) }

            // Range tabs + quick selection helpers
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (ranges.size > 1) {
                        ranges.forEachIndexed { idx, chunk ->
                            val selected = idx == safeRange
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) SoftOrange else Cream)
                                    .clickable { activeRange = idx }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    "${chunk.first().index}-${chunk.last().index}",
                                    color = if (selected) AccentInk else Muted,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    } else {
                        Text("共 ${detail.episodes.size} 集", color = Muted, fontSize = 12.sp)
                    }
                }
                if (selectableEpisodes.isNotEmpty()) {
                    val nextBatch = remember(detail.episodes, currentEpisodeIndex, existingByEpisode) {
                        val start = currentEpisodeIndex.coerceIn(0, (detail.episodes.size - 1).coerceAtLeast(0))
                        detail.episodes.drop(start)
                            .filter { existingByEpisode[it.id]?.state !in lockedStates }
                            .take(10)
                    }
                    if (nextBatch.isNotEmpty() && selectableEpisodes.size > 10) {
                        TextButton(
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp).testTag("download_select_next10"),
                            onClick = { selectedIds = (selectedIds + nextBatch.map(Episode::id)).distinct() },
                        ) { Text("后10集", color = AccentInk, fontSize = 12.sp) }
                    }
                    val allSelected = selection.size == selectableEpisodes.size
                    TextButton(
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp).testTag("download_select_all"),
                        onClick = { selectedIds = if (allSelected) emptyList() else selectableEpisodes.map(Episode::id) },
                    ) { Text(if (allSelected) "清空" else "全选", color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
            }

            if (selectableEpisodes.isEmpty()) {
                Text("本剧所有剧集均已缓存或在下载队列中。", color = Muted, fontSize = 13.sp)
            }

            // Episode grid
            // 用真实窗口容器高度而不是 Configuration.screenHeightDp：分屏/折叠屏与实际显示区域一致。
            val containerHeight = with(LocalDensity.current) {
                LocalWindowInfo.current.containerSize.height.toDp()
            }
            val maxGridHeight = (containerHeight * 0.38f).coerceIn(180.dp, 320.dp)
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.fillMaxWidth().heightIn(max = maxGridHeight),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(displayedEpisodes, key = Episode::id) { episode ->
                    val task = existingByEpisode[episode.id]
                    val locked = task != null && task.state in lockedStates
                    val selected = !locked && episode.id in selectedIds
                    val shape = RoundedCornerShape(10.dp)
                    val bg = when {
                        selected -> Orange
                        task?.state == DownloadState.COMPLETED -> StatusOk.copy(alpha = 0.12f)
                        locked -> SoftOrange
                        else -> Cream
                    }
                    val borderColor = when {
                        selected -> Orange
                        task?.state == DownloadState.FAILED -> StatusWarn.copy(alpha = 0.55f)
                        else -> Color.Transparent
                    }
                    Surface(
                        shape = shape,
                        color = bg,
                        modifier = Modifier.border(if (borderColor != Color.Transparent) 1.dp else 0.dp, borderColor, shape),
                    ) {
                        Box(
                            modifier = Modifier
                                .testTag("download_select_episode_${episode.index}")
                                .clip(shape)
                                .toggleable(
                                    value = selected,
                                    enabled = !locked && !busy,
                                    role = Role.Checkbox,
                                    onValueChange = { checked ->
                                        selectedIds = if (checked) (selectedIds + episode.id).distinct() else selectedIds - episode.id
                                    },
                                )
                                .semantics { contentDescription = "第 ${episode.index} 集" }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 6.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    episode.index.toString(),
                                    color = when {
                                        selected -> OnOrange
                                        task?.state == DownloadState.COMPLETED -> StatusOk
                                        locked -> AccentInk
                                        else -> Ink
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                                when (task?.state) {
                                    DownloadState.COMPLETED -> Icon(AppIconsMedia.DownloadDone, null, Modifier.size(11.dp), tint = StatusOk)
                                    DownloadState.DOWNLOADING -> Text("下载中", color = AccentInk, fontSize = 9.sp, maxLines = 1)
                                    DownloadState.QUEUED -> Text("排队中", color = AccentInk, fontSize = 9.sp, maxLines = 1)
                                    DownloadState.PAUSED -> Text("已暂停", color = if (selected) OnOrange else Muted, fontSize = 9.sp, maxLines = 1)
                                    DownloadState.FAILED -> Text("重下", color = if (selected) OnOrange else StatusWarn, fontSize = 9.sp, maxLines = 1)
                                    else -> {}
                                }
                            }
                        }
                    }
                }
            }

            // Bottom action bar
            HorizontalDivider(color = Line.copy(alpha = 0.6f))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onOpenManager != null) {
                    val badge = summary.inProgressCount + summary.completedCount
                    TextButton(
                        enabled = !busy,
                        onClick = onOpenManager,
                        modifier = Modifier.testTag("download_picker_open_manager"),
                    ) {
                        Icon(AppIconsMedia.Download, null, Modifier.size(16.dp), tint = Ink)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (badge > 0) "查看缓存($badge)" else "缓存管理",
                            color = Ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = selection.isNotEmpty() && !busy,
                    modifier = Modifier.height(42.dp).testTag("download_enqueue"),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (settings.directoryUri == null && !hasLegacyDownloadStoragePermission(context)) {
                            error = null
                            awaitingPermission = true
                            permissionRequest.launch(legacyDownloadStoragePermissions)
                        } else {
                            enqueueSelection()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
                ) {
                    Text(
                        if (selection.isEmpty()) "请选择剧集" else "开始缓存 (${selection.size} 集)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
