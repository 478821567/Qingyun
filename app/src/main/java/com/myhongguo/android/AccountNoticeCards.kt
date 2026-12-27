package com.myhongguo.android

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cinema-styled watch history card replacing the plain TextButton, echoing LibraryScreen's TheaterResumeCard. */
@Composable
internal fun AccountHistorySpotlightCard(
    latest: LibraryEntry?,
    historyCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF2B1814))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .testTag("account_open_history")
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (latest != null) {
            val ep = latest.episodeIndex.coerceAtLeast(1)
            val pct = if (latest.card.episodeCount > 0) {
                ((ep.toFloat() / latest.card.episodeCount).coerceIn(0.01f, 1f) * 100).toInt()
            } else null
            Cover(
                url = latest.card.cover,
                title = latest.card.title,
                modifier = Modifier
                    .width(48.dp)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.13f),
                ) {
                    Text(
                        text = if (historyCount > 0) "观看历史 · 共 $historyCount 部" else "观看历史",
                        color = Color(0xFFFFCEB6),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = latest.card.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = latest.completedCaption ?: "第 $ep 集 · ${libraryPositionLabel(latest.positionMs)}",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatchProgress(
                        entry = latest,
                        modifier = Modifier.weight(1f),
                        track = Color.White.copy(alpha = 0.24f),
                        fill = Color(0xFFFF896D),
                    )
                    if (pct != null) {
                        Text(
                            text = "$pct%",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Orange),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIconsMedia.History, null, Modifier.size(18.dp), tint = OnOrange)
                }
                Text("全部", color = Color.White.copy(alpha = 0.76f), fontSize = 10.sp)
            }
        } else {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIconsMedia.History, null, Modifier.size(20.dp), tint = Color(0xFFFFCEB6))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("观看历史", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("观看过的短剧会统一记录在这里", color = Color.White.copy(alpha = 0.74f), fontSize = 12.sp)
            }
            Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
internal fun AccountPendingProgressCard(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(StatusWarnSoft)
            .border(1.dp, StatusWarn.copy(alpha = 0.3f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("account_pending_progress"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(AppIconsMedia.CloudSync, null, Modifier.size(17.dp), tint = StatusWarn)
        Text(
            text = "还有 $count 条观看进度待确认 · 前往账号设置查看",
            color = Ink,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
        Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = StatusWarn)
    }
}

@Composable
internal fun AccountTopNoticeCard(
    message: String?,
    diagnostic: String?,
    diagnosticCopied: Boolean,
    onCopyDiagnostic: (String) -> Unit,
    onConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = Cream,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            message?.let { text ->
                Text(text, color = Ink, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.testTag("account_message"))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                diagnostic?.let { info ->
                    TextButton(
                        onClick = { onCopyDiagnostic(info) },
                        modifier = Modifier.testTag("account_copy_diagnostic"),
                    ) { Text("复制诊断信息", fontSize = 12.sp) }
                    if (diagnosticCopied) {
                        Text(
                            "诊断信息已复制",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("account_diagnostic_copied"),
                        )
                    }
                }
                if (message != null) {
                    TextButton(onClick = onConsume) { Text("知道了", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
internal fun AccountAvatar(url: String?, size: Dp, initial: String? = null) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (initial != null) SoftOrange else Cream)
            .border(1.dp, if (initial != null) AccentBorder else Line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!initial.isNullOrBlank()) {
            Text(initial, color = AccentInk, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
        } else {
            Icon(AppIcons.Person, null, Modifier.size(size * 0.56f), tint = Muted)
        }
        AccountAvatarImage(url)
    }
}

internal fun decodeAccountQr(bytes: ByteArray?): androidx.compose.ui.graphics.ImageBitmap? {
    if (bytes == null || bytes.size > 1024 * 1024) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) return null
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
}
