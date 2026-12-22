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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Configurable action for a vertical swipe in a landscape full-screen region. */
enum class LandscapeVerticalGesture(val key: String, val label: String) {
    BRIGHTNESS("brightness", "调节亮度"),
    VOLUME("volume", "调节音量"),
    SWITCH_EPISODE("switch_episode", "切换剧集"),
    NONE("none", "关闭");

    companion object {
        fun fromKey(key: String?, default: LandscapeVerticalGesture): LandscapeVerticalGesture =
            entries.firstOrNull { it.key == key } ?: default
    }
}

/** Configurable action for direct horizontal swipe (without holding first) during landscape full-screen playback. */
enum class LandscapeHorizontalGesture(val key: String, val label: String) {
    SEEK("seek", "调节进度"),
    NONE("none", "关闭");

    companion object {
        fun fromKey(key: String?, default: LandscapeHorizontalGesture): LandscapeHorizontalGesture =
            entries.firstOrNull { it.key == key } ?: default
    }
}

@Stable
internal class PlayerBrightnessController(
    private val context: Context,
    private val windowProvider: () -> android.view.Window?,
) {
    private var currentLevel: Float? = null

    fun readLevel(): Float {
        currentLevel?.let { return it }
        val windowBrightness = windowProvider()?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val initial = if (windowBrightness in 0f..1f) {
            windowBrightness
        } else {
            val raw = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            }.getOrDefault(128)
            // 系统亮度上限没有稳定的公开读取接口（多数机型 255，个别更高），
            // 这里用「255 与实际读数的较大者」做归一化分母：既不会出现 0 分母，也不会把高上限机型的亮度截顶。
            val maxSetting = maxOf(255, raw)
            normalizeSystemBrightness(raw, maxSetting)
        }
        currentLevel = initial
        return initial
    }

    fun applyLevel(level: Float): Float {
        val clamped = level.coerceIn(0f, 1f)
        currentLevel = clamped
        val window = windowProvider() ?: return clamped
        val attrs = window.attributes
        val target = windowBrightnessFromLevel(clamped)
        if (attrs.screenBrightness != target) {
            attrs.screenBrightness = target
            window.attributes = attrs
        }
        return clamped
    }
}

@Composable
internal fun rememberPlayerBrightnessController(active: Boolean): PlayerBrightnessController {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val controller = remember(context, activity) { PlayerBrightnessController(context) { activity?.window } }
    // Restore the window's original brightness when leaving the player so browsing screens follow system brightness.
    DisposableEffect(activity, active) {
        if (!active || activity == null) return@DisposableEffect onDispose { }
        val original = activity.window.attributes.screenBrightness
        onDispose {
            val attrs = activity.window.attributes
            if (attrs.screenBrightness != original) {
                attrs.screenBrightness = original
                activity.window.attributes = attrs
            }
        }
    }
    return controller
}

@Stable
internal class PlayerVolumeController(context: Context) {
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var lastAppliedStep = -1

    fun readLevel(): Float {
        val manager = audio ?: return 0f
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0f
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        lastAppliedStep = current
        return (current.toFloat() / max).coerceIn(0f, 1f)
    }

