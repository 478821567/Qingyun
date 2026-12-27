// SPDX-License-Identifier: Apache-2.0
package com.myhongguo.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun ColumnScope.UpdateDialogHeader(
    state: UpdateUiState,
    model: UpdateViewModel,
    update: AppUpdate?,
) {
    // Header: version milestone + close circle
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (update != null) "v${update.versionName}" else "检查更新",
                    color = Ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (update != null) {
                    Surface(shape = CircleShape, color = SoftOrange) {
                        Text(
                            text = "新版本",
                            color = AccentInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Text(
                text = "我的红果 Android ${BuildConfig.VERSION_NAME}",
                color = Muted,
                fontSize = 12.sp,
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Cream)
                .testTag("update_close")
                .clickable(onClick = model::dismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                AppIcons.Close,
                contentDescription = if (state.downloading) "转入后台下载" else "关闭",
                modifier = Modifier.size(16.dp),
                tint = Muted,
            )
        }
    }
}

@Composable
internal fun ColumnScope.UpdateDialogMetaPills(
    state: UpdateUiState,
    update: AppUpdate?,
    routePickerExpanded: Boolean,
    showRouteBar: Boolean,
    onRoutePickerExpandedChange: (Boolean) -> Unit,
) {
    // 3-Column Meta Pills Strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UpdateMetaPill(
            label = "安装包",
            value = if (update != null && update.sizeBytes > 0) updateSize(update.sizeBytes) else "—",
            modifier = Modifier.weight(1f),
        )
        val routeActive = showRouteBar
        val pillShape = RoundedCornerShape(14.dp)
        Surface(
            shape = pillShape,
            color = if (routeActive) SoftOrange else Canvas,
            modifier = Modifier
                .weight(1f)
                .clip(pillShape)
                .border(
                    width = 1.dp,
                    color = if (routeActive) AccentBorder else Color.Transparent,
                    shape = pillShape,
                )
                .testTag("update_route_toggle")
                .clickable(enabled = !state.downloading) { onRoutePickerExpandedChange(!routePickerExpanded) },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("线路 ▾", color = if (routeActive) AccentInk else Muted, fontSize = 11.sp)
                Text(
                    text = updateSourceShortLabel(state.source),
                    color = if (routeActive) AccentInk else Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        UpdateMetaPill(
            label = "校验",
            value = if (state.downloadedFile != null) "通过 ✓" else "SHA-256",
            valueColor = if (state.downloadedFile != null) StatusOk else Ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun ColumnScope.UpdateDialogRoutePicker(
    state: UpdateUiState,
    model: UpdateViewModel,
    showRouteBar: Boolean,
    onRoutePickerExpandedChange: (Boolean) -> Unit,
) {
    // Expandable route picker
    AnimatedVisibility(
        visible = showRouteBar,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Cream)
                    .padding(4.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                UpdateSource.entries.forEach { source ->
                    val selected = state.source == source
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CardSurface else Color.Transparent)
                            .selectable(
                                selected = selected,
                                enabled = !state.downloading,
                                role = Role.RadioButton,
                            ) {
                                model.selectSource(source)
                                onRoutePickerExpandedChange(false)
                            }
                            .testTag("update_source_${source.name.lowercase(Locale.ROOT)}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = updateSourceShortLabel(source),
                            color = if (selected) AccentInk else Muted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
            val routeHint = state.activeSource?.let { "当前命中：${it.label}" }
                ?: if (state.source == UpdateSource.AUTO) "自动" else "已指定 ${state.source.label}"
            Text(routeHint, color = Muted, fontSize = 11.sp)
        }
    }
}

internal fun updateSourceShortLabel(source: UpdateSource): String = when (source) {
    UpdateSource.AUTO -> "自动"
    UpdateSource.DIRECT -> "直连"
    UpdateSource.PROXY_PRIMARY -> "加速1"
    UpdateSource.PROXY_BACKUP -> "加速2"
    UpdateSource.PROXY_MONLOR -> "加速3"
}

@Composable
internal fun UpdateMetaPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Ink,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Canvas,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, color = Muted, fontSize = 11.sp)
            Text(
                text = value,
                color = valueColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun UpdatePrimaryPillButton(
    label: String,
    containerColor: Color,
    contentColor: Color,
    tag: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .testTag(tag)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, null, Modifier.size(18.dp), tint = contentColor)
            }
            Text(label, color = contentColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

internal fun updateSize(size: Long): String = if (size >= 1024 * 1024)
    String.format(Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0)) else "${size / 1024} KB"
