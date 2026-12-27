// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

internal val DiscoverGenres = listOf(
    "short_play" to "短剧",
    "comic_series" to "漫剧",
    "ai_series" to "AI 剧",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscoverScreen(state: HongguoUiState, model: HongguoViewModel) {
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val genre = state.browseDraft.genre
    val index = DiscoverGenres.indexOfFirst { it.first == genre }.coerceAtLeast(0)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    var drag by remember { mutableFloatStateOf(0f) }
    val position = animateFloatAsState(
        targetValue = (index + drag).coerceIn(0f, DiscoverGenres.lastIndex.toFloat()),
        animationSpec = if (drag == 0f) ChannelScrollSpec else snap(),
        visibilityThreshold = 0.001f,
        label = "discover_genre",
    )
    val header: @Composable (Boolean) -> Unit = { stacked ->
        DiscoverSharedHeader(state, model, index, { position.value }, stacked) { showFilters = true }
    }
    Box(
        Modifier.fillMaxSize().channelSwipe(
            enabled = state.tab == AppTab.CATEGORY && state.series.selectedCard == null && !showFilters,
            onDrag = { drag = it * direction },
            onSwitch = { dx ->
                val next = index + if (dx * direction > 0f) 1 else -1
                DiscoverGenres.getOrNull(next)?.let { model.changeGenre(it.first) }
            },
        ),
    ) {
        // Switching genres starts a fresh list. Opening details and returning keeps the scroll position.
        key(genre) {
            ImmersiveTheater(state, model, header)
        }
    }
    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { model.discardBrowseDraft(); showFilters = false },
            containerColor = CardSurface,
        ) {
            FilterSheetContent(state, model) { showFilters = false }
        }
    }
}

internal val HongguoPalette.heroInk get() = if (isDark) ink else Color.White
internal val HongguoPalette.heroControl get() = Color.White.copy(alpha = if (isDark) 0.08f else 0.16f)
internal val HongguoPalette.heroSelection get() = if (isDark) accentText.copy(alpha = 0.16f) else Color.White
internal val HongguoPalette.heroSelectionInk get() = if (isDark) accentText else Color(0xFFA8321B)
internal val HongguoPalette.heroSelectionBorder get() = if (isDark) accentText.copy(alpha = 0.42f) else null
