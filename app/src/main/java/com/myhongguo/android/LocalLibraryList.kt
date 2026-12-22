package com.myhongguo.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The unified history and local favorites pages share this three-column grid. */
@Composable
internal fun LocalLibraryList(
    entries: List<LibraryEntry>,
    history: Boolean,
    managing: Boolean,
    model: HongguoViewModel,
    modifier: Modifier,
    error: String? = null,
) {
    val kind = if (history) "history" else "favorites"
    val itemPrefix = if (history) "history" else "favorite"
    // 横屏一行 6 个，竖屏仍是 3 个。
    val columns = if (isWideLayout()) 6 else 3
    LazyColumn(
        modifier.testTag("${kind}_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp).plusNavClearance(),
    ) {
        if (error != null) item { FailurePanel(error, model::reloadLibrary, "${kind}_storage_retry") }
        if (history && managing && entries.isNotEmpty()) item {
            Text("从本设备移除", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (entries.isEmpty() && error == null) item {
            EmptyPrompt(
                if (history) "还没有观看记录" else "还没有收藏的剧集",
                if (history) "开始播放后，这里会记住集数和进度。" else "在剧集详情或播放器中收藏，喜欢的故事就会留在这里。",
            )
        }
        itemsIndexed(entries.chunked(columns), key = { _, row -> row.first().card.id }) { rowIndex, row ->
            Row(Modifier.fillMaxWidth().animateItem().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { column, entry ->
                    val index = rowIndex * columns + column
                    LibraryPosterCell(
                        entry = entry,
                        caption = entryCaption(entry),
                        tag = "${itemPrefix}_item_$index",
                        modifier = Modifier.weight(1f),
                        showProgress = history,
                        onOpen = { model.openLibrary(entry) },
                        badge = {
                            if (managing) RemoveBadge(
                                if (history) "从本设备移除《${entry.card.title}》的观看记录" else "取消收藏${entry.card.title}",
                                Modifier.align(Alignment.TopEnd).testTag("${itemPrefix}_remove_$index"),
                            ) {
                                if (history) model.removeHistory(entry.card.id) else model.removeFavorite(entry.card)
                            }
                        },
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun LocalClearDialog(history: Boolean, model: HongguoViewModel, onDismiss: () -> Unit) {
    val kind = if (history) "history" else "favorites"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (history) "清空观看历史？" else "清空全部收藏？") },
        text = { Text(if (history) "从本设备移除当前列表中的全部观看记录，账号云端记录仍会保留。" else "将移除当前列表中的全部收藏。") },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    if (history) model.clearHistory() else model.clearFavorites()
                },
                modifier = Modifier.testTag("confirm_clear_$kind"),
            ) { Text("确认清空") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
