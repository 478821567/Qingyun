// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** 横屏手势的判定规则全部是纯函数，这里锁住边界行为，避免后续改动把系统手势区和播放手势混在一起。 */
class PlayerGestureRulesTest {

    private fun settings(
        left: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
        right: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
        horizontal: LandscapeHorizontalGesture = LandscapeHorizontalGesture.SEEK,
        middle: LandscapeVerticalGesture = LandscapeVerticalGesture.SWITCH_EPISODE,
    ) = PlayerGestureSettings(left, right, horizontal, middle)

    @Test
    fun `drag start rejected near system gesture bands`() {
        // 1920x1080 屏幕，左右各留 48px，上下各留 60px 的保护区。
        assertTrue(landscapeGestureMayStart(960f, 540f, 1920f, 1080f, 48f, 48f, 60f, 60f))
        assertFalse(landscapeGestureMayStart(20f, 540f, 1920f, 1080f, 48f, 48f, 60f, 60f))
        assertFalse(landscapeGestureMayStart(1900f, 540f, 1920f, 1080f, 48f, 48f, 60f, 60f))
        assertFalse(landscapeGestureMayStart(960f, 10f, 1920f, 1080f, 48f, 48f, 60f, 60f))
        assertFalse(landscapeGestureMayStart(960f, 1070f, 1920f, 1080f, 48f, 48f, 60f, 60f))
    }

    @Test
    fun `drag start rejected when container has no size`() {
        assertFalse(landscapeGestureMayStart(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f))
    }

    @Test
    fun `vertical drag maps by the third it starts in`() {
        val asymmetric = settings(
            left = LandscapeVerticalGesture.BRIGHTNESS,
            middle = LandscapeVerticalGesture.NONE,
            right = LandscapeVerticalGesture.VOLUME,
        )
        assertEquals(LandscapeGestureKind.BRIGHTNESS,
            resolveLandscapeGestureKind(100f, 900f, 5f, -40f, asymmetric))
        assertNull(resolveLandscapeGestureKind(450f, 900f, 5f, -40f, asymmetric))
        assertEquals(LandscapeGestureKind.VOLUME,
            resolveLandscapeGestureKind(800f, 900f, 5f, -40f, asymmetric))
    }

    @Test
    fun `horizontal drag wins on the dominant axis and ignores the third`() {
        val seek = settings(horizontal = LandscapeHorizontalGesture.SEEK)
        assertEquals(LandscapeGestureKind.HORIZONTAL_SEEK,
            resolveLandscapeGestureKind(50f, 900f, 60f, 10f, seek))
        assertNull(resolveLandscapeGestureKind(50f, 900f, 60f, 10f,
            settings(horizontal = LandscapeHorizontalGesture.NONE)))
    }

    @Test
    fun `gesture kind is undecided without a measured width`() {
        assertNull(resolveLandscapeGestureKind(0f, 0f, 10f, 10f, settings()))
    }

    @Test
    fun `episode swipe needs a projected 30 percent of the height`() {
        // 高度 1000，阈值 300：位移 200 + 速度 0 不够，向上越界返回 1，向下返回 -1。
        assertEquals(0, landscapeEpisodeDirection(200f, 0f, 1000f))
        assertEquals(1, landscapeEpisodeDirection(-300f, 0f, 1000f))
        assertEquals(-1, landscapeEpisodeDirection(300f, 0f, 1000f))
        // 快速轻扫靠 180ms 的速度投影补足距离。
        assertEquals(1, landscapeEpisodeDirection(-100f, -1200f, 1000f))
        assertEquals(0, landscapeEpisodeDirection(100f, 0f, 0f))
    }

    @Test
    fun `vertical level spans 65 percent of the height`() {
        // 上滑一半行程 -> 0.5 提升；下滑同理回落。
        assertEquals(0.5f, adjustedVerticalGestureLevel(0f, -325f, 1000f, 10_000f), 0.001f)
        assertEquals(0.5f, adjustedVerticalGestureLevel(1f, 325f, 1000f, 10_000f), 0.001f)
        assertEquals(1f, adjustedVerticalGestureLevel(0.9f, -900f, 1000f, 10_000f), 0.001f)
        assertEquals(0f, adjustedVerticalGestureLevel(0.1f, 900f, 1000f, 10_000f), 0.001f)
    }

