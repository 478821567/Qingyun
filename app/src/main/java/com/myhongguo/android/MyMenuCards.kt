package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Suppress("UnusedParameter")
@Composable
internal fun MyMainMenuCard(
    updateState: UpdateUiState,
    downloadStatus: String?,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onQuickUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val update = updateState.update
    Surface(
        shape = shape,
        color = CardSurface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape),
    ) {
        Column {
            MyMainMenuRow(
                title = "软件设置",
                subtitle = "外观 · 播放 · 账号 · 存储",
                icon = AppIconsMedia.Settings,
                tag = "my_settings",
                onClick = onSettings,
            )
            HorizontalDivider(
                color = Line.copy(alpha = 0.55f),
                modifier = Modifier.padding(start = 64.dp, end = 16.dp),
            )
            val pct = updateState.downloadProgress?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
            val ready = !updateState.downloading && updateState.downloadedFile != null && update != null
            MyMainMenuRow(
                title = "关于软件",
                subtitle = when {
                    updateState.downloading -> if (pct != null) "后台下载更新中 $pct%" else "后台下载更新中…"
                    ready -> "v${update.versionName} 已下载就绪 · 点此安装"
                    update != null -> "发现新版本 v${update.versionName} · 版本与许可"
                    else -> "我的红果 v${BuildConfig.VERSION_NAME} · 检查更新"
                },
                icon = AppIcons.Info,
                tag = "my_about",
                onClick = onAbout,
                showDot = update != null,
            ) {
                val badge = when {
                    updateState.downloading -> if (pct != null) "下载 $pct%" else "下载中"
                    ready -> "待安装"
                    update != null -> "新版 ${update.versionName}"
                    else -> null
                }
                if (badge == null) {
                    MyMenuStatus("v${BuildConfig.VERSION_NAME}")
                } else {
                    Surface(
                        shape = CircleShape,
                        color = if (ready) StatusOkSoft else SoftOrange,
                        modifier = Modifier
                            .testTag("my_update_badge")
                            .clickable(onClick = onQuickUpdate),
                    ) {
                        Text(
                            text = badge,
                            color = if (ready) StatusOk else AccentInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MyMenuStatus(text: String) {
    Text(text, color = Muted, fontSize = 12.sp, maxLines = 1)
}

@Composable
internal fun MyMainMenuRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
    showDot: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(36.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(19.dp), tint = Ink)
            }
            if (showDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Orange)
                        .border(1.5.dp, CardSurface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
        Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
    }
}
