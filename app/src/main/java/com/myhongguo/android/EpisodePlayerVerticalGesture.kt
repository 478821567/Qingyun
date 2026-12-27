package com.myhongguo.android

import androidx.compose.runtime.MutableState

/**
 * 横屏上下滑动调节亮度/音量的手势处理。
 *
 * @return 接收手势事件并返回是否已被消费的回调。
 */
internal fun rememberLandscapeVerticalDrag(
    landscape: Boolean,
    touchLocked: Boolean,
    sheetOpen: Boolean,
    inPip: Boolean,
    seeking: Boolean,
    doubleSpeedHeld: Boolean,
    pagerHeightPx: Int,
    maxSpanPx: Float,
    brightnessController: PlayerBrightnessController,
    volumeController: PlayerVolumeController,
    verticalGestureActive: MutableState<Boolean>,
    verticalGestureStart: MutableState<Float>,
    gestureHud: MutableState<Pair<LandscapeGestureKind, Float>?>,
    gestureHudToken: MutableState<Int>,
): (LandscapeGestureKind, LandscapeDragPhase, Float) -> Boolean = vertical@{ kind, phase, totalDy ->
    if (!landscape || touchLocked || sheetOpen || inPip) return@vertical false
    when (phase) {
        LandscapeDragPhase.START -> {
            if (seeking || doubleSpeedHeld) return@vertical false
            val start = when (kind) {
                LandscapeGestureKind.BRIGHTNESS -> brightnessController.readLevel()
                LandscapeGestureKind.VOLUME -> volumeController.readLevel()
                LandscapeGestureKind.HORIZONTAL_SEEK, LandscapeGestureKind.SWITCH_EPISODE -> return@vertical false
            }
            verticalGestureStart.value = start
            verticalGestureActive.value = true
            gestureHud.value = kind to start
            true
        }
        LandscapeDragPhase.MOVE -> {
            if (!verticalGestureActive.value) return@vertical false
            val next = adjustedVerticalGestureLevel(
                startLevel = verticalGestureStart.value,
                totalDy = totalDy,
                containerHeight = pagerHeightPx.coerceAtLeast(1).toFloat(),
                maxSpanPx = maxSpanPx,
            )
            val applied = when (kind) {
                LandscapeGestureKind.BRIGHTNESS -> brightnessController.applyLevel(next)
                LandscapeGestureKind.VOLUME -> volumeController.applyLevel(next)
                LandscapeGestureKind.HORIZONTAL_SEEK, LandscapeGestureKind.SWITCH_EPISODE -> return@vertical false
            }
            gestureHud.value = kind to applied
            true
        }
        LandscapeDragPhase.END, LandscapeDragPhase.CANCEL -> {
            verticalGestureActive.value = false
            gestureHudToken.value += 1
            true
        }
    }
}
