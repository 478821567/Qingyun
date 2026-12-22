// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Test

/** 拖动与松手的目标位置计算必须分得清：拖动不能落到片尾，松手可以。 */
class EpisodeScrubRulesTest {

    @Test
    fun `progress keeps a one millisecond gap before the end`() {
        assertEquals(59_999L, EpisodeScrubRules.progressPosition(1f, 60_000L))
    }

    @Test
    fun `progress maps half way`() {
        assertEquals(30_000L, EpisodeScrubRules.progressPosition(0.5f, 60_000L))
    }

    @Test
    fun `progress clamps out of range fractions`() {
        assertEquals(0L, EpisodeScrubRules.progressPosition(-0.4f, 60_000L))
        assertEquals(59_999L, EpisodeScrubRules.progressPosition(3f, 60_000L))
    }

    @Test
    fun `progress falls back to zero without duration`() {
        assertEquals(0L, EpisodeScrubRules.progressPosition(0.8f, 0L))
        assertEquals(0L, EpisodeScrubRules.progressPosition(0.8f, -5L))
    }

    @Test
    fun `release may land on the end of the episode`() {
        assertEquals(60_000L, EpisodeScrubRules.releasePosition(1f, 60_000L))
    }

    @Test
    fun `release clamps out of range fractions`() {
        assertEquals(0L, EpisodeScrubRules.releasePosition(-1f, 60_000L))
        assertEquals(60_000L, EpisodeScrubRules.releasePosition(9f, 60_000L))
    }

    @Test
    fun `release falls back to zero without duration`() {
        assertEquals(0L, EpisodeScrubRules.releasePosition(0.9f, 0L))
    }

    @Test
    fun `short and single millisecond episodes stay seekable`() {
        assertEquals(0L, EpisodeScrubRules.progressPosition(1f, 1L))
        assertEquals(1L, EpisodeScrubRules.releasePosition(1f, 1L))
    }
}
