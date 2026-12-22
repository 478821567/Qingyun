// SPDX-License-Identifier: GPL-3.0-only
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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

/** iOS 玻璃导航的渲染缓存与 AGSL 着色器资源。 */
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

/** Caches the outer glass shell blur + AGSL RenderEffect (reused verbatim across scroll frames). */
internal class GlassEffectCache {
    private var cachedBlur = Float.NaN
    private var blurEffect: PlatformRenderEffect? = null
    private var api31Effect: androidx.compose.ui.graphics.RenderEffect? = null

    private var shader: RuntimeShader? = null
    private var cachedW = Float.NaN
    private var cachedH = Float.NaN
    private var cachedPad = Float.NaN
    private var cachedRadius = Float.NaN
    private var cachedBevel = Float.NaN
    private var cachedRefraction = Float.NaN
    private var cachedDark = -1
    private var shellEffect: androidx.compose.ui.graphics.RenderEffect? = null

    @RequiresApi(Build.VERSION_CODES.S)
    fun getShell(
        width: Float,
        height: Float,
        pad: Float,
        radius: Float,
        blur: Float,
        bevel: Float,
        refraction: Float,
        isDark: Boolean,
    ): androidx.compose.ui.graphics.RenderEffect {
        if (blurEffect == null || cachedBlur != blur) {
            cachedBlur = blur
            blurEffect = PlatformRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
            api31Effect = null
            shellEffect = null
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (api31Effect == null) {
                val vibrancy = ColorMatrix().apply { setSaturation(1.30f) }
                api31Effect = PlatformRenderEffect.createChainEffect(
                    PlatformRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(vibrancy)),
                    blurEffect!!,
                ).asComposeRenderEffect()
            }
            return api31Effect!!
        }
        return getShellApi33(width, height, pad, radius, bevel, refraction, isDark)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun getShellApi33(
        width: Float,
        height: Float,
        pad: Float,
        radius: Float,
        bevel: Float,
        refraction: Float,
        isDark: Boolean,
    ): androidx.compose.ui.graphics.RenderEffect {
        val s = shader ?: RuntimeShader(IOS_SHELL_AGSL).also { shader = it }
        val darkInt = if (isDark) 1 else 0
        if (shellEffect == null || cachedW != width || cachedH != height || cachedPad != pad ||
            cachedRadius != radius || cachedBevel != bevel || cachedRefraction != refraction || cachedDark != darkInt
        ) {
            cachedW = width; cachedH = height; cachedPad = pad
            cachedRadius = radius; cachedBevel = bevel; cachedRefraction = refraction
            cachedDark = darkInt
            s.setFloatUniform("origin", pad, pad)
            s.setFloatUniform("size", width, height)
            s.setFloatUniform("radius", radius)
            s.setFloatUniform("bevel", bevel)
            s.setFloatUniform("refraction", refraction)
            s.setFloatUniform("dark", darkInt.toFloat())
            shellEffect = PlatformRenderEffect.createChainEffect(
                PlatformRenderEffect.createRuntimeShaderEffect(s, "content"),
                blurEffect!!,
            ).asComposeRenderEffect()
        }
        return shellEffect!!
    }
}

/** Caches the middle-layer single-pass refractive crystal droplet RenderEffect. */
internal class DropletEffectCache {
    private var shader: RuntimeShader? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null
    private var lastOx = Float.NaN
    private var lastOy = Float.NaN
    private var lastW = Float.NaN
    private var lastH = Float.NaN
    private var lastR = Float.NaN
    private var lastRim = Float.NaN
    private var lastRef = Float.NaN
    private var lastHairline = Float.NaN
    private var lastAmt = Float.NaN
    private var lastDark = -1
    private var lastOverVideo = -1

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun get(
        originX: Float,
        originY: Float,
        width: Float,
        height: Float,
        radius: Float,
        rimWidth: Float,
        refraction: Float,
        hairlinePx: Float,
        amount: Float,
        isDark: Boolean,
        overVideo: Boolean,
    ): androidx.compose.ui.graphics.RenderEffect {
        val s = shader ?: RuntimeShader(IOS_DROPLET_LENS_AGSL).also { shader = it }
        val d = if (isDark) 1 else 0
        val ov = if (overVideo) 1 else 0
        if (effect == null || lastOx != originX || lastOy != originY || lastW != width || lastH != height ||
            lastR != radius || lastRim != rimWidth || lastRef != refraction || lastHairline != hairlinePx ||
            lastAmt != amount || lastDark != d || lastOverVideo != ov
        ) {
            lastOx = originX; lastOy = originY; lastW = width; lastH = height
            lastR = radius; lastRim = rimWidth; lastRef = refraction; lastHairline = hairlinePx
            lastAmt = amount; lastDark = d; lastOverVideo = ov
            s.setFloatUniform("origin", originX, originY)
            s.setFloatUniform("size", width, height)
            s.setFloatUniform("radius", radius)
            s.setFloatUniform("rimWidth", rimWidth)
            s.setFloatUniform("refraction", refraction)
            s.setFloatUniform("hairlinePx", hairlinePx)
            s.setFloatUniform("amount", amount)
            s.setFloatUniform("dark", d.toFloat())
            s.setFloatUniform("overVideo", ov.toFloat())
            effect = PlatformRenderEffect.createRuntimeShaderEffect(s, "content").asComposeRenderEffect()
        }
        return effect!!
    }
}

