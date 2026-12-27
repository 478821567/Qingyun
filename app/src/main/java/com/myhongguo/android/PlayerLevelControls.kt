// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal const val LevelButtonHoldExpandDelayMillis = 180L
internal val LevelButtonDragSpanDp = 140.dp
internal val LevelControlsContainerHeightDp = 172.dp
internal val LevelCollapsedCapsuleDp = 38.dp
internal val LevelExpandedCapsuleWidthDp = 46.dp
internal val LevelExpandedCapsuleHeightDp = 164.dp

internal enum class LevelButtonPhase1 { TAP, DRAGGING, CANCELLED }

@Composable
internal fun PlayerLevelControls(
    openControl: PlayerLevelControl?,
    level: Float,
    holdingControl: PlayerLevelControl?,
    onToggle: (PlayerLevelControl) -> Unit,
    onHoldStart: (PlayerLevelControl) -> Float,
    onLevelChange: (PlayerLevelControl, Float) -> Unit,
    onHoldEnd: (PlayerLevelControl, didDrag: Boolean, wasOpenAtDown: Boolean) -> Unit,
    onPressingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(LevelControlsContainerHeightDp)
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp),
    ) {
        PlayerLevelSideControl(
            control = PlayerLevelControl.BRIGHTNESS,
            isStart = true,
            expanded = openControl == PlayerLevelControl.BRIGHTNESS,
            holding = holdingControl == PlayerLevelControl.BRIGHTNESS,
            level = level,
            onToggle = onToggle,
            onHoldStart = onHoldStart,
            onLevelChange = onLevelChange,
            onHoldEnd = onHoldEnd,
            onPressingChange = onPressingChange,
            modifier = Modifier.align(Alignment.TopStart),
        )
        PlayerLevelSideControl(
            control = PlayerLevelControl.VOLUME,
            isStart = false,
            expanded = openControl == PlayerLevelControl.VOLUME,
            holding = holdingControl == PlayerLevelControl.VOLUME,
            level = level,
            onToggle = onToggle,
            onHoldStart = onHoldStart,
            onLevelChange = onLevelChange,
            onHoldEnd = onHoldEnd,
            onPressingChange = onPressingChange,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}
