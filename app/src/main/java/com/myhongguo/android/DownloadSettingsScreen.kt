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
internal fun DownloadSettingsScreen(manager: OfflineDownloadManager, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by manager.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val navClearance = LocalNavClearance.current
    val availableBytes = remember { availableDeviceStorageBytes(context) }

    var formatOpen by rememberSaveable { mutableStateOf(false) }
    var formatPending by remember { mutableStateOf(false) }
    var formatError by rememberSaveable { mutableStateOf<String?>(null) }
    var directoryPending by remember { mutableStateOf(false) }
    var directoryError by rememberSaveable { mutableStateOf<String?>(null) }

    fun changeDirectory(uri: Uri?) {
        directoryPending = true
        directoryError = null
        scope.launch {
            try {
                manager.setDirectory(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                directoryError = error.localizedMessage ?: "无法写入此目录，请选择其他文件夹。"
            } finally {
                directoryPending = false
            }
        }
    }
    val directoryPicker = rememberLauncherForActivityResult(OpenLocalDownloadDirectory) { uri ->
        if (uri != null) changeDirectory(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("download_settings_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHeader("下载设置", "返回软件设置", "download_settings_back", onBack)

        // Network & Concurrency
        DownloadCard {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(AppIconsMedia.Wifi, null, Modifier.size(20.dp), tint = AccentInk)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("仅 Wi-Fi 下载", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("使用移动网络时自动暂停任务，避免消耗流量", color = Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = settings.wifiOnly,
                    onCheckedChange = { checked -> scope.launch { runCatching { manager.setWifiOnly(checked) } } },
                    modifier = Modifier.testTag("download_wifi_only"),
                    colors = SwitchDefaults.colors(checkedThumbColor = OnOrange, checkedTrackColor = Orange),
                )
            }
            HorizontalDivider(color = Line.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 4.dp))
            Text("同时下载任务数", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(1 to "1 集", 2 to "2 集（推荐）", 3 to "3 集").forEach { (count, label) ->
                    val selected = settings.maxConcurrent == count
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) CardSurface else Color.Transparent)
                            .clickable { scope.launch { runCatching { manager.setMaxConcurrent(count) } } }
                            .padding(vertical = 8.dp)
                            .testTag("download_concurrent_$count"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (selected) AccentInk else Muted, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                    }
                }
            }
        }

        // Default Download Quality
        DownloadCard {
            Text("默认下载画质", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("选集缓存时默认选用该画质，也可在选集面板临时调整", color = Muted, fontSize = 12.sp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DownloadQualityOptions.forEach { option ->
                    val selected = settings.defaultQuality == option
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) CardSurface else Color.Transparent)
                            .clickable { scope.launch { runCatching { manager.setDefaultQuality(option) } } }
                            .padding(vertical = 8.dp)
                            .testTag("download_quality_${option.ifEmpty { "auto" }}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            downloadQualityLabel(option),
                            color = if (selected) AccentInk else Muted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Directory Card
        DownloadCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AppIconsMedia.Folder, null, Modifier.size(18.dp), tint = AccentInk)
                Text("保存目录", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(settings.directoryName, color = Ink, fontSize = 13.sp, modifier = Modifier.testTag("download_directory_name"))
            val spaceText = availableBytes?.let { "按剧名自动建子文件夹保存 · 手机剩余可用 ${CacheStorage.formatBytes(it)}" }
                ?: "按剧名自动建子文件夹保存"
            Text(spaceText, color = Muted, fontSize = 12.sp)
            directoryError?.let { Text(it, color = StatusWarn, fontSize = 12.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    enabled = !directoryPending,
                    modifier = Modifier.testTag("download_change_directory"),
                    onClick = {
                        directoryError = null
                        try {
                            directoryPicker.launch(settings.directoryUri?.let(Uri::parse))
                        } catch (_: ActivityNotFoundException) {
                            directoryError = "当前设备没有可用的文件夹选择器。"
                        }
                    },
                ) { Text(if (directoryPending) "正在校验目录…" else "选择文件夹", color = AccentInk) }
                if (settings.directoryUri != null) {
                    TextButton(enabled = !directoryPending, onClick = { changeDirectory(null) }) { Text("恢复默认", color = Muted) }
                }
            }
        }

        // Format Card
        DownloadCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("封装格式", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("推荐使用 MP4，兼容全部画质与设备播放器", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { formatError = null; formatOpen = true }, modifier = Modifier.testTag("download_choose_format")) {
                    Text(settings.format.label, color = AccentInk, fontWeight = FontWeight.SemiBold)
                    Icon(AppIcons.ExpandMore, null, modifier = Modifier.padding(start = 2.dp).size(18.dp), tint = AccentInk)
                }
            }
        }

        Text("修改目录、画质或格式后，新加入的下载任务会使用新的设置。", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
    }

    if (formatOpen) {
        AlertDialog(
            onDismissRequest = { if (!formatPending) formatOpen = false },
            title = { Text("选择封装格式") },
            text = {
                Column(Modifier.selectableGroup()) {
                    formatError?.let { Text(it, color = StatusWarn, fontSize = 13.sp) }
                    DownloadFormat.entries.forEach { format ->
                        val selected = settings.format == format
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("download_format_${format.name}")
                                .selectable(selected = selected, enabled = !formatPending, role = Role.RadioButton, onClick = {
                                    formatPending = true
                                    formatError = null
                                    scope.launch {
                                        try {
                                            manager.setFormat(format)
                                            formatOpen = false
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            formatError = "无法保存文件格式，请重试。"
                                        } finally {
                                            formatPending = false
                                        }
                                    }
                                })
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null, enabled = !formatPending)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(format.label, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    if (format == DownloadFormat.MP4) "推荐 · 原画直出，支持 H.264 与 H.265"
                                    else "兼容旧设备 · 仅支持 H.264 片源",
                                    color = Muted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(enabled = !formatPending, onClick = { formatOpen = false }) { Text("取消") } },
        )
    }
}

private object OpenLocalDownloadDirectory : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}
