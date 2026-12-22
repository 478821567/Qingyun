package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
