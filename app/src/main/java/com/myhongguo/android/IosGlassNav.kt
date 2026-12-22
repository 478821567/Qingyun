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


@Composable
internal fun IosGlassShell(
    backdrop: GlassBackdrop,
    capsuleOrigin: () -> Offset,
    tabCount: Int,
    lensPosition: () -> Float,
    lensVelocity: () -> Float,
    press: () -> Float,
    isDark: Boolean,
    baseColor: Color,
    vertical: Boolean,
    overVideo: Boolean,
) {
    val glass = rememberGraphicsLayer()
    val effects = remember { GlassEffectCache() }
    val recordCache = remember(backdrop) { GlassRecordCache() }
    val brushes = remember { IosGlassBrushCache() }
    val lens = remember { LensScratch() }

    Spacer(
        Modifier
            .fillMaxSize()
            .shadow(
                elevation = if (isDark) 18.dp else 14.dp,
                shape = CapsuleShape,
                clip = true,
                ambientColor = Color.Black.copy(alpha = if (isDark) .44f else .09f),
                spotColor = Color.Black.copy(alpha = if (isDark) .52f else .14f),
            )
            .drawBehind {
                if (size.width <= 0f || size.height <= 0f) return@drawBehind
                val radius = size.minDimension * 0.5f
                val p = press()
                lens.update(
                    barWidth = size.width,
                    barHeight = size.height,
                    tabCount = tabCount,
                    position = lensPosition(),
                    velocity = lensVelocity(),
                    press = p,
                    insetX = 4.dp.toPx(),
                    insetY = 4.dp.toPx(),
                    crossGrowth = 3.dp.toPx(),
                    vertical = vertical,
                )

                // 1. Outer glass substrate
                if (overVideo) {
                    drawRect(brushes.overVideoFill(size.height, isDark))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val version = backdrop.version
                    val offset = capsuleOrigin() - backdrop.origin
                    val scale = glassBackdropScale(density)
                    val blurPx = GlassBlurDp.toPx()
                    val pad = ceil(blurPx * 2.2f + 2.dp.toPx())
                    val baseArgb = baseColor.toArgb()

                    if (recordCache.needsRecord(version, size.width, size.height, offset.x, offset.y, baseArgb, scale)) {
                        val recW = ceil((size.width + pad * 2f) * scale).toInt().coerceAtLeast(1)
                        val recH = ceil((size.height + pad * 2f) * scale).toInt().coerceAtLeast(1)
                        glass.record(IntSize(recW, recH)) {
                            drawRect(baseColor)
                            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero) {
                                translate(pad - offset.x, pad - offset.y) { drawLayer(backdrop.layer) }
                            }
                        }
                        recordCache.markRecorded(version, size.width, size.height, offset.x, offset.y, baseArgb, scale)
                    }

                    glass.renderEffect = effects.getShell(
                        width = size.width * scale,
                        height = size.height * scale,
                        pad = pad * scale,
                        radius = radius * scale,
                        blur = blurPx * scale,
                        bevel = GlassBevelDp.toPx() * scale,
                        refraction = GlassRefractionDp.toPx() * scale,
                        isDark = isDark,
                    )
                    drawRect(baseColor)
                    scale(scaleX = 1f / scale, scaleY = 1f / scale, pivot = Offset.Zero) {
                        translate(-pad * scale, -pad * scale) { drawLayer(glass) }
                    }
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        drawRect(brushes.api31Tint(size.height, isDark))
                    }
                } else {
                    drawRect(brushes.legacyFill(size.height, isDark))
                }

                // 2. Clean resting selection platter (dissolves cleanly as the crystal droplet lifts).
                val restAlpha = (1f - 1.35f * lens.liquid).coerceIn(0f, 1f)
                if (restAlpha > 0.01f) {
                    val lensRadius = minOf(lens.width, lens.height) * 0.5f
                    val pillSize = Size(lens.width, lens.height)
                    val pillCorner = CornerRadius(lensRadius)
                    translate(lens.left, lens.top) {
                        val fill = if (isDark) Color.White.copy(alpha = 0.145f * restAlpha)
                        else Color.Black.copy(alpha = 0.066f * restAlpha)
                        drawRoundRect(color = fill, size = pillSize, cornerRadius = pillCorner)

                        val hairline = 0.55.dp.toPx()
                        drawRoundRect(
                            brush = brushes.restingPlatterSheen(lens.height, isDark),
                            topLeft = Offset(hairline * 0.5f, hairline * 0.5f),
                            size = Size(lens.width - hairline, lens.height - hairline),
                            cornerRadius = CornerRadius((lensRadius - hairline * 0.5f).coerceAtLeast(0f)),
                            alpha = restAlpha,
                            style = Stroke(hairline),
                        )
                    }
                }

                // 3. Razor-thin diagonal specular hairline around the outer capsule.
                val rim = 0.80.dp.toPx()
                drawRoundRect(
                    brush = brushes.capsuleRim(size.width, size.height, isDark),
                    topLeft = Offset(rim * 0.5f, rim * 0.5f),
                    size = Size(size.width - rim, size.height - rim),
                    cornerRadius = CornerRadius(radius - rim * 0.5f),
                    style = Stroke(rim),
                )
                if (!isDark) {
                    val edge = 0.5.dp.toPx()
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.06f),
                        topLeft = Offset(edge * 0.5f, edge * 0.5f),
                        size = Size(size.width - edge, size.height - edge),
                        cornerRadius = CornerRadius(radius - edge * 0.5f),
                        style = Stroke(edge),
                    )
                }
            },
    )
}

