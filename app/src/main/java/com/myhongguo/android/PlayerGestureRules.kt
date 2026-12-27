// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.os.BatteryManager
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Persisted landscape full-screen gesture assignments; portrait keeps vertical episode paging untouched. */
data class PlayerGestureSettings(
    val leftVertical: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
    val rightVertical: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
    val horizontal: LandscapeHorizontalGesture = LandscapeHorizontalGesture.SEEK,
    val middleVertical: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
) {
    val hasAnyEnabled: Boolean
        get() = leftVertical != LandscapeVerticalGesture.NONE ||
            middleVertical != LandscapeVerticalGesture.NONE ||
            rightVertical != LandscapeVerticalGesture.NONE ||
            horizontal != LandscapeHorizontalGesture.NONE

    companion object {
        internal const val PREF_LEFT_VERTICAL = "player_gesture_left_vertical"
        internal const val PREF_MIDDLE_VERTICAL = "player_gesture_middle_vertical"
        internal const val PREF_RIGHT_VERTICAL = "player_gesture_right_vertical"
        internal const val PREF_HORIZONTAL = "player_gesture_horizontal"

        internal fun fromStored(left: String?, right: String?, horizontal: String?, middle: String?): PlayerGestureSettings {
            val defaults = PlayerGestureSettings()
            val disabled = LandscapeVerticalGesture.NONE
            val middleDefault = if (left == disabled.key && right == disabled.key) disabled else defaults.middleVertical
            return PlayerGestureSettings(
                leftVertical = LandscapeVerticalGesture.fromKey(left, defaults.leftVertical),
                rightVertical = LandscapeVerticalGesture.fromKey(right, defaults.rightVertical),
                horizontal = LandscapeHorizontalGesture.fromKey(horizontal, defaults.horizontal),
                middleVertical = LandscapeVerticalGesture.fromKey(middle, middleDefault),
            )
        }
    }
}

/** Active landscape drag gesture kind once direction is locked. */
internal enum class LandscapeGestureKind { BRIGHTNESS, VOLUME, SWITCH_EPISODE, HORIZONTAL_SEEK }

/** Lifecycle phases for a vertical landscape gesture (brightness or volume). */
internal enum class LandscapeDragPhase { START, MOVE, END, CANCEL }

/**
 * A landscape drag may start only away from all four system gesture bands so pulling the notification shade,
 * swiping the home indicator or triggering edge back never adjusts brightness, volume or seek progress.
 */
internal fun landscapeGestureMayStart(
    downX: Float,
    downY: Float,
    width: Float,
    height: Float,
    leftEdge: Float,
    rightEdge: Float,
    topEdge: Float,
    bottomEdge: Float,
): Boolean = width > 0f && height > 0f &&
    downX >= leftEdge && downX <= width - rightEdge &&
    downY >= topEdge && downY <= height - bottomEdge

/**
 * Chooses the action from the dominant axis and the third of the screen where the drag started.
 * Horizontal drags use their own setting across all three regions.
 */
internal fun resolveLandscapeGestureKind(
    downX: Float,
    width: Float,
    dx: Float,
    dy: Float,
    settings: PlayerGestureSettings,
): LandscapeGestureKind? {
    if (width <= 0f) return null
    return if (abs(dy) >= abs(dx)) {
        val third = width / 3f
        val action = when {
            downX < third -> settings.leftVertical
            downX < third * 2f -> settings.middleVertical
            else -> settings.rightVertical
        }
        when (action) {
            LandscapeVerticalGesture.BRIGHTNESS -> LandscapeGestureKind.BRIGHTNESS
            LandscapeVerticalGesture.VOLUME -> LandscapeGestureKind.VOLUME
            LandscapeVerticalGesture.SWITCH_EPISODE -> LandscapeGestureKind.SWITCH_EPISODE
            LandscapeVerticalGesture.NONE -> null
        }
    } else {
        when (settings.horizontal) {
            LandscapeHorizontalGesture.SEEK -> LandscapeGestureKind.HORIZONTAL_SEEK
            LandscapeHorizontalGesture.NONE -> null
        }
    }
}

