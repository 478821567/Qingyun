package com.myhongguo.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun DramaDetail.episodeCountLabel(fullPrefix: String = "共"): String =
    if (serializing == true) {
        val latest = episodes.lastOrNull()?.index?.takeIf { it > 0 } ?: episodes.size
        "更新至 $latest 集"
    } else "$fullPrefix ${episodes.size} 集"

/** Shared by the detail page and both player pickers. Finished shows can still be unfollowed. */
@Composable
internal fun FollowSeriesButton(
    detail: DramaDetail,
    following: Boolean,
    onToggle: () -> Unit,
) {
    var confirming by remember(detail.id, following) { mutableStateOf(false) }
    val ink = if (following) Ink else AccentInk
    Surface(
        onClick = { if (following) confirming = true else onToggle() },
        shape = CircleShape,
        color = if (following) Cream else SoftOrange,
        modifier = Modifier.testTag("follow_toggle").semantics {
            contentDescription = if (following) "取消追更" else "追更"
        },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (following) AppIcons.Check else AppIcons.Add, null, Modifier.size(16.dp), tint = ink)
            Text(if (following) "已追更" else "追更", color = ink, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("取消追更《${detail.title}》？") },
            text = { Text("收藏和观看历史会保留。") },
            confirmButton = {
                TextButton(onClick = { confirming = false; onToggle() }, modifier = Modifier.testTag("unfollow_confirm")) {
                    Text("取消追更")
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("保留追更") } },
        )
    }
}