/**
 * Unclipped crystal liquid droplet positioned strictly UNDER the tabs and OVER the outer frosted shell.
 * Samples the crisp unblurred page backdrop directly (no double blur, no extra shell GraphicsLayer) plus a
 * vector outer-capsule hairline so dragging turns the active indicator into a crystal-clear, refractive
 * water-drop lens that swells ~4.5dp beyond the capsule edge and visibly bends the capsule rim along its bevel.
 */
@Composable
internal fun IosCrystalDropletLayer(
    backdrop: GlassBackdrop,
    capsuleOrigin: () -> Offset,
    tabCount: Int,
    lensPosition: () -> Float,
    lensVelocity: () -> Float,
    press: () -> Float,
    isDark: Boolean,
    baseColor: Color,
    vertical: Boolean,
    overVideo: Boolean,
) {
    val dropletLayer = rememberGraphicsLayer()
    val dropletEffects = remember { DropletEffectCache() }
    val brushes = remember { IosGlassBrushCache() }
    val bounds = remember { DropletBounds() }

    Spacer(
        Modifier
            .fillMaxSize()
            .drawBehind {
                if (size.width <= 0f || size.height <= 0f) return@drawBehind
                bounds.update(
                    barWidth = size.width,
                    barHeight = size.height,
                    tabCount = tabCount,
                    position = lensPosition(),
                    velocity = lensVelocity(),
                    press = press(),
                    density = density,
                    vertical = vertical,
                )
                val liquid = bounds.liquid
                if (liquid <= 0.01f) return@drawBehind

                val lLeft = bounds.left
                val lTop = bounds.top
                val lWidth = bounds.width
                val lHeight = bounds.height
                val lRadius = bounds.radius

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // Mild downsampling (~0.70–0.85x) keeps refraction crisp while cutting GPU fragment cost ~40%.
                    val recScale = (glassBackdropScale(density) * 1.35f).coerceIn(0.68f, 0.85f)
                    val margin = ceil(14.dp.toPx())
                    val recW = ceil((lWidth + margin * 2f) * recScale).toInt().coerceAtLeast(1)
                    val recH = ceil((lHeight + margin * 2f) * recScale).toInt().coerceAtLeast(1)
                    val offset = capsuleOrigin() - backdrop.origin
                    val barSize = size
                    val capsuleRadius = barSize.minDimension * 0.5f
                    val capsuleStroke = 1.05.dp.toPx()
                    if (!overVideo) backdrop.version

                    // Record crisp UNBLURRED page content + thin outer-capsule rim hairline (zero double-blur,
                    // zero tab icons/labels) so the droplet refracts like real clear liquid glass.
                    dropletLayer.record(IntSize(recW, recH)) {
                        if (!overVideo) drawRect(baseColor)
                        scale(scaleX = recScale, scaleY = recScale, pivot = Offset.Zero) {
                            if (!overVideo) {
                                translate(margin - lLeft - offset.x, margin - lTop - offset.y) {
                                    drawLayer(backdrop.layer)
                                }
                            }
                            // Faint outer-capsule substrate & crisp rim hairline so the capsule edge visibly bends
                            // inside the droplet's curved bevel as it swells over the bar boundary.
                            translate(margin - lLeft, margin - lTop) {
                                val veil = if (overVideo) {
                                    if (isDark) Color(0x52151820) else Color(0x66FFFFFF)
                                } else {
                                    if (isDark) Color(0x28101218) else Color(0x24FFFFFF)
                                }
                                drawRoundRect(
                                    color = veil,
                                    size = barSize,
                                    cornerRadius = CornerRadius(capsuleRadius),
                                )
                                drawRoundRect(
                                    brush = brushes.capsuleRim(barSize.width, barSize.height, isDark),
                                    topLeft = Offset(capsuleStroke * 0.5f, capsuleStroke * 0.5f),
                                    size = Size(barSize.width - capsuleStroke, barSize.height - capsuleStroke),
                                    cornerRadius = CornerRadius((capsuleRadius - capsuleStroke * 0.5f).coerceAtLeast(0f)),
                                    style = Stroke(capsuleStroke),
                                )
                            }
                        }
                    }

                    dropletLayer.renderEffect = dropletEffects.get(
                        originX = margin * recScale,
                        originY = margin * recScale,
                        width = lWidth * recScale,
                        height = lHeight * recScale,
                        radius = lRadius * recScale,
                        rimWidth = minOf(lRadius * 0.50f, 13.5.dp.toPx()) * recScale,
                        refraction = 16.5.dp.toPx() * recScale,
                        hairlinePx = 1.05.dp.toPx() * recScale,
                        amount = liquid,
                        isDark = isDark,
                        overVideo = overVideo,
                    )

                    translate(lLeft - margin, lTop - margin) {
                        scale(scaleX = 1f / recScale, scaleY = 1f / recScale, pivot = Offset.Zero) {
                            drawLayer(dropletLayer)
                        }
                    }
                } else {
                    val stroke = 0.95.dp.toPx()
                    translate(lLeft, lTop) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = (if (isDark) 0.10f else 0.16f) * liquid),
                            size = Size(lWidth, lHeight),
                            cornerRadius = CornerRadius(lRadius),
                        )
                        drawRoundRect(
                            brush = brushes.bubbleRim(lWidth, lHeight, isDark),
                            topLeft = Offset(stroke * 0.5f, stroke * 0.5f),
                            size = Size(lWidth - stroke, lHeight - stroke),
                            cornerRadius = CornerRadius((lRadius - stroke * 0.5f).coerceAtLeast(0f)),
                            alpha = liquid,
                            style = Stroke(stroke),
                        )
                    }
                }
            },
    )
}

