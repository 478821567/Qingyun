package com.myhongguo.android

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal data class ReleaseNoteSection(
    val title: String?,
    val items: List<String>,
)

/** Parses Markdown changelog headings (### 新增 / ### 优化 / ### 修复) into structured display groups. */
internal fun parseUpdateNotes(raw: String): List<ReleaseNoteSection> {
    if (raw.isBlank()) return emptyList()
    val sections = mutableListOf<ReleaseNoteSection>()
    var currentTitle: String? = null
    val currentItems = mutableListOf<String>()

    fun flush() {
        if (currentItems.isNotEmpty()) {
            sections += ReleaseNoteSection(currentTitle, currentItems.toList())
            currentItems.clear()
        }
    }

    raw.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach
        if (trimmed.startsWith("#")) {
            flush()
            currentTitle = trimmed.trimStart('#').trim().ifEmpty { null }
        } else {
            val cleaned = trimmed
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("• ")
                .trim()
            if (cleaned.isNotEmpty()) currentItems += cleaned
        }
    }
    flush()
    return sections
}

/** Installation and download remain owned by the update model, including return from Settings. */
@Composable
internal fun UpdateDialogs(
    state: UpdateUiState,
    model: UpdateViewModel,
    activity: Activity,
    deferred: Boolean = false,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, model, activity, deferred) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !deferred) model.onResume(activity)
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !deferred) model.onResume(activity)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.pendingAutoInstall, state.downloadedFile, deferred) {
        if (!deferred && state.pendingAutoInstall && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            model.deliverPendingAutoInstall(activity)
        }
    }
    if (!state.visible || deferred) return

    var showErrorDetails by rememberSaveable(state.error) { mutableStateOf(false) }
    var routePickerExpanded by rememberSaveable { mutableStateOf(false) }
    val showRouteBar = routePickerExpanded || state.error != null || (state.update == null && !state.downloading)
    val update = state.update
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val bodyMaxHeight = (screenHeight * 0.48f).coerceIn(140f, 380f).dp
    val sections = remember(update?.notes) { parseUpdateNotes(update?.notes.orEmpty()) }

    Dialog(
        onDismissRequest = model::dismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.50f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = model::dismiss,
                )
                .semantics { testTagsAsResourceId = true },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = CardSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (screenHeight * 0.88f).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .testTag("update_dialog"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Line),
                    )

                    UpdateDialogHeader(state, model, update)

                    UpdateDialogMetaPills(state, update, routePickerExpanded, showRouteBar) { routePickerExpanded = it }

                    UpdateDialogRoutePicker(state, model, showRouteBar) { routePickerExpanded = it }

                    UpdateDialogBody(state, model, update, sections, bodyMaxHeight, showErrorDetails) {
                        showErrorDetails = !showErrorDetails
                    }

                    UpdateDialogFooter(state, model, update, activity)
                }
            }
        }
    }
}