/** Match iOS: project the swipe 180 ms ahead and require 30% of the screen height. */
internal fun landscapeEpisodeDirection(translation: Float, velocity: Float, height: Float): Int {
    if (height <= 0f) return 0
    val projected = translation + velocity * 0.18f
    val threshold = height * 3f / 10f
    return when {
        projected <= -threshold -> 1
        projected >= threshold -> -1
        else -> 0
    }
}

/**
 * Maps a vertical drag distance [totalDy] (negative = upward) from [startLevel] into [0, 1].
 * Full 0% -> 100% travel spans 65% of the container height, capped at [maxSpanPx] so tablets stay responsive.
 */
internal fun adjustedVerticalGestureLevel(
    startLevel: Float,
    totalDy: Float,
    containerHeight: Float,
    maxSpanPx: Float,
): Float {
    val span = minOf(containerHeight * 0.65f, maxSpanPx).coerceAtLeast(1f)
    return (startLevel.coerceIn(0f, 1f) - totalDy / span).coerceIn(0f, 1f)
}

/** Normalizes Android's system brightness integer against device-specific max ranges (255, 1023, 2047, 4095, etc.). */
internal fun normalizeSystemBrightness(raw: Int, maxSetting: Int): Float {
    val safeRaw = raw.coerceAtLeast(0)
    val max = when {
        maxSetting > 0 && safeRaw <= maxSetting -> maxSetting
        safeRaw <= 255 -> 255
        safeRaw <= 1023 -> 1023
        safeRaw <= 2047 -> 2047
        safeRaw <= 4095 -> 4095
        else -> safeRaw
    }.coerceAtLeast(1)
    return (safeRaw.toFloat() / max).coerceIn(0f, 1f)
}

/** Never sets WindowManager screenBrightness to 0.0f (some OEMs blank the panel); keeps minimum visible backlight. */
internal fun windowBrightnessFromLevel(level: Float): Float = level.coerceIn(0.01f, 1f)

/** Converts a normalized 0..1 level into a discrete AudioManager stream step. */
internal fun volumeStepFromLevel(level: Float, maxStep: Int): Int {
    if (maxStep <= 0) return 0
    return (level.coerceIn(0f, 1f) * maxStep).roundToInt().coerceIn(0, maxStep)
}

internal fun formatPlayerClock(timeMillis: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat("HH:mm", locale).format(Date(timeMillis))

internal fun batteryPercentFromIntent(level: Int, scale: Int): Int? {
    if (level < 0 || scale <= 0) return null
    return ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
}

internal fun isBatteryChargingStatus(status: Int): Boolean =
    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

internal fun adjustedButtonDragLevel(currentLevel: Float, deltaY: Float, spanPx: Float): Float {
    val safeSpan = spanPx.coerceAtLeast(1f)
    return (currentLevel.coerceIn(0f, 1f) - deltaY / safeSpan).coerceIn(0f, 1f)
}

/** Maps a touch Y coordinate inside an open vertical slider track (top = 100%, bottom = 0%) into [0, 1]. */
internal fun levelFromVerticalTrackPosition(touchY: Float, trackHeightPx: Float): Float {
    if (trackHeightPx <= 0f) return 0f
    return (1f - touchY / trackHeightPx).coerceIn(0f, 1f)
}

/** Soft asymptotic rubber-band offset when dragging past 0% or 100%. */
internal fun dampedOverdragOffsetPx(overdragPx: Float, maxVisualPx: Float): Float {
    if (overdragPx == 0f || maxVisualPx <= 0f) return 0f
    val magnitude = abs(overdragPx)
    return sign(overdragPx) * maxVisualPx * (1f - 1f / (1f + magnitude / (maxVisualPx * 4f)))
}

internal fun levelControlIcon(control: PlayerLevelControl, level: Float, active: Boolean): ImageVector =
    when (control) {
        PlayerLevelControl.BRIGHTNESS -> AppIcons.Brightness
        PlayerLevelControl.VOLUME -> if (!active) {
            AppIcons.VolumeUp
        } else {
            val percent = (level.coerceIn(0f, 1f) * 100f).roundToInt()
            when {
                percent == 0 -> AppIcons.VolumeOff
                percent < 50 -> AppIcons.VolumeDown
                else -> AppIcons.VolumeUp
            }
        }
    }

internal enum class PlayerLevelControl(val label: String, val tag: String) {
    BRIGHTNESS("亮度", "player_brightness"),
    VOLUME("音量", "player_volume"),
}
