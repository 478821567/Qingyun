// SPDX-License-Identifier: Apache-2.0
package com.myhongguo.android

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Suppress("LongMethod") // TODO(P0): split dialog body sections
@Composable
internal fun ColumnScope.UpdateDialogBody(
    state: UpdateUiState,
    model: UpdateViewModel,
    update: AppUpdate?,
    sections: List<ReleaseNoteSection>,
    bodyMaxHeight: Dp,
    showErrorDetails: Boolean,
    onToggleErrorDetails: () -> Unit,
) {
    // Scrollable body: checking / changelog / status / permission / error
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .heightIn(max = bodyMaxHeight)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.checking) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Canvas,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = Orange)
                    Text(
                        text = "正在通过${(state.activeSource ?: state.source).label}检查版本…",
                        color = Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else if (update != null && sections.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Canvas,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sections.forEach { section ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            section.title?.let { heading ->
                                val (bg, fg) = when {
                                    heading.contains("新增") -> SoftOrange to AccentInk
                                    heading.contains("优化") -> StatusBlueSoft to StatusBlue
                                    heading.contains("修复") -> StatusOkSoft to StatusOk
                                    else -> Cream to Ink
                                }
                                Surface(shape = RoundedCornerShape(6.dp), color = bg) {
                                    Text(
                                        text = heading,
                                        color = fg,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            section.items.forEach { itemText ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 7.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(Muted),
                                    )
                                    Text(
                                        text = itemText,
                                        color = Ink.copy(alpha = 0.9f),
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (update == null && state.error == null && state.status.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Canvas,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(AppIcons.CheckCircle, null, Modifier.size(20.dp), tint = StatusOk)
                    Text(state.status, color = Ink, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
        }

        if (state.installPermissionRequired) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StatusWarnSoft,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        AppIconsMedia.ErrorOutline,
                        null,
                        Modifier.padding(top = 1.dp).size(17.dp),
                        tint = StatusWarn,
                    )
                    Text(
                        text = "需授权「安装未知应用」，允许后返回本页即可自动继续安装。",
                        color = StatusWarn,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }

        if (state.error != null) {
            val fallbackSource = UpdateSources.nextProxy(state.source)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StatusWarnSoft,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(AppIconsMedia.ErrorOutline, null, Modifier.size(16.dp), tint = StatusWarn)
                        Text(
                            text = state.status.ifBlank { "当前线路暂时无法完成更新" },
                            color = StatusWarn,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = StatusWarn,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    model.selectSource(fallbackSource)
                                    if (update != null) model.downloadUpdate()
                                },
                        ) {
                            Text(
                                text = "改用${fallbackSource.label}重试",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        Text(
                            text = if (showErrorDetails) "收起详情" else "查看详情",
                            color = StatusWarn,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onToggleErrorDetails() }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    if (showErrorDetails) {
                        Text(
                            text = state.error,
                            color = StatusWarn.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("LongMethod") // TODO(P0): split dialog footer branches
@Composable
internal fun ColumnScope.UpdateDialogFooter(
    state: UpdateUiState,
    model: UpdateViewModel,
    update: AppUpdate?,
    activity: Activity,
) {
    // Thumb-zone Footer (Button-as-Progress during download)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.downloading -> {
                val rawProgress = state.downloadProgress?.coerceIn(0f, 1f)
                val animatedProgress by animateFloatAsState(
                    targetValue = rawProgress ?: 0f,
                    animationSpec = tween(160),
                    label = "update_download_progress",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(SoftOrange),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (rawProgress != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress)
                                    .background(Orange),
                            )
                            val pct = (rawProgress * 100).toInt()
                            val sizeNote = if (update != null && update.sizeBytes > 0) {
                                val done = (update.sizeBytes * rawProgress).toLong()
                                " · ${updateSize(done)}/${updateSize(update.sizeBytes)}"
                            } else ""
                            Text(
                                text = "下载中 $pct%$sizeNote",
                                color = if (rawProgress > 0.45f) OnOrange else AccentInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxSize(),
                                color = Orange.copy(alpha = 0.25f),
                                trackColor = SoftOrange,
                            )
                            Text(
                                text = "正在下载更新…",
                                color = AccentInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .testTag("update_cancel")
                            .clickable(onClick = model::cancelDownload),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIcons.Close, contentDescription = "取消下载", modifier = Modifier.size(18.dp), tint = Ink)
                    }
                }
                UpdatePrimaryPillButton(
                    label = "后台静默下载",
                    containerColor = Cream,
                    contentColor = Ink,
                    tag = "update_background",
                    onClick = model::minimizeToBackground,
                )
                Text(
                    text = "当前命中：${(state.activeSource ?: state.source).label} · 完成后自动校验并安装",
                    color = Muted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.checking -> {
                UpdatePrimaryPillButton(
                    label = "后台继续检查",
                    containerColor = Cream,
                    contentColor = Ink,
                    tag = "update_cancel",
                    onClick = model::dismiss,
                )
            }

            state.installPermissionRequired -> {
                UpdatePrimaryPillButton(
                    label = "去授权并继续安装",
                    containerColor = Orange,
                    contentColor = OnOrange,
                    tag = "update_permission",
                    onClick = { model.openInstaller(activity) },
                )
            }

            state.downloadedFile != null -> {
                UpdatePrimaryPillButton(
                    label = "校验通过 · 立即安装",
                    containerColor = StatusOk,
                    contentColor = Color.White,
                    tag = "update_install",
                    leadingIcon = AppIconsMedia.VerifiedUser,
                    onClick = { model.openInstaller(activity) },
                )
            }

            state.error != null -> {
                UpdatePrimaryPillButton(
                    label = if (update != null) "重新下载" else "重试",
                    containerColor = Orange,
                    contentColor = OnOrange,
                    tag = "update_retry",
                    onClick = { if (update != null) model.downloadUpdate() else model.checkForUpdates() },
                )
                if (update != null) {
                    UpdatePrimaryPillButton(
                        label = "后台静默重试",
                        containerColor = Cream,
                        contentColor = Ink,
                        tag = "update_download_background",
                        onClick = model::downloadUpdateInBackground,
                    )
                }
            }

            update != null -> {
                UpdatePrimaryPillButton(
                    label = "立即下载更新",
                    containerColor = Orange,
                    contentColor = OnOrange,
                    tag = "update_download",
                    onClick = model::downloadUpdate,
                )
                UpdatePrimaryPillButton(
                    label = "后台静默下载",
                    containerColor = Cream,
                    contentColor = Ink,
                    tag = "update_download_background",
                    onClick = model::downloadUpdateInBackground,
                )
            }

            else -> {
                UpdatePrimaryPillButton(
                    label = "关闭",
                    containerColor = Cream,
                    contentColor = Ink,
                    tag = "update_cancel",
                    onClick = model::dismiss,
                )
            }
        }
    }
}
