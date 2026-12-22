package com.myhongguo.android

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset

/** The launch window and system bars always start on the 沉浸暗场 palette, the only theme left. */
internal fun ComponentActivity.storedThemePalette(): HongguoPalette = ImmersivePalette

/** Deeper pages slide above their parent. Both layers stay opaque while the pages move. */
internal fun AnimatedContentTransitionScope<String>.pageTransition(from: String, to: String): ContentTransform {
    fun depth(key: String) = when {
        key.startsWith("detail_") -> 3
        key == "tab_${AppTab.THEME_STYLE.name}" || key == "tab_${AppTab.PLAYBACK_SETTINGS.name}" ||
            key == "tab_${AppTab.ACCOUNT_SETTINGS.name}" || key == "tab_${AppTab.STORAGE_SETTINGS.name}" ||
            key == "tab_${AppTab.DOWNLOAD_SETTINGS.name}" || key == "tab_${AppTab.ACCOUNT.name}" -> 2
        key == "tab_${AppTab.SEARCH.name}" || key == "tab_${AppTab.RANK.name}" ||
            key == "tab_${AppTab.NEW_DRAMA_CALENDAR.name}" || key == "tab_${AppTab.DOWNLOADS.name}" ||
            key == "tab_${AppTab.SETTINGS.name}" || key == "tab_${AppTab.ABOUT.name}" ||
            key == "tab_${AppTab.PLAY_HISTORY.name}" || key == "tab_${AppTab.LOCAL_FAVORITES.name}" -> 1
        else -> 0
    }
    val fromDepth = depth(from)
    val toDepth = depth(to)
    val slide = tween<IntOffset>(if (toDepth > fromDepth) 260 else 220, easing = SmoothEase)
    return when {
        toDepth > fromDepth -> slideInHorizontally(slide) { it }
            .togetherWith(slideOutHorizontally(slide) { -it / 10 })
        toDepth < fromDepth -> slideInHorizontally(slide) { -it / 10 }
            .togetherWith(slideOutHorizontally(slide) { it })
        else -> EnterTransition.None.togetherWith(ExitTransition.None)
    }.using(null).apply { targetContentZIndex = toDepth.toFloat() }
}

/** Pages whose own picture or hero fills the area behind the status bar (they pad their top controls themselves). */
internal fun drawsUnderStatusBar(key: String): Boolean =
    key.startsWith("detail_") || key == "tab_${AppTab.ACCOUNT.name}" ||
        key == "tab_${AppTab.RANK.name}" || key == "tab_${AppTab.NEW_DRAMA_CALENDAR.name}" ||
        key == "tab_${AppTab.SEARCH.name}" || key == "tab_${AppTab.HOME.name}"

/** 系统权限框之前先讲清收益，避免用户在看剧途中被一个没有上下文的弹框打断。 */
@Composable
internal fun NotificationRationaleDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("开启通知，播控与下载进度更直观") },
        text = {
            Text(
                "后台播放（息屏听剧）不依赖通知权限。开启通知后，锁屏和通知栏才能显示播放控制，" +
                    "离线下载与版本更新进度也会推送提醒。",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("去开启") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("暂不") } },
    )
}