/**
 * Layer 1 AGSL shader: outer iOS 26 crystal glass capsule.
 * Clean optical interior, narrow curved-bezel Snell refraction + subtle RGB dispersion, obsidian/ice adaptive
 * translucency, and tight high-order diagonal rim specular.
 */
internal const val IOS_SHELL_AGSL = """
uniform shader content;
uniform float2 origin;
uniform float2 size;
uniform float radius;
uniform float bevel;
uniform float refraction;
uniform float dark;

float3 sdRoundRectGrad(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    float2 qMax = max(q, 0.0);
    float len = length(qMax);
    float sd = len + min(max(q.x, q.y), 0.0) - r;
    float2 s = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float2 n = len > 0.0001
        ? s * (qMax / len)
        : (q.x > q.y ? float2(s.x, 0.0) : float2(0.0, s.y));
    return float3(sd, n.x, n.y);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - origin - halfSize;

    float3 g = sdRoundRectGrad(p, halfSize, radius);
    float inside = -g.x;
    if (inside < -2.5) return content.eval(coord);

    float2 n = g.yz;
    float d = max(inside, 0.0);

    float2 bodyMag = size.x >= size.y ? float2(0.008, 0.028) : float2(0.028, 0.008);
    float2 shift = -p * bodyMag;
    float rimU = clamp(1.0 - d / max(bevel, 1.0), 0.0, 1.0);
    float rimSlope = rimU * rimU * sqrt(rimU);
    if (rimU > 0.0) {
        shift += -n * rimSlope * refraction;
    }

    float3 col;
    if (rimSlope > 0.12) {
        float disp = 0.085 * clamp(rimSlope, 0.0, 1.0);
        float3 baseCol = float3(content.eval(coord + shift).rgb);
        float rCh = float(content.eval(coord + shift * (1.0 + disp)).r);
        float bCh = float(content.eval(coord + shift * (1.0 - disp)).b);
        col = float3(rCh, baseCol.g, bCh);
    } else {
        col = float3(content.eval(coord + shift).rgb);
    }

    float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
    float sat = dark > 0.5 ? 1.24 : 1.36;
    col = clamp(mix(float3(luma), col, sat), 0.0, 1.0);

    float topFactor = clamp(0.5 - p.y / max(size.y, 1.0), 0.0, 1.0);
    float topSheen = topFactor * topFactor * topFactor;
    if (dark > 0.5) {
        float tintAlpha = mix(0.42, 0.56, luma);
        col = mix(col, float3(0.095, 0.100, 0.116), tintAlpha);
        col += float3(0.028 * topSheen);
    } else {
        float tintAlpha = mix(0.54, 0.34, luma);
        col = mix(col, float3(0.988, 0.990, 0.996), tintAlpha);
        col += float3(0.035 * topSheen);
    }

    float rimTight = rimU * rimU * rimU;
    rimTight = rimTight * rimTight;
    float2 lightDir = float2(-0.55, -0.83);
    float s1 = max(dot(n, lightDir), 0.0);
    float s2 = max(dot(n, -lightDir), 0.0);
    float edgeGlow = rimTight * (s1 * s1 * 0.74 + s2 * s2 * 0.32 + 0.05);
    col += float3(edgeGlow * (dark > 0.5 ? 0.22 : 0.30));

    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

/**
 * Layer 2 AGSL shader: crystal-clear iOS 26 liquid droplet beneath the tab icons.
 * Produces authentic water-drop clarity (minimal 1.8dp softening vs 6.5dp outer frosted shell), gentle optical
 * magnification, curved-bezel bending of the outer capsule rim and background posters, subtle prismatic RGB
 * dispersion at the rim, and a sharp diagonal Fresnel specular edge with soft contact shadow.
 */
internal const val IOS_DROPLET_LENS_AGSL = """
uniform shader content;
uniform float2 origin;
uniform float2 size;
uniform float radius;
uniform float rimWidth;
uniform float refraction;
uniform float hairlinePx;
uniform float amount;
uniform float dark;
uniform float overVideo;

