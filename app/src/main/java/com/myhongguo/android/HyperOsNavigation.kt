package com.myhongguo.android

import android.annotation.SuppressLint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Detects Xiaomi HyperOS (澎湃OS) on Xiaomi / Redmi / POCO devices; used for the default 底栏样式. MIUI and other vendors return false. */
internal object SystemRom {
    /** Present only on HyperOS builds (e.g. "1", "2", "4"); MIUI uses ro.miui.ui.version.* instead. */
    private const val HYPER_OS_VERSION_CODE = "ro.mi.os.version.code"

    val isHyperOs: Boolean by lazy { isHyperOs(::systemProperty) }

    internal fun isHyperOs(read: (String) -> String?): Boolean = !read(HYPER_OS_VERSION_CODE).isNullOrBlank()

    @SuppressLint("PrivateApi")
    private fun systemProperty(key: String): String? = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as? String
    } catch (_: Throwable) {
        runCatching {
            ProcessBuilder("getprop", key).redirectErrorStream(true).start()
                .inputStream.bufferedReader().use { it.readLine() }
        }.getOrNull()
    }
}

/**
 * iOS 26 Liquid Glass floating tab bar with authentic Z-ordering:
 * 1. Outer crystal glass shell: soft 6.5dp blurred backdrop with narrow 9.5dp curved-bezel refraction and
 *    a razor-thin 0.8dp diagonal specular rim (plus a clean nested platter at rest).
 * 2. Floating crystal droplet lens (BELOW the icons & labels, ABOVE the outer shell): swells ~4.5dp beyond
 *    the capsule edges on long-press, drag, or tap-glide, refracting the sharp unblurred background and outer
 *    capsule rim with subtle prismatic dispersion and crisp Fresnel rim highlights—never obscuring or ghosting tabs.
 * 3. Topmost crisp tab icons & labels: always razor sharp, gently lifted & tinted as the droplet glides beneath.
 */
