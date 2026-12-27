package com.myhongguo.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.myhongguo.android.danmaku.DanmakuEmojiPack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 存储设置: 实时展示视频/封面/更新包缓存占用并支持单项与一键清理. */
@Composable
internal fun StorageSettingsScreen(
    updateState: UpdateUiState,
    updateModel: UpdateViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(CacheSnapshot()) }
    var loading by remember { mutableStateOf(true) }
    var clearing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackTick by remember { mutableStateOf(0) }
    var measureTick by remember { mutableStateOf(0) }

    // 把操作结果写进提示条：feedback 非空时顶替常驻文案，FEEDBACK_VISIBLE_MS 后自动回落。
    fun notify(message: String) {
        feedback = message
        feedbackTick++
    }

    LaunchedEffect(feedbackTick) {
        if (feedbackTick > 0) {
            delay(FEEDBACK_VISIBLE_MS)
            feedback = null
        }
    }

    // 进入页面、回到前台、更新包下载状态变化时都重新测量，避免停留期间一直显示旧数值。
    LaunchedEffect(measureTick, updateState.downloading) {
        snapshot = CacheStorage.measure(context)
        loading = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        measureTick++
    }

    fun clearSingle(category: CacheCategory, label: String) {
        if (clearing) return
        if (category == CacheCategory.UPDATES && updateState.downloading) {
            notify("更新包正在下载中，暂不可清理")
            return
        }
        val before = when (category) {
            CacheCategory.MEDIA -> snapshot.mediaBytes
            CacheCategory.IMAGE -> snapshot.imageBytes
            CacheCategory.UPDATES -> snapshot.updatesBytes
        }
        if (before <= 0L) {
            notify("$label 暂无可清理内容")
            return
        }
        clearing = true
        scope.launch {
            snapshot = CacheStorage.clear(context, category, allowUpdatesCleanup = !updateState.downloading)
            if (category == CacheCategory.UPDATES && !updateState.downloading) {
                updateModel.clearDownloadedFile()
            }
            if (category == CacheCategory.IMAGE) DanmakuEmojiPack.invalidate()
            val remaining = when (category) {
                CacheCategory.MEDIA -> snapshot.mediaBytes
                CacheCategory.IMAGE -> snapshot.imageBytes
                CacheCategory.UPDATES -> snapshot.updatesBytes
            }
            if (remaining > 0L) {
                notify("$label 已清理，仍有 ${CacheStorage.formatBytes(remaining)} 在使用中")
            } else {
                notify("已清理$label（释放 ${CacheStorage.formatBytes(before)}）")
            }
            clearing = false
        }
    }

    fun clearAll() {
        if (clearing) return
        if (snapshot.totalBytes <= 0L) {
            notify("暂无可清理的缓存")
            return
        }
        val before = snapshot.totalBytes
        clearing = true
        scope.launch {
            val allowUpdates = !updateState.downloading
            snapshot = CacheStorage.clearAll(context, allowUpdatesCleanup = allowUpdates)
            if (allowUpdates) updateModel.clearDownloadedFile()
            DanmakuEmojiPack.invalidate()
            val freed = (before - snapshot.totalBytes).coerceAtLeast(0L)
            if (allowUpdates) {
                notify("已清理全部缓存（释放 ${CacheStorage.formatBytes(freed)}）")
            } else {
                notify("已清理视频与图片缓存，正在下载的更新包已跳过")
            }
            clearing = false
        }
    }

    val cardShape = RoundedCornerShape(22.dp)
    val navClearance = LocalNavClearance.current
    var exportingCrash by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("storage_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("存储设置", "返回软件设置", "storage_back", onBack)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("当前缓存占用", color = Muted, fontSize = 12.sp)
                        Text(
                            text = if (loading) "计算中…" else CacheStorage.formatBytes(snapshot.totalBytes),
                            color = Ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Surface(shape = CircleShape, color = Cream) {
                        Text(
                            text = if (snapshot.totalBytes > 0L) "均可安全清理" else "空间整洁",
                            color = Muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // 3-segment proportional bar
                val total = snapshot.totalBytes.coerceAtLeast(1L).toFloat()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Cream),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (snapshot.mediaBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.mediaBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(Orange),
                        )
                    }
                    if (snapshot.imageBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.imageBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(StatusBlue),
                        )
                    }
                    if (snapshot.updatesBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.updatesBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(StatusOk),
                        )
                    }
                }

                // Legend
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CacheLegendDot("视频", CacheStorage.formatBytes(snapshot.mediaBytes), Orange)
                    CacheLegendDot("图片", CacheStorage.formatBytes(snapshot.imageBytes), StatusBlue)
                    CacheLegendDot("安装包", CacheStorage.formatBytes(snapshot.updatesBytes), StatusOk)
                }

                val canClearAll = !loading && !clearing
                val hasCache = snapshot.totalBytes > 0L
                Surface(
                    shape = CircleShape,
                    color = if (hasCache) Orange else Cream,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .testTag("storage_clear_all")
                        .clickable(enabled = canClearAll, onClick = ::clearAll),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        if (clearing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Muted)
                        } else {
                            Icon(
                                AppIconsMedia.Delete,
                                null,
                                Modifier.size(17.dp),
                                tint = if (hasCache) OnOrange else Muted,
                            )
                        }
                        Text(
                            text = when {
                                clearing -> "正在清理缓存…"
                                hasCache -> "一键清理全部缓存（${CacheStorage.formatBytes(snapshot.totalBytes)}）"
                                else -> "暂无缓存可清理"
                            },
                            color = if (hasCache) OnOrange else Muted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // 常驻提示条：无操作时说明「不会登出」，有操作时临时替换成操作结果后自动回落。
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusOkSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIconsMedia.VerifiedUser, null, Modifier.size(16.dp), tint = StatusOk)
                        Text(
                            text = feedback ?: STORAGE_KEEP_LOGIN_HINT,
                            color = StatusOk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column {
                CacheItemRow(
                    title = "视频播放缓存",
                    subtitle = "剧集分段缓冲与预加载文件（当前未启用磁盘缓存）",
                    bytes = snapshot.mediaBytes,
                    dotColor = Orange,
                    enabled = !loading && !clearing,
                    tag = "storage_clear_media",
                    onClear = { clearSingle(CacheCategory.MEDIA, "视频播放缓存") },
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CacheItemRow(
                    title = "封面图片缓存",
                    subtitle = "封面图、推荐回帧图与弹幕表情包",
                    bytes = snapshot.imageBytes,
                    dotColor = StatusBlue,
                    enabled = !loading && !clearing,
                    tag = "storage_clear_image",
                    onClear = { clearSingle(CacheCategory.IMAGE, "封面图片缓存") },
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CacheItemRow(
                    title = "更新安装包",
                    subtitle = if (updateState.downloading) "正在下载更新包，暂不可清理" else "已下载待安装或残留的 APK",
                    bytes = snapshot.updatesBytes,
                    dotColor = StatusOk,
                    enabled = !loading && !clearing && !updateState.downloading,
                    tag = "storage_clear_updates",
                    onClear = { clearSingle(CacheCategory.UPDATES, "更新安装包") },
                )
            }
        }
        // 播放诊断放在崩溃诊断日志之前：反馈"某集一直转圈"属于高频诉求，先看到线路与耗时。
        PlaybackDiagnosticsCard(onFeedback = { notify(it) })
        // 崩溃黑匣子导出口：闪退记录只存在 App 私有目录，用户遇到闪退后可以从这里导出一份发给开发者。
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("崩溃诊断日志", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "应用崩溃闪退后可导出日志发给开发者排查",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                Surface(
                    shape = CircleShape,
                    color = if (exportingCrash) Cream else SoftOrange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .testTag("storage_export_crash")
                        .clickable(enabled = !exportingCrash) {
                            exportingCrash = true
                            scope.launch {
                                val text = CrashLogger.exportText(context)
                                if (text.isBlank()) {
                                    notify("暂无崩溃记录，说明最近没有闪退过")
                                } else {
                                    val stamp = java.text.SimpleDateFormat(
                                        "yyyyMMdd-HHmmss",
                                        java.util.Locale.ROOT,
                                    ).format(java.util.Date())
                                    val dir = context.getExternalFilesDir("crash-export")
                                        ?: java.io.File(context.filesDir, "crash-export")
                                    dir.mkdirs()
                                    val target = java.io.File(dir, "qy-crash-$stamp.txt")
                                    val ok = runCatching {
                                        target.writeText(text)
                                        true
                                    }.getOrDefault(false)
                                    if (ok) {
                                        notify("已导出崩溃日志到 ${target.name}")
                                    } else {
                                        notify("导出失败，请重试")
                                    }
                                }
                                exportingCrash = false
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = if (exportingCrash) "正在导出…" else "导出崩溃诊断日志",
                            color = if (exportingCrash) Muted else AccentInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CacheLegendDot(label: String, size: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text("$label $size", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun CacheItemRow(
    title: String,
    subtitle: String,
    bytes: Long,
    dotColor: Color,
    enabled: Boolean,
    tag: String,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(CacheStorage.formatBytes(bytes), color = Muted, fontSize = 12.sp)
            }
            Text(subtitle, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Surface(
            shape = CircleShape,
            color = if (enabled) Cream else Color.Transparent,
            modifier = Modifier
                .clip(CircleShape)
                .testTag(tag)
                .clickable(enabled = enabled, onClick = onClear),
        ) {
            Text(
                text = if (bytes > 0L) "清理" else "暂无",
                color = if (enabled) Ink else Muted.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * 播放诊断卡片：把 PlaybackDiag 的最近记录摊在存储设置页里，紧邻崩溃诊断日志。
 * 用户反馈"某集一直转圈"时，这里能直接看到是哪条线路、耗时多少、失败类型是什么，
 * 不必再让用户连电脑抓 logcat。界面只展示最近 [DIAG_VISIBLE_ROWS] 条，
 * 完整记录通过「复制」一次性写入剪贴板，条数与 [DIAG_TOTAL_ROWS] 一致。
 * 复制 / 刷新 / 清空的结果统一交给 [onFeedback] 显示在页面顶部提示条上。
 */
@Composable
private fun PlaybackDiagnosticsCard(onFeedback: (String) -> Unit) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(22.dp)
    var entries by remember { mutableStateOf(PlaybackDiag.recent(DIAG_VISIBLE_ROWS)) }
    Surface(
        shape = cardShape,
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Line, cardShape)
            .testTag("settings_playback_diag"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("播放诊断", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "显示最近${DIAG_VISIBLE_ROWS}条的取源与重连记录",
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
                Text(
                    text = "复制",
                    color = AccentInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .testTag("settings_diag_copy")
                        .clickable {
                            val rows = PlaybackDiag.recent(DIAG_TOTAL_ROWS)
                            val text = rows.joinToString("\n")
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            if (clipboard != null && text.isNotBlank()) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("播放诊断", text))
                                onFeedback("已复制${rows.size}条诊断记录")
                            } else {
                                onFeedback("暂无可复制的诊断记录")
                            }
                        },
                )
                Text(
                    text = "清空",
                    color = Muted,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .testTag("settings_diag_clear")
                        .clickable {
                            PlaybackDiag.clear()
                            entries = PlaybackDiag.recent(DIAG_VISIBLE_ROWS)
                            onFeedback("已清空播放诊断记录")
                        },
                )
                Text(
                    text = "刷新",
                    color = Muted,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .testTag("settings_diag_refresh")
                        .clickable {
                            entries = PlaybackDiag.recent(DIAG_VISIBLE_ROWS)
                            onFeedback("已刷新播放诊断记录")
                        },
                )
            }
            if (entries.isEmpty()) {
                Text("暂无记录", color = Muted, fontSize = 12.sp)
            } else {
                entries.forEach { line ->
                    Text(line, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
    }
}

/** 界面只展示最近这些条，够判断「刚才一次播放走的哪条线路」即可，同时避免卡片撑高。 */
private const val DIAG_VISIBLE_ROWS = 2

/** 复制导出的条数，与 PlaybackDiag 环形缓存的 60 条上限保持一致。 */
private const val DIAG_TOTAL_ROWS = 60

/** 提示条常驻文案：说明清理不会影响登录态，避免用户担心被登出。 */
private const val STORAGE_KEEP_LOGIN_HINT = "清理仅删除临时缓存与安装包，不会移除登录状态"

/** 操作反馈在提示条上停留的时长，之后回落为常驻文案。 */
private const val FEEDBACK_VISIBLE_MS = 2600L
