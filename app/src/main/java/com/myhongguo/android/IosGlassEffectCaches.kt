package com.myhongguo.android

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.graphics.RenderEffect as PlatformRenderEffect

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
    @Suppress("ComplexCondition") // TODO(P0): split complex conditions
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
    @Suppress("ComplexCondition") // TODO(P0): split complex conditions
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
