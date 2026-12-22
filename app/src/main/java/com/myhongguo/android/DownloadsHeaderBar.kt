package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 下载管理页顶部栏：层级返回、管理模式切换与设置入口。 */
@Composable
internal fun DownloadsHeaderBar(
    atDramaLevel: Boolean,
    hasDramas: Boolean,
    editing: Boolean,
    showSettings: Boolean,
    onBack: () -> Unit,
    onBackToLevel1: () -> Unit,
    onToggleEditing: () -> Unit,
    onOpenSettings: () -> Unit,
) {
        Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (!atDramaLevel) {
                PageHeader("下载管理", "返回我的", "downloads_back", onBack = onBack)
            } else {
                PageHeader("缓存详情", "返回下载管理", "download_series_back", onBack = onBackToLevel1)
            }
        }
        if (hasDramas) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (editing) Orange else SoftOrange)
                    .clickable(onClick = onToggleEditing)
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
        if (showSettings) {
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
}
