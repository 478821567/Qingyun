package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
