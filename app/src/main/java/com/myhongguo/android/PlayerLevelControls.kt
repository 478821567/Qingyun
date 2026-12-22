// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private const val LevelButtonHoldExpandDelayMillis = 180L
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

@Composable
internal fun PlayerLevelSideControl(
    control: PlayerLevelControl,
    isStart: Boolean,
    expanded: Boolean,
    holding: Boolean,
    level: Float,
    onToggle: (PlayerLevelControl) -> Unit,
    onHoldStart: (PlayerLevelControl) -> Float,
    onLevelChange: (PlayerLevelControl, Float) -> Unit,
    onHoldEnd: (PlayerLevelControl, didDrag: Boolean, wasOpenAtDown: Boolean) -> Unit,
    onPressingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var buttonPressed by remember(control) { mutableStateOf(false) }
    var trackDragging by remember(control) { mutableStateOf(false) }
    var rawOverdragPx by remember(control) { mutableFloatStateOf(0f) }
    // Cache this side's own level so switching directly from Brightness to Volume never flashes the
    // other side's value while this capsule finishes its collapse animation.
    var cachedLevel by remember(control) { mutableFloatStateOf(level.coerceIn(0f, 1f)) }
    if (expanded) cachedLevel = level.coerceIn(0f, 1f)

    val latestExpanded by rememberUpdatedState(expanded)
    val latestLevel by rememberUpdatedState(cachedLevel)
    val latestOnToggle by rememberUpdatedState(onToggle)
    val latestOnHoldStart by rememberUpdatedState(onHoldStart)
    val latestOnLevelChange by rememberUpdatedState(onLevelChange)
    val latestOnHoldEnd by rememberUpdatedState(onHoldEnd)
    val latestOnPressingChange by rememberUpdatedState(onPressingChange)

    val activelyAdjusting = holding || trackDragging
    val expandProgress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = if (expanded) {
            spring(dampingRatio = 0.80f, stiffness = 420f, visibilityThreshold = 0.002f)
        } else {
            spring(dampingRatio = 0.90f, stiffness = 520f, visibilityThreshold = 0.002f)
        },
        label = "${control.tag}_expand",
    )
    val clampedExpand = expandProgress.coerceIn(0f, 1f)
    val displayedLevel by animateFloatAsState(
        targetValue = cachedLevel.coerceIn(0f, 1f),
        animationSpec = if (activelyAdjusting) {
            snap()
        } else {
            spring(dampingRatio = 0.92f, stiffness = 750f, visibilityThreshold = 0.002f)
        },
        label = "${control.tag}_level",
    )
    val pressScale by animateFloatAsState(
        targetValue = when {
            holding -> 1.03f
            buttonPressed && !expanded -> 0.91f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f, visibilityThreshold = 0.002f),
        label = "${control.tag}_press_scale",
    )
    val animatedOverdragPx by animateFloatAsState(
        targetValue = rawOverdragPx,
        animationSpec = if (holding) snap() else spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "${control.tag}_overdrag",
    )
    val maxOverdragVisualPx = remember(density) { with(density) { 4.dp.toPx() } }
    val overdragVisualPx = dampedOverdragOffsetPx(animatedOverdragPx, maxOverdragVisualPx)
    val trackWidthDp by animateDpAsState(
        targetValue = if (activelyAdjusting) 14.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
        label = "${control.tag}_track_width",
    )
    val iconTint by animateColorAsState(
        targetValue = if (expanded || buttonPressed) Orange else Color.White,
        animationSpec = tween(160),
        label = "${control.tag}_icon_tint",
    )

    val capsuleWidth = lerp(LevelCollapsedCapsuleDp, LevelExpandedCapsuleWidthDp, clampedExpand)
    val capsuleHeight = lerp(LevelCollapsedCapsuleDp, LevelExpandedCapsuleHeightDp, clampedExpand)
    val capsuleTopPadding = lerp(11.dp, 4.dp, clampedExpand)
    val iconSlotHeight = lerp(LevelCollapsedCapsuleDp, 50.dp, clampedExpand)
    val capsuleShape = RoundedCornerShape(capsuleWidth / 2f)
    val backgroundAlpha = 0.56f + (0.78f - 0.56f) * clampedExpand
    val borderAlpha = 0.10f + ((if (activelyAdjusting) 0.28f else 0.16f) - 0.10f) * clampedExpand
    val trackAlpha = ((clampedExpand - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val badgeProgress = ((clampedExpand - 0.16f) / 0.84f).coerceIn(0f, 1f)
    val showExpandedChildren = expanded || clampedExpand > 0.02f

    Box(modifier = modifier.height(LevelControlsContainerHeightDp)) {
        // Floating readout pill sits beside the vertical capsule so the thumb never occludes the percentage.
        if (showExpandedChildren) {
            val percent = (displayedLevel * 100f).roundToInt()
            val slideOffsetPx = remember(density, isStart) {
                with(density) { (if (isStart) -14.dp else 14.dp).toPx() }
            }
            Row(
                modifier = Modifier
                    .align(if (isStart) Alignment.TopStart else Alignment.TopEnd)
                    .padding(
                        top = 94.dp,
                        start = if (isStart) 56.dp else 0.dp,
                        end = if (isStart) 0.dp else 56.dp,
                    )
                    .graphicsLayer {
                        alpha = badgeProgress
                        translationX = slideOffsetPx * (1f - badgeProgress)
                        translationY = overdragVisualPx * 0.45f
                        val scale = 0.90f + 0.10f * badgeProgress
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xD9141418))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = control.label,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "$percent%",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        Box(
            modifier = Modifier
                .align(if (isStart) Alignment.TopStart else Alignment.TopEnd)
                .width(48.dp)
                .height(LevelControlsContainerHeightDp),
        ) {
            // Morphing visual capsule: blooms smoothly downward from the circular button into a vertical pill slider.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = capsuleTopPadding)
                    .size(width = capsuleWidth, height = capsuleHeight)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                        translationY = overdragVisualPx
                        transformOrigin = TransformOrigin(0.5f, 0.16f)
                    }
                    .clip(capsuleShape)
                    .background(Color.Black.copy(alpha = backgroundAlpha))
                    .border(1.dp, Color.White.copy(alpha = borderAlpha), capsuleShape),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(iconSlotHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = levelControlIcon(control, displayedLevel, active = showExpandedChildren),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                val iconScale = if (activelyAdjusting) 1.06f else 1f
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                }
                if (showExpandedChildren) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 12.dp)
                            .testTag("${control.tag}_slider")
                            .semantics(mergeDescendants = true) {
                                contentDescription = control.label
                                progressBarRangeInfo = ProgressBarRangeInfo(displayedLevel, 0f..1f)
                                setProgress { target ->
                                    latestOnLevelChange(control, target.coerceIn(0f, 1f))
                                    true
                                }
                            }
                            .pointerInput(control, expanded) {
                                if (!expanded) return@pointerInput
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    trackDragging = true
                                    latestOnPressingChange(true)
                                    try {
                                        val initial = levelFromVerticalTrackPosition(down.position.y, size.height.toFloat())
                                        latestOnLevelChange(control, initial)
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                change.consume()
                                                break
                                            }
                                            change.consume()
                                            val next = levelFromVerticalTrackPosition(change.position.y, size.height.toFloat())
                                            latestOnLevelChange(control, next)
                                        }
                                    } finally {
                                        trackDragging = false
                                        latestOnPressingChange(false)
                                    }
                                }
                            },
                    ) {
                        val accent = Orange
                        val accentHighlight = Color(
                            red = (accent.red + (1f - accent.red) * 0.24f).coerceIn(0f, 1f),
                            green = (accent.green + (1f - accent.green) * 0.24f).coerceIn(0f, 1f),
                            blue = (accent.blue + (1f - accent.blue) * 0.24f).coerceIn(0f, 1f),
                            alpha = accent.alpha,
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = trackAlpha },
                        ) {
                            val barWidth = trackWidthDp.toPx().coerceAtMost(size.width * 0.56f)
                            val left = (size.width - barWidth) / 2f
                            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            val trackRect = RoundRect(
                                left = left,
                                top = 0f,
                                right = left + barWidth,
                                bottom = size.height,
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.22f),
                                topLeft = Offset(left, 0f),
                                size = Size(barWidth, size.height),
                                cornerRadius = radius,
                            )
                            val clamped = displayedLevel.coerceIn(0f, 1f)
                            if (clamped > 0.002f) {
                                val fillHeight = size.height * clamped
                                val fillTop = size.height - fillHeight
                                val trackPath = Path().apply { addRoundRect(trackRect) }
                                clipPath(trackPath) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(accentHighlight, accent),
                                            startY = fillTop,
                                            endY = size.height,
                                        ),
                                        topLeft = Offset(left, fillTop),
                                        size = Size(barWidth, fillHeight),
                                    )
                                    if (clamped in 0.04f..0.97f) {
                                        val capHeight = 2.5.dp.toPx()
                                        drawRoundRect(
                                            color = Color.White.copy(alpha = 0.92f),
                                            topLeft = Offset(left + 1.5.dp.toPx(), fillTop + 1.5.dp.toPx()),
                                            size = Size((barWidth - 3.dp.toPx()).coerceAtLeast(2f), capHeight),
                                            cornerRadius = CornerRadius(capHeight / 2f, capHeight / 2f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Stationary button hit & gesture target: stays locked at the resting icon spot (top = 6..54dp) so
            // local pointer coordinates never drift while the capsule animates open underneath it.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .size(48.dp)
                    .testTag(control.tag)
                    .semantics {
                        role = Role.Button
                        contentDescription = "${if (expanded) "关闭" else "调节"}${control.label}"
                        onClick {
                            latestOnToggle(control)
                            true
                        }
                    }
                    .pointerInput(control) {
                        val touchSlop = viewConfiguration.touchSlop
                        val dragSpanPx = LevelButtonDragSpanDp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            buttonPressed = true
                            latestOnPressingChange(true)
                            val wasOpenAtDown = latestExpanded
                            val startPos = down.position
                            var lastY = startPos.y
                            var holdActive = false
                            var didDrag = false
                            var currentLevel = latestLevel
                            var overdrag = 0f
                            var hitBoundHaptic = false

                            fun beginHold(anchorY: Float) {
                                if (holdActive) return
                                holdActive = true
                                lastY = anchorY
                                currentLevel = latestOnHoldStart(control)
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            }

                            try {
                                val phase1 = withTimeoutOrNull(LevelButtonHoldExpandDelayMillis) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: return@withTimeoutOrNull LevelButtonPhase1.CANCELLED
                                        if (!change.pressed) {
                                            val cancelled = change.isConsumed
                                            change.consume()
                                            return@withTimeoutOrNull if (cancelled) {
                                                LevelButtonPhase1.CANCELLED
                                            } else {
                                                LevelButtonPhase1.TAP
                                            }
                                        }
                                        val moved = (change.position - startPos).getDistance()
                                        if (moved >= touchSlop) {
                                            change.consume()
                                            val totalDy = change.position.y - startPos.y
                                            val effectiveDy = when {
                                                totalDy < -touchSlop -> totalDy + touchSlop
                                                totalDy > touchSlop -> totalDy - touchSlop
                                                else -> 0f
                                            }
                                            beginHold(change.position.y)
                                            didDrag = true
                                            if (effectiveDy != 0f) {
                                                val next = adjustedButtonDragLevel(currentLevel, effectiveDy, dragSpanPx)
                                                if (next != currentLevel) {
                                                    currentLevel = next
                                                    latestOnLevelChange(control, next)
                                                }
                                            }
                                            return@withTimeoutOrNull LevelButtonPhase1.DRAGGING
                                        }
                                        lastY = change.position.y
                                        change.consume()
                                    }
                                }

                                when (phase1) {
                                    LevelButtonPhase1.TAP -> {
                                        latestOnToggle(control)
                                        return@awaitEachGesture
                                    }
                                    LevelButtonPhase1.CANCELLED -> return@awaitEachGesture
                                    null -> beginHold(lastY)
                                    LevelButtonPhase1.DRAGGING -> Unit
                                }

                                val holdAnchorY = lastY
                                val holdDragSlop = touchSlop * 0.5f
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val deltaY = if (!didDrag) {
                                        val fromAnchor = change.position.y - holdAnchorY
                                        if (abs(fromAnchor) >= holdDragSlop) {
                                            didDrag = true
                                            when {
                                                fromAnchor < -holdDragSlop -> fromAnchor + holdDragSlop
                                                fromAnchor > holdDragSlop -> fromAnchor - holdDragSlop
                                                else -> 0f
                                            }
                                        } else {
                                            0f
                                        }
                                    } else {
                                        change.position.y - lastY
                                    }
                                    if (didDrag && deltaY != 0f) {
                                        lastY = change.position.y
                                        val next = adjustedButtonDragLevel(currentLevel, deltaY, dragSpanPx)
                                        val pushingTop = next >= 1f && deltaY < 0f
                                        val pushingBottom = next <= 0f && deltaY > 0f
                                        if (pushingTop || pushingBottom) {
                                            overdrag += deltaY
                                            rawOverdragPx = overdrag
                                            if (!hitBoundHaptic) {
                                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                hitBoundHaptic = true
                                            }
                                        } else {
                                            if (overdrag != 0f) {
                                                overdrag = 0f
                                                rawOverdragPx = 0f
                                            }
                                            hitBoundHaptic = false
                                        }
                                        if (next != currentLevel) {
                                            currentLevel = next
                                            latestOnLevelChange(control, next)
                                        }
                                    } else if (didDrag) {
                                        lastY = change.position.y
                                    }
                                    change.consume()
                                }
                            } finally {
                                buttonPressed = false
                                rawOverdragPx = 0f
                                latestOnPressingChange(false)
                                if (holdActive) {
                                    latestOnHoldEnd(control, didDrag, wasOpenAtDown)
                                }
                            }
                        }
                    },
            )
        }
    }
}