    fun applyLevel(level: Float): Float {
        val clamped = level.coerceIn(0f, 1f)
        val manager = audio ?: return clamped
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0f
        val step = volumeStepFromLevel(clamped, max)
        if (step != lastAppliedStep) {
            lastAppliedStep = step
            runCatching { manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
        }
        return clamped
    }
}

@Composable
internal fun rememberPlayerVolumeController(): PlayerVolumeController {
    val context = LocalContext.current
    return remember(context) { PlayerVolumeController(context) }
}

/**
 * Maps an incremental vertical finger movement [deltaY] (negative = upward) while holding a level button
 * into the next clamped level in [0, 1], eliminating dead zones when reversing direction at 0% or 100%.
 */

/** Center overlay shown while dragging brightness or volume in landscape playback. */
@Composable
internal fun PlayerGestureHud(
    kind: LandscapeGestureKind,
    level: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = level.coerceIn(0f, 1f)
    val percent = (clamped * 100f).roundToInt()
    val icon = when (kind) {
        LandscapeGestureKind.BRIGHTNESS -> AppIcons.Brightness
        LandscapeGestureKind.VOLUME -> when {
            percent == 0 -> AppIcons.VolumeOff
            percent < 50 -> AppIcons.VolumeDown
            else -> AppIcons.VolumeUp
        }
        LandscapeGestureKind.HORIZONTAL_SEEK, LandscapeGestureKind.SWITCH_EPISODE -> return
    }
    val label = if (kind == LandscapeGestureKind.BRIGHTNESS) "亮度" else "音量"
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("player_gesture_hud")
            .semantics { contentDescription = "$label $percent%" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 13.sp,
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
        val accent = Orange
        Canvas(Modifier.width(126.dp).height(4.dp)) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.24f), cornerRadius = radius)
            if (clamped > 0f) {
                drawRoundRect(
                    color = accent,
                    size = Size(size.width * clamped, size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

/** Live system clock + battery badge for the landscape full-screen player top bar (where system bars are hidden). */
@Composable
internal fun PlayerSystemStatusIndicator(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var batteryPercent by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        fun updateBattery(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            batteryPercentFromIntent(level, scale)?.let { batteryPercent = it }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            charging = isBatteryChargingStatus(status)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                        nowMillis = System.currentTimeMillis()
                    }
                    Intent.ACTION_BATTERY_CHANGED -> updateBattery(intent)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        nowMillis = System.currentTimeMillis()
        val sticky = runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.getOrNull()
        updateBattery(sticky)
        if (batteryPercent < 0) {
            val fallback = runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            updateBattery(fallback)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val clockText = remember(nowMillis) { formatPlayerClock(nowMillis) }
    val statusDescription = buildString {
        append("当前时间 ")
        append(clockText)
        if (batteryPercent >= 0) {
            append("，电量 ")
            append(batteryPercent)
            append('%')
            if (charging) append("，充电中")
        }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
            .testTag("player_system_status")
            .semantics(mergeDescendants = true) { contentDescription = statusDescription },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(
            text = clockText,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.testTag("player_clock"),
        )
        if (batteryPercent >= 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.testTag("player_battery"),
            ) {
                PlayerBatteryGlyph(percent = batteryPercent, charging = charging)
                Text(
                    text = "$batteryPercent%",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun PlayerBatteryGlyph(percent: Int, charging: Boolean) {
    val fillColor = when {
        charging -> Color(0xFF4ADE80)
        percent <= 20 -> Color(0xFFFF6B57)
        else -> Color.White.copy(alpha = 0.92f)
    }
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 20.dp, height = 11.dp)) {
            val stroke = 1.2.dp.toPx()
            val capW = 1.6.dp.toPx()
            val capGap = 1.dp.toPx()
            val bodyW = size.width - capW - capGap
            val bodyRadius = 2.4.dp.toPx()
            drawRoundRect(
                color = Color.White.copy(alpha = 0.78f),
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(bodyW - stroke, size.height - stroke),
                cornerRadius = CornerRadius(bodyRadius),
                style = Stroke(width = stroke),
            )
            val capH = size.height * 0.42f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.78f),
                topLeft = Offset(bodyW + capGap, (size.height - capH) / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f),
            )
            val pad = stroke + 1.dp.toPx()
            val innerW = (bodyW - pad * 2f).coerceAtLeast(0f)
            val innerH = (size.height - pad * 2f).coerceAtLeast(0f)
            val fraction = (percent / 100f).coerceIn(0f, 1f)
            if (innerW > 0f && innerH > 0f && fraction > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(pad, pad),
                    size = Size((innerW * fraction).coerceAtLeast(1.5.dp.toPx().coerceAtMost(innerW)), innerH),
                    cornerRadius = CornerRadius(1.2.dp.toPx()),
                )
            }
        }
        if (charging) {
            Icon(
                imageVector = AppIcons.Bolt,
                contentDescription = null,
                tint = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier.padding(end = 2.dp).size(9.dp),
            )
        }
    }
}