float3 sdRoundRectGrad(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    float2 qMax = max(q, 0.0);
    float len = length(qMax);
    float sd = len + min(max(q.x, q.y), 0.0) - r;
    float2 s = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float2 n = len > 0.0001
        ? s * (qMax / len)
        : (q.x > q.y ? float2(s.x, 0.0) : float2(0.0, s.y));
    return float3(sd, n.x, n.y);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - origin - halfSize;

    float3 g = sdRoundRectGrad(p, halfSize, radius);
    float sd = g.x;

    float3 gs = sdRoundRectGrad(p - float2(0.0, hairlinePx * 2.0), halfSize, radius);
    float shadowSpan = max(rimWidth * 0.85, 8.0);
    float shadowT = clamp(1.0 - max(gs.x, 0.0) / shadowSpan, 0.0, 1.0);
    float shadowAlpha = shadowT * shadowT * shadowT * amount * (dark > 0.5 ? 0.36 : 0.12);
    if (sd > 1.0) {
        return half4(0.0, 0.0, 0.0, shadowAlpha);
    }

    float2 n = g.yz;
    float d = max(-sd, 0.0);
    float u = clamp(1.0 - d / max(rimWidth, 1.0), 0.0, 1.0);

    // Smooth crystal dome refraction: gentle center magnification + steep cubic bending along the outer rim.
    float rimCurve = u * u * u;
    float2 magShift = -p * (0.085 * amount);
    float2 bendShift = -n * (rimCurve * refraction * amount);
    float2 shift = magShift + bendShift;

    float disp = 0.20 * rimCurve * amount;
    half4 baseSample = content.eval(coord + shift);
    float3 col;
    float srcAlpha = float(baseSample.a);
    if (disp > 0.008) {
        half4 rSample = content.eval(coord + shift * (1.0 + disp));
        half4 bSample = content.eval(coord + shift * (1.0 - disp));
        col = float3(float(rSample.r), float(baseSample.g), float(bSample.b));
        srcAlpha = max(srcAlpha, max(float(rSample.a), float(bSample.a)));
    } else {
        col = float3(baseSample.rgb);
    }

    float outAlpha = 1.0;
    if (overVideo > 0.5) {
        if (srcAlpha > 0.02) {
            float3 straight = col / srcAlpha;
            float3 glassBase = dark > 0.5 ? float3(0.09, 0.10, 0.12) : float3(0.95, 0.96, 0.98);
            col = mix(glassBase, straight, clamp(srcAlpha * 1.35, 0.0, 1.0));
            outAlpha = mix(0.20, 0.72, clamp(srcAlpha * 1.4, 0.0, 1.0));
        } else {
            col = dark > 0.5 ? float3(0.14, 0.15, 0.18) : float3(0.96, 0.97, 0.99);
            outAlpha = 0.18;
        }
    }

    // Crystal-clear water-drop optics: vibrant magnified interior with minimal tint (never milky or opaque gray).
    float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(float3(luma), col, 1.22), 0.0, 1.0);
    if (dark > 0.5) {
        col = mix(col, float3(0.09, 0.095, 0.112), 0.08 * amount);
        col += float3(0.018) * amount;
    } else {
        col = mix(col, float3(0.99, 0.99, 1.0), 0.10 * amount);
        col += float3(0.022) * amount;
    }

    // Sharp diagonal Fresnel crystal edge + subtle inner caustic bounce + bottom thickness shadow.
    float rimTight = u * u * u;
    rimTight = rimTight * rimTight;
    float innerCaustic = rimCurve * (1.0 - u) * 3.2;
    float hairline = smoothstep(hairlinePx, 0.0, d);
    float2 lightDir = float2(-0.50, -0.86);
    float s1 = max(dot(n, lightDir), 0.0);
    float s2 = max(dot(n, -lightDir), 0.0);
    float directional = s1 * s1 * 0.90 + s2 * s2 * 0.48 + 0.12;
    float rimLight = (rimTight * 0.28 + hairline * 0.58 + innerCaustic * 0.09) * directional * amount;
    col += float3(rimLight * (dark > 0.5 ? 0.98 : 1.0));
    col -= float3(rimTight * max(n.y, 0.0) * (dark > 0.5 ? 0.11 : 0.07) * amount);

    float bodyAlpha = smoothstep(0.85, -0.85, sd) * outAlpha * smoothstep(0.0, 0.18, amount);
    float3 bodyPremul = clamp(col, 0.0, 1.0) * bodyAlpha;
    float finalAlpha = bodyAlpha + shadowAlpha * (1.0 - bodyAlpha);
    return half4(bodyPremul, finalAlpha);
}
"""