@Composable
internal fun IosGlassTabRow(
    tabs: List<AppNavTab>,
    selectedIndex: Int,
    activeColor: Color,
    idleColor: Color,
    lensPosition: () -> Float,
    lensVelocity: () -> Float,
    press: () -> Float,
    onSelectIndex: (Int) -> Unit,
    vertical: Boolean,
) {
    val pops = remember(tabs.size) { List(tabs.size) { Animatable(1f) } }
    LaunchedEffect(selectedIndex, tabs.size) {
        val anim = pops.getOrNull(selectedIndex) ?: return@LaunchedEffect
        anim.snapTo(.90f)
        anim.animateTo(1f, spring(dampingRatio = .48f, stiffness = 460f))
    }

    val idleBounds = remember { DropletBounds() }
    val idleClipPath = remember { Path() }
    val activeBounds = remember { DropletBounds() }
    val activeClipPath = remember { Path() }

    Box(Modifier.fillMaxSize()) {
        // Pass 1 (Outside the droplet / resting platter): owns semantics, tags & tap hit targets; clipped OUT of the lens.
        IosGlassTabPass(
            tabs = tabs,
            selectedIndex = selectedIndex,
            pops = pops,
            tintColor = idleColor,
            useFilledIcon = false,
            interactive = true,
            lensPosition = lensPosition,
            press = press,
            onSelectIndex = onSelectIndex,
            vertical = vertical,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    idleBounds.update(
                        barWidth = size.width,
                        barHeight = size.height,
                        tabCount = tabs.size,
                        position = lensPosition(),
                        velocity = lensVelocity(),
                        press = press(),
                        density = density,
                        vertical = vertical,
                    )
                    idleBounds.writeTo(idleClipPath)
                    clipPath(idleClipPath, clipOp = ClipOp.Difference) {
                        this@drawWithContent.drawContent()
                    }
                },
        )

        // Pass 2 (Inside the droplet / resting platter): pure visual active tint masked pixel-for-pixel to the lens.
        IosGlassTabPass(
            tabs = tabs,
            selectedIndex = selectedIndex,
            pops = pops,
            tintColor = activeColor,
            useFilledIcon = true,
            interactive = false,
            lensPosition = lensPosition,
            press = press,
            onSelectIndex = onSelectIndex,
            vertical = vertical,
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics {}
                .drawWithContent {
                    activeBounds.update(
                        barWidth = size.width,
                        barHeight = size.height,
                        tabCount = tabs.size,
                        position = lensPosition(),
                        velocity = lensVelocity(),
                        press = press(),
                        density = density,
                        vertical = vertical,
                    )
                    activeBounds.writeTo(activeClipPath)
                    clipPath(activeClipPath, clipOp = ClipOp.Intersect) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
    }
}

@Composable
internal fun IosGlassTabPass(
    tabs: List<AppNavTab>,
    selectedIndex: Int,
    pops: List<Animatable<Float, *>>,
    tintColor: Color,
    useFilledIcon: Boolean,
    interactive: Boolean,
    lensPosition: () -> Float,
    press: () -> Float,
    onSelectIndex: (Int) -> Unit,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val tabCount = tabs.size
    val items: @Composable (Modifier) -> Unit = { itemModifier ->
        tabs.forEachIndexed { index, item ->
            val isSelected = index == selectedIndex
            val pop = pops[index]
            val slotModifier = if (interactive) {
                itemModifier
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelectIndex(index) }
                    .testTag("nav_${item.tab.name.lowercase(Locale.ROOT)}")
            } else {
                itemModifier
            }
            Column(
                slotModifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Identical transform across both passes so clipped outside/inside pixels align with zero seam.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.graphicsLayer {
                        val p = press()
                        val clampedPos = lensPosition().coerceIn(0f, (tabCount - 1).coerceAtLeast(0).toFloat())
                        val delta = index - clampedPos
                        val near = (1f - abs(delta) / 0.55f).coerceIn(0f, 1f)
                        val smoothNear = near * near * (3f - 2f * near)
                        val s = pop.value * (1f + 0.10f * smoothNear * p)
                        scaleX = s
                        scaleY = s
                        val parallax = -1.6.dp.toPx() * delta * smoothNear * p
                        translationX = if (vertical) 0f else parallax
                        translationY = if (vertical) parallax else -1.0.dp.toPx() * smoothNear * p
                    },
                ) {
                    Icon(
                        imageVector = if (useFilledIcon) item.selectedIcon else item.icon,
                        contentDescription = null,
                        tint = tintColor,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = item.label,
                        color = tintColor,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
    if (vertical) {
        Column(if (interactive) modifier.selectableGroup() else modifier) {
            items(Modifier.weight(1f).fillMaxWidth())
        }
    } else {
        Row(if (interactive) modifier.selectableGroup() else modifier, verticalAlignment = Alignment.CenterVertically) {
            items(Modifier.weight(1f).fillMaxHeight())
        }
    }
}
