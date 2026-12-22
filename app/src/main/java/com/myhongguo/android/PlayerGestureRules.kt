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


