package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音频链路的回归护栏。
 *
 * build 1015 因为直接在播放器里改遮罩参数、没有任何测试兜底，把「连播无缝」的听感改坏了，
 * 只能整包回退。这组用例固定三件事：
 * 1) 什么情况必须遮（链路真的重建）；
 * 2) 什么情况绝对不能遮（参数没变、只是 seek/rebuffer/换集）；
 * 3) 遮罩总时长必须短到听不出空窗。
 */
class AudioLinkPolicyTest {

    private val stereo44k = AudioLinkPolicy.linkKey(44_100, 2, 2)

    @Test
    fun `identical sink params never arm the mask`() {
        // 连播换集时 AudioTrack 被复用，压音量只会造成空窗。
        assertFalse(AudioLinkPolicy.needsStartMask(stereo44k, stereo44k, false))
    }

    @Test
    fun `first audio output arms the mask`() {
        assertTrue(AudioLinkPolicy.needsStartMask(null, stereo44k, false))
    }

    @Test
    fun `sample rate change arms the mask`() {
        val next = AudioLinkPolicy.linkKey(48_000, 2, 2)
        assertTrue(AudioLinkPolicy.needsStartMask(stereo44k, next, false))
    }

    @Test
    fun `channel change arms the mask`() {
        val next = AudioLinkPolicy.linkKey(44_100, 1, 2)
        assertTrue(AudioLinkPolicy.needsStartMask(stereo44k, next, false))
    }

    @Test
    fun `encoding change arms the mask`() {
        val next = AudioLinkPolicy.linkKey(44_100, 2, 4)
        assertTrue(AudioLinkPolicy.needsStartMask(stereo44k, next, false))
    }

    @Test
    fun `decoder reuse rejection arms the mask even with identical params`() {
        assertTrue(AudioLinkPolicy.needsStartMask(stereo44k, stereo44k, true))
    }

    @Test
    fun `mask stays short enough for seamless episode switching`() {
        // 连播硬要求：总遮罩必须明显低于 100ms，否则会被听成「下一集开头没声音」。
        assertEquals(80L, AudioLinkPolicy.totalMaskMs())
        assertTrue(AudioLinkPolicy.totalMaskMs() < 100L)
    }

    @Test
    fun `ramp is strictly increasing and ends at unity gain`() {
        val volumes = AudioLinkPolicy.rampVolumes()
        assertEquals(AudioLinkPolicy.RAMP_STEPS, volumes.size)
        assertEquals(1f, volumes.last(), 0f)
        volumes.zipWithNext().forEach { (previous, next) ->
            assertTrue("ramp must never step down: $previous -> $next", next > previous)
        }
        assertEquals(0f, volumes.first() - 1f / AudioLinkPolicy.RAMP_STEPS, 1e-6f)
    }

    @Test
    fun `zero steps degrade to unity gain instead of silence`() {
        // 参数被人改坏时也不能把音量永久钉在 0。
        assertEquals(listOf(1f), AudioLinkPolicy.rampVolumes(0))
        assertEquals(1f, AudioLinkPolicy.rampVolumes(-1).single(), 0f)
    }

    @Test
    fun `framesFor converts milliseconds by sample rate`() {
        assertEquals(4_410, AudioLinkPolicy.framesFor(44_100, 100L))
        assertEquals(2_646, AudioLinkPolicy.framesFor(44_100, 60L))
    }

    @Test
    fun `framesFor rejects invalid input`() {
        assertEquals(0, AudioLinkPolicy.framesFor(0, 100L))
        assertEquals(0, AudioLinkPolicy.framesFor(-48_000, 100L))
        assertEquals(0, AudioLinkPolicy.framesFor(44_100, 0L))
    }
}
