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


/**
 * Extra bottom space a page must leave so its last item can scroll clear of the floating capsule.
 * Zero wherever the classic bar is used, because there the page already ends above the bar.
 */
internal val LocalNavClearance = compositionLocalOf { 0.dp }

/** [PaddingValues] with [LocalNavClearance] added to the bottom. */
@Composable
internal fun PaddingValues.plusNavClearance(): PaddingValues {
    val clearance = LocalNavClearance.current
    if (clearance == 0.dp) return this
    val direction = LocalLayoutDirection.current
    return PaddingValues(start = calculateStartPadding(direction), top = calculateTopPadding(),
        end = calculateEndPadding(direction), bottom = calculateBottomPadding() + clearance)
}

// iOS 26 compact floating tab capsule proportions.
internal val CapsuleHeight = 58.dp
internal val CapsuleGap = 6.dp
internal val CapsuleSideMargin = 22.dp
internal val CapsuleMaxWidth = 388.dp
internal val CapsuleShape = RoundedCornerShape(50)
internal val GlassBlurDp = 6.5.dp
internal val GlassBevelDp = 9.5.dp
internal val GlassRefractionDp = 15.dp

/** Space the capsule occupies above the bottom edge, including the system navigation bar. */
@Composable
internal fun floatingNavClearance(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CapsuleGap + CapsuleHeight + 12.dp

/**
 * Offscreen sampling scale for the backdrop buffer (~240 dpi effective), keeping blur + AGSL
 * cost flat across 1080p/1.5K/2K screens while staying crisp under optical blur.
 */
internal fun glassBackdropScale(density: Float): Float =
    if (density <= 0f) 0.5f else (1.5f / density).coerceIn(0.45f, 0.75f)

/**
 * Shared zero-allocation bounds holder for the active selection pill / swelling crystal droplet.
 * Used identically by the optical droplet shader AND the per-pixel tab color clip mask so active tinting
 * stays locked pixel-for-pixel to the droplet's exact physical position (matching native iOS 26 Liquid Glass).
 */
internal class DropletBounds {
    var left: Float = 0f; private set
    var top: Float = 0f; private set
    var width: Float = 0f; private set
    var height: Float = 0f; private set
    var radius: Float = 0f; private set
    var liquid: Float = 0f; private set

    fun update(
        barWidth: Float,
        barHeight: Float,
        tabCount: Int,
        position: Float,
        velocity: Float,
        press: Float,
        density: Float,
        vertical: Boolean,
    ) {
        val rawPress = press.coerceIn(0f, 1f)
        val speed = abs(velocity)
        liquid = maxOf(rawPress, (speed * 0.085f).coerceIn(0f, 0.88f))

        val trackLength = if (vertical) barHeight else barWidth
        val trackWidth = if (vertical) barWidth else barHeight
        val itemLength = trackLength / tabCount.coerceAtLeast(1)
        val stretch = (speed * 0.018f).coerceIn(0f, 0.26f)
        val inset = 4f * density
        val baseLength = (itemLength - inset * 2f).coerceAtLeast(24f)
        val baseBreadth = (trackWidth - inset * 2f).coerceAtLeast(24f)

        // Continuously grows from the exact resting platter at liquid=0 to a ~4.5dp overhanging water drop at liquid=1.
        val alongGrow = 6f * density * liquid + itemLength * 0.22f * stretch
        val crossGrow = 5.0f * density * liquid - 3.2f * density * stretch
        val length = (baseLength + alongGrow).coerceAtMost(trackLength + 8f * density)
        val breadth = (baseBreadth + crossGrow * 2f).coerceIn(baseBreadth * 0.88f, trackWidth + 10f * density)

        val centerAlong = (position + 0.5f) * itemLength
        val endMargin = inset * (1f - liquid) - 3f * density * liquid
        val minAlong = endMargin
        val maxAlong = trackLength - length - endMargin
        val along = (centerAlong - length * 0.5f).coerceIn(minAlong, maxAlong.coerceAtLeast(minAlong))
        val across = (trackWidth - breadth) * 0.5f

        left = if (vertical) across else along
        top = if (vertical) along else across
        width = if (vertical) breadth else length
        height = if (vertical) length else breadth
        radius = minOf(width, height) * 0.5f
    }

    fun writeTo(path: Path) {
        path.rewind()
        if (width > 0f && height > 0f) {
            path.addRoundRect(
                RoundRect(
                    left = left,
                    top = top,
                    right = left + width,
                    bottom = top + height,
                    cornerRadius = CornerRadius(radius, radius),
                ),
            )
        }
    }
}

/** Reusable mutable holder for the moving selection droplet so drawing allocates zero objects per frame. */
internal class LensScratch {
    var left: Float = 0f; private set
    var top: Float = 0f; private set
    var width: Float = 0f; private set
    var height: Float = 0f; private set
    var liquid: Float = 0f; private set

    fun update(
        barWidth: Float,
        barHeight: Float,
        tabCount: Int,
        position: Float,
        velocity: Float,
        press: Float,
        insetX: Float,
        insetY: Float,
        crossGrowth: Float,
        vertical: Boolean = false,
    ) {
        val trackLength = if (vertical) barHeight else barWidth
        val trackWidth = if (vertical) barWidth else barHeight
        val alongInset = if (vertical) insetY else insetX
        val crossInset = if (vertical) insetX else insetY
        val itemLength = trackLength / tabCount.coerceAtLeast(1)
        val clampedPress = press.coerceIn(0f, 1f)
        val speed = abs(velocity)
        // Stretch along the gesture and compress across it, preserving fluid volume.
        val stretch = (speed * 0.015f).coerceIn(0f, 0.26f)
        val glideGlow = (speed * 0.095f).coerceIn(0f, 0.90f)
        liquid = maxOf(clampedPress, glideGlow)
        val endMargin = minOf(alongInset * (1f - 0.55f * clampedPress), trackLength * 0.5f)
        val baseLength = (itemLength - alongInset * 2f).coerceAtLeast(0f)
        val length = (baseLength + itemLength * (0.15f * clampedPress + 0.34f * stretch))
            .coerceAtMost(trackLength - endMargin * 2f)
        val baseWidth = (trackWidth - crossInset * 2f).coerceAtLeast(0f)
        val crossExpand = crossGrowth * (clampedPress - 0.45f * stretch)
        val breadth = (baseWidth + crossExpand * 2f)
            .coerceIn(baseWidth * 0.86f, (trackWidth - 2f).coerceAtLeast(baseWidth))
        val center = (position + 0.5f) * itemLength
        val along = (center - length * 0.5f).coerceIn(endMargin, (trackLength - length - endMargin).coerceAtLeast(endMargin))
        val across = (trackWidth - breadth) * 0.5f
        if (vertical) {
            top = along
            left = across
            height = length
            width = breadth
        } else {
            left = along
            top = across
            width = length
            height = breadth
        }
    }
}

/**
 * What sits behind the glass. The page records itself into [layer] once per frame and the capsule re-draws that
 * same layer downsampled, blurred, and refracted, so no second composition of the page is needed.
 */
@Stable
internal class GlassBackdrop(val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
    /** Bumped whenever the page re-records, so the capsule redraws even when only content behind it moved. */
    internal var version by mutableIntStateOf(0)
}

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/**
 * Marks the page content as the glass backdrop. Put it before the page's own background in the modifier chain.
 * On Android 8–11 (API < 31) backdrop blur is unavailable, so this is a no-op with zero recording overhead.
 */
internal fun Modifier.glassBackdropSource(backdrop: GlassBackdrop): Modifier =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) this
    else this
        .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
            // Only the glass surface should observe this counter when the page records a new frame.
            Snapshot.withoutReadObservation { backdrop.version++ }
        }