    @Test
    fun `vertical level respects the max span cap`() {
        // 平板很大的高度被 maxSpanPx=100 截断，同样位移变化更快。
        assertEquals(1f, adjustedVerticalGestureLevel(0f, -100f, 4000f, 100f), 0.001f)
    }

    @Test
    fun `system brightness normalizes across device ranges`() {
        assertEquals(0.5f, normalizeSystemBrightness(127, 255), 0.01f)
        assertEquals(1f, normalizeSystemBrightness(1023, 1023), 0.001f)
        // raw 超过上报的最大值时按位宽推断。
        assertEquals(1f, normalizeSystemBrightness(4095, 0), 0.001f)
        assertEquals(0f, normalizeSystemBrightness(-10, 255), 0.001f)
    }

    @Test
    fun `window brightness never goes fully dark`() {
        assertEquals(0.01f, windowBrightnessFromLevel(0f), 0.0001f)
        assertEquals(1f, windowBrightnessFromLevel(2f), 0.0001f)
    }

    @Test
    fun `volume level maps to discrete steps`() {
        assertEquals(0, volumeStepFromLevel(0f, 15))
        assertEquals(15, volumeStepFromLevel(1f, 15))
        assertEquals(8, volumeStepFromLevel(0.5f, 15))
        assertEquals(0, volumeStepFromLevel(0.5f, 0))
    }

    @Test
    fun `battery percent ignores invalid broadcasts`() {
        assertEquals(50, batteryPercentFromIntent(50, 100))
        assertNull(batteryPercentFromIntent(-1, 100))
        assertNull(batteryPercentFromIntent(50, 0))
        assertEquals(100, batteryPercentFromIntent(150, 100))
    }

    @Test
    fun `button drag clamps and tolerates zero span`() {
        assertEquals(0.5f, adjustedButtonDragLevel(0.5f, 0f, 100f), 0.001f)
        assertEquals(0f, adjustedButtonDragLevel(0.1f, 500f, 100f), 0.001f)
        assertEquals(0f, adjustedButtonDragLevel(0.1f, 500f, 0f), 0.001f)
    }

    @Test
    fun `vertical track position maps top to full level`() {
        assertEquals(1f, levelFromVerticalTrackPosition(0f, 200f), 0.001f)
        assertEquals(0.5f, levelFromVerticalTrackPosition(100f, 200f), 0.001f)
        assertEquals(0f, levelFromVerticalTrackPosition(200f, 200f), 0.001f)
        assertEquals(0f, levelFromVerticalTrackPosition(10f, 0f), 0.001f)
    }

    @Test
    fun `overdrag offset is damped and signed`() {
        assertEquals(0f, dampedOverdragOffsetPx(0f, 100f), 0.001f)
        assertEquals(0f, dampedOverdragOffsetPx(50f, 0f), 0.001f)
        val forward = dampedOverdragOffsetPx(400f, 100f)
        val backward = dampedOverdragOffsetPx(-400f, 100f)
        assertEquals(-backward, forward, 0.001f)
        // 40% 的过冲量之后已经接近视觉上限，但永远小于上限。
        assertTrue(forward > 0f && forward < 100f)
    }

    @Test
    fun `stored settings fall back to defaults`() {
        val defaults = PlayerGestureSettings()
        val restored = PlayerGestureSettings.fromStored(null, null, null, null)
        assertEquals(defaults, restored)
    }

    @Test
    fun `middle gesture disabled only when both sides are disabled`() {
        val disabled = LandscapeVerticalGesture.NONE.key
        val bothOff = PlayerGestureSettings.fromStored(disabled, disabled, null, null)
        assertEquals(LandscapeVerticalGesture.NONE, bothOff.middleVertical)
        val leftOff = PlayerGestureSettings.fromStored(disabled, null, null, null)
        assertEquals(PlayerGestureSettings().middleVertical, leftOff.middleVertical)
    }

    @Test
    fun `has any enabled reflects every slot`() {
        val none = PlayerGestureSettings(
            leftVertical = LandscapeVerticalGesture.NONE,
            rightVertical = LandscapeVerticalGesture.NONE,
            horizontal = LandscapeHorizontalGesture.NONE,
            middleVertical = LandscapeVerticalGesture.NONE,
        )
        assertFalse(none.hasAnyEnabled)
        assertTrue(settings().hasAnyEnabled)
    }

    @Test
    fun `player clock formats with the requested locale`() {
        val formatted = formatPlayerClock(0L, Locale.CHINA)
        assertEquals(5, formatted.length)
        assertTrue(formatted.contains(':'))
    }
}
