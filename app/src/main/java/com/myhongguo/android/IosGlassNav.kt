package com.myhongguo.android

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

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
