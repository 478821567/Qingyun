package com.myhongguo.android

import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale

/** Tracks whether the offscreen backdrop layer needs re-recording (skipped during static-page lens motion). */
internal class GlassRecordCache {
    private var version = Int.MIN_VALUE
    private var width = Float.NaN
    private var height = Float.NaN
    private var offsetX = Float.NaN
    private var offsetY = Float.NaN
    private var baseArgb = 0
    private var scale = Float.NaN

    fun needsRecord(
        version: Int,
        width: Float,
        height: Float,
        offsetX: Float,
        offsetY: Float,
        baseArgb: Int,
        scale: Float,
    ): Boolean = this.version != version ||
        this.width != width ||
        this.height != height ||
        this.offsetX != offsetX ||
        this.offsetY != offsetY ||
        this.baseArgb != baseArgb ||
        this.scale != scale

    fun markRecorded(
        version: Int,
        width: Float,
        height: Float,
        offsetX: Float,
        offsetY: Float,
        baseArgb: Int,
        scale: Float,
    ) {
        this.version = version
        this.width = width
        this.height = height
        this.offsetX = offsetX
        this.offsetY = offsetY
        this.baseArgb = baseArgb
        this.scale = scale
    }
}

/** Caches gradient brushes by dimension & theme so scrolling and steady drags allocate zero objects. */
internal class IosGlassBrushCache {
    /**
     * 兜底画刷：缓存字段理论上不会为空，但历史详情页已经因为一处 `!!` 直接崩过。
     * 宁可少一层高光，也不让渲染路径因为一次空值把整个页面带走。
     */
    private val emptyBrush: Brush =
        Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))

    private var rimW = Float.NaN; private var rimH = Float.NaN; private var rimDark = -1
    private var rimBrush: Brush? = null

    private var videoH = Float.NaN; private var videoDark = -1
    private var videoBrush: Brush? = null

    private var api31H = Float.NaN; private var api31Dark = -1
    private var api31Brush: Brush? = null

    private var legacyH = Float.NaN; private var legacyDark = -1
    private var legacyBrush: Brush? = null

    private var platterH = Float.NaN; private var platterDark = -1
    private var platterBrush: Brush? = null

    private var bubbleW = Float.NaN; private var bubbleH = Float.NaN; private var bubbleDark = -1
    private var bubbleRimBrush: Brush? = null

    @Suppress("ComplexCondition") // TODO(P0): split complex conditions
    fun capsuleRim(width: Float, height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (rimBrush == null || rimW != width || rimH != height || rimDark != d) {
            rimW = width; rimH = height; rimDark = d
            rimBrush = Brush.linearGradient(
                0.00f to Color.White.copy(alpha = if (isDark) 0.42f else 0.92f),
                0.20f to Color.White.copy(alpha = if (isDark) 0.12f else 0.30f),
                0.50f to Color.White.copy(alpha = if (isDark) 0.03f else 0.05f),
                0.82f to Color.White.copy(alpha = if (isDark) 0.10f else 0.28f),
                1.00f to Color.White.copy(alpha = if (isDark) 0.28f else 0.72f),
                start = Offset.Zero,
                end = Offset(width * 0.32f, height * 2.1f),
            )
        }
        return rimBrush ?: emptyBrush
    }

    fun overVideoFill(height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (videoBrush == null || videoH != height || videoDark != d) {
            videoH = height; videoDark = d
            videoBrush = if (isDark) {
                Brush.verticalGradient(
                    0.0f to Color(0x8A20222A),
                    0.45f to Color(0x9616181E),
                    1.0f to Color(0xA0121419),
                    startY = 0f, endY = height,
                )
            } else {
                Brush.verticalGradient(
                    0.0f to Color(0xB8FFFFFF),
                    1.0f to Color(0xA6F4F5F8),
                    startY = 0f, endY = height,
                )
            }
        }
        return videoBrush ?: emptyBrush
    }

    fun api31Tint(height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (api31Brush == null || api31H != height || api31Dark != d) {
            api31H = height; api31Dark = d
            api31Brush = if (isDark) {
                Brush.verticalGradient(
                    0f to Color(0xFF1F2128).copy(alpha = 0.56f),
                    1f to Color(0xFF13151A).copy(alpha = 0.62f),
                    startY = 0f, endY = height,
                )
            } else {
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.58f),
                    1f to Color(0xFFF6F7FA).copy(alpha = 0.46f),
                    startY = 0f, endY = height,
                )
            }
        }
        return api31Brush ?: emptyBrush
    }

    fun legacyFill(height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (legacyBrush == null || legacyH != height || legacyDark != d) {
            legacyH = height; legacyDark = d
            legacyBrush = if (isDark) {
                Brush.verticalGradient(
                    0f to Color(0xE621232A),
                    1f to Color(0xEB15171C),
                    startY = 0f, endY = height,
                )
            } else {
                Brush.verticalGradient(
                    0f to Color(0xF0FFFFFF),
                    1f to Color(0xE8F5F6FA),
                    startY = 0f, endY = height,
                )
            }
        }
        return legacyBrush ?: emptyBrush
    }

    fun restingPlatterSheen(height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (platterBrush == null || platterH != height || platterDark != d) {
            platterH = height; platterDark = d
            platterBrush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = if (isDark) 0.14f else 0.48f),
                0.45f to Color.Transparent,
                1.0f to Color.White.copy(alpha = if (isDark) 0.04f else 0.12f),
                startY = 0f, endY = height,
            )
        }
        return platterBrush ?: emptyBrush
    }

    @Suppress("ComplexCondition") // TODO(P0): split complex conditions
    fun bubbleRim(width: Float, height: Float, isDark: Boolean): Brush {
        val d = if (isDark) 1 else 0
        if (bubbleRimBrush == null || bubbleW != width || bubbleH != height || bubbleDark != d) {
            bubbleW = width; bubbleH = height; bubbleDark = d
            bubbleRimBrush = Brush.linearGradient(
                0.00f to Color.White.copy(alpha = if (isDark) 0.72f else 0.96f),
                0.28f to Color.White.copy(alpha = if (isDark) 0.16f else 0.24f),
                0.68f to Color.White.copy(alpha = if (isDark) 0.08f else 0.12f),
                1.00f to Color.White.copy(alpha = if (isDark) 0.44f else 0.74f),
                start = Offset.Zero,
                end = Offset(width * 0.52f, height * 1.35f),
            )
        }
        return bubbleRimBrush ?: emptyBrush
    }
}