@Composable
internal fun LiquidGlassNavigationBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    tabs: List<AppNavTab>,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    overVideo: Boolean = false,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val palette = LocalHongguoPalette.current
    val scope = rememberCoroutineScope()
    val selectedIndex = tabs.indexOfFirst { it.tab == selected }.coerceAtLeast(0)
    val isDark = palette.isDark

    val activeColor = AccentInk
    val idleColor = if (isDark) Color.White.copy(alpha = 0.86f) else Color(0xFF1C1C1E).copy(alpha = 0.82f)

    var longPressHeld by remember(vertical) { mutableStateOf(false) }
    var dragging by remember(vertical) { mutableStateOf(false) }
    var dragPos by remember(vertical) { mutableFloatStateOf(selectedIndex.toFloat()) }
    var hovered by remember(vertical) { mutableIntStateOf(selectedIndex) }
    val follow = remember(vertical) { Animatable(selectedIndex.toFloat()) }
    val followSpring = spring<Float>(dampingRatio = .78f, stiffness = 1350f)
    val settle = remember(vertical) { Animatable(selectedIndex.toFloat()) }
    val tapPulse = remember(vertical) { Animatable(0f) }

    val lensActive = dragging || longPressHeld
    val heldLevel = animateFloatAsState(
        targetValue = if (lensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = .58f, stiffness = 420f),
        label = "ios_lens_swell",
    )

    val targetOverdrag = if (dragging) {
        when {
            dragPos < 0f -> dragPos
            dragPos > tabs.lastIndex.toFloat() -> dragPos - tabs.lastIndex.toFloat()
            else -> 0f
        }
    } else 0f
    val overdrag = animateFloatAsState(
        targetValue = targetOverdrag,
        animationSpec = spring(dampingRatio = .52f, stiffness = 480f),
        label = "ios_capsule_rubberband",
    )

    var lastAnimatedIndex by remember(vertical) { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex, vertical) {
        if (!dragging && !longPressHeld) {
            val moved = lastAnimatedIndex != selectedIndex
            lastAnimatedIndex = selectedIndex
            hovered = selectedIndex
            if (moved) {
                launch {
                    tapPulse.snapTo(0.86f)
                    tapPulse.animateTo(0f, spring(dampingRatio = .70f, stiffness = 260f))
                }
            }
            settle.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = .62f, stiffness = 360f),
            )
        } else {
            lastAnimatedIndex = selectedIndex
        }
    }

    val lensPosition = remember(follow, settle) { { if (dragging || longPressHeld) follow.value else settle.value } }
    val lensVelocity = remember(follow, settle) { { if (dragging || longPressHeld) follow.velocity else settle.velocity } }
    val lensPress = remember(heldLevel, tapPulse) { { maxOf(heldLevel.value, tapPulse.value) } }

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val selectTab = remember {
        { index: Int ->
            keyboard?.hide()
            focus.clearFocus()
            currentOnSelect(currentTabs[index].tab)
        }
    }

    var capsuleOrigin by remember { mutableStateOf(Offset.Zero) }
    val base = Canvas

    val container = if (vertical) modifier else modifier.fillMaxWidth()
        .padding(WindowInsets.navigationBars.asPaddingValues())
        .padding(start = CapsuleSideMargin, end = CapsuleSideMargin, bottom = CapsuleGap)
    val capsule = if (vertical) Modifier.fillMaxSize()
        else Modifier.widthIn(max = CapsuleMaxWidth).fillMaxWidth().height(CapsuleHeight)

    Box(container.semantics { testTagsAsResourceId = true }, contentAlignment = Alignment.BottomCenter) {
        Box(
            capsule
                .graphicsLayer {
                    val p = heldLevel.value
                    val pull = overdrag.value
                    val absPull = abs(pull).coerceIn(0f, 0.45f)
                    val pullShift = sign(pull) * (absPull * 18.dp.toPx())
                    val alongScale = 1f + 0.015f * p + 0.045f * absPull
                    val crossScale = 1f + 0.020f * p - 0.030f * absPull
                    scaleX = if (vertical) crossScale else alongScale
                    scaleY = if (vertical) alongScale else crossScale
                    translationX = if (vertical) 0f else pullShift
                    translationY = if (vertical) pullShift else 0f
                }
                .onGloballyPositioned { capsuleOrigin = it.positionInRoot() }
                // Non-consuming long-press observer: holding >130ms lifts the crystal droplet immediately.
                .pointerInput(tabs.size, vertical) {
                    val count = tabs.size
                    fun posFor(offset: Offset): Float {
                        val extent = (if (vertical) size.height else size.width) / count.toFloat()
                        val along = if (vertical) offset.y else offset.x
                        return (along / extent - 0.5f).coerceIn(0f, count - 1f)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val holdJob: Job = scope.launch {
                            delay(130L)
                            if (!dragging) {
                                val targetPos = posFor(down.position)
                                val from = settle.value
                                dragPos = targetPos
                                hovered = targetPos.roundToInt().coerceIn(0, count - 1)
                                longPressHeld = true
                                follow.snapTo(from)
                                follow.animateTo(targetPos, followSpring)
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.none { it.pressed }) break
                            }
                        } finally {
                            holdJob.cancel()
                            if (longPressHeld && !dragging) {
                                val target = hovered.coerceIn(0, count - 1)
                                scope.launch {
                                    settle.snapTo(follow.value)
                                    longPressHeld = false
                                    settle.animateTo(
                                        targetValue = target.toFloat(),
                                        animationSpec = spring(dampingRatio = .56f, stiffness = 360f),
                                    )
                                }
                                if (target != currentSelectedIndex) selectTab(target)
                            } else {
                                longPressHeld = false
                            }
                        }
                    }
                }
                .pointerInput(tabs.size, vertical) {
                    val velocity = VelocityTracker()
                    val count = tabs.size
                    fun itemExtent() = (if (vertical) size.height else size.width) / count.toFloat()
                    fun finish() {
                        val speed = velocity.calculateVelocity()
                        val tabsPerSecond = (if (vertical) speed.y else speed.x) / itemExtent()
                        val projected = dragPos + (tabsPerSecond * .10f).coerceIn(-.55f, .55f)
                        val target = projected.roundToInt().coerceIn(0, count - 1)
                        scope.launch {
                            settle.snapTo(follow.value)
                            dragging = false
                            longPressHeld = false
                            hovered = target
                            settle.animateTo(
                                targetValue = target.toFloat(),
                                animationSpec = spring(dampingRatio = .54f, stiffness = 340f),
                                initialVelocity = tabsPerSecond.coerceIn(-12f, 12f),
                            )
                        }
                        if (target != currentSelectedIndex) selectTab(target)
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                    fun start(position: Offset) {
                        velocity.resetTracking()
                        val along = if (vertical) position.y else position.x
                        val alreadyHeld = longPressHeld
                        dragPos = (along / itemExtent() - .5f).coerceIn(0f, count - 1f)
                        hovered = dragPos.roundToInt()
                        val from = if (alreadyHeld) follow.value else settle.value
                        dragging = true
                        scope.launch { follow.snapTo(from); follow.animateTo(dragPos, followSpring) }
                        if (!alreadyHeld) {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                    }
                    fun drag(change: PointerInputChange, amount: Float) {
                        change.consume()
                        velocity.addPosition(change.uptimeMillis, change.position)
                        val raw = dragPos + amount / itemExtent()
                        val damped = when {
                            raw < 0f && amount < 0f -> dragPos + (amount / itemExtent()) * 0.36f
                            raw > count - 1f && amount > 0f -> dragPos + (amount / itemExtent()) * 0.36f
                            else -> raw
                        }
                        dragPos = damped.coerceIn(-.32f, count - 1 + .32f)
                        scope.launch { follow.animateTo(dragPos, followSpring) }
                        val now = dragPos.roundToInt().coerceIn(0, count - 1)
                        val clamped = dragPos.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                        if (now != hovered && abs(clamped - now) <= 0.36f) {
                            hovered = now
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                    fun cancel() {
                        dragging = false
                        longPressHeld = false
                        hovered = currentSelectedIndex
                    }
                    if (vertical) detectVerticalDragGestures(::start, ::finish, ::cancel, ::drag)
                    else detectHorizontalDragGestures(::start, ::finish, ::cancel, ::drag)
                },
        ) {
            // Layer 1 (Bottom): Outer frosted liquid glass shell + clean resting selection platter.
            IosGlassShell(
                backdrop = backdrop,
                capsuleOrigin = { capsuleOrigin },
                tabCount = tabs.size,
                lensPosition = lensPosition,
                lensVelocity = lensVelocity,
                press = lensPress,
                isDark = isDark,
                baseColor = base,
                vertical = vertical,
                overVideo = overVideo,
            )

            // Layer 2 (Middle — UNDER tabs, OVER outer shell): Unclipped, single-pass crystal droplet lens.
            // Zero-cost at rest; when held/dragged, refracts the crisp unblurred page backdrop + outer capsule
            // rim hairline with clear water-drop magnification & chromatic dispersion.
            IosCrystalDropletLayer(
                backdrop = backdrop,
                capsuleOrigin = { capsuleOrigin },
                tabCount = tabs.size,
                lensPosition = lensPosition,
                lensVelocity = lensVelocity,
                press = lensPress,
                isDark = isDark,
                baseColor = base,
                vertical = vertical,
                overVideo = overVideo,
            )

            // Layer 3 (Top): Always razor-sharp tab icons & labels, with per-pixel active tint masked to the droplet.
            IosGlassTabRow(
                tabs = tabs,
                selectedIndex = selectedIndex,
                activeColor = activeColor,
                idleColor = idleColor,
                lensPosition = lensPosition,
                lensVelocity = lensVelocity,
                press = lensPress,
                onSelectIndex = selectTab,
                vertical = vertical,
            )
        }
    }
}
