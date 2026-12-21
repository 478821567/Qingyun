package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 会话内几条纯规则：定时保存节流、搜索历史去重、看完一集后的观看状态流转。 */
class SessionRulesTest {

    @Test
    fun `首次保存总是立即执行`() {
        assertTrue(isPeriodicSaveDue(lastAtMs = 0L, nowMs = 5_000L, intervalMs = 5_000L))
    }

    @Test
    fun `未到间隔不保存`() {
        assertFalse(isPeriodicSaveDue(lastAtMs = 10_000L, nowMs = 12_000L, intervalMs = 5_000L))
    }

    @Test
    fun `到达间隔后保存`() {
        assertTrue(isPeriodicSaveDue(lastAtMs = 10_000L, nowMs = 15_000L, intervalMs = 5_000L))
    }

    @Test
    fun `系统时间回拨时立即保存避免丢进度`() {
        assertTrue(isPeriodicSaveDue(lastAtMs = 20_000L, nowMs = 9_000L, intervalMs = 5_000L))
    }

    @Test
    fun `搜索历史去空白并忽略大小写重复`() {
        val result = recordSearchHistory(listOf("Abc", "def"), "  abc  ")
        assertEquals(listOf("abc", "def"), result)
    }

    @Test
    fun `搜索历史新词置顶且空词不写入`() {
        assertEquals(listOf("xyz", "abc"), recordSearchHistory(listOf("abc"), "xyz"))
        assertEquals(listOf("abc"), recordSearchHistory(listOf("abc"), "   "))
    }

    @Test
    fun `搜索历史只保留最近十五条`() {
        val existing = (1..20).map { "q$it" }
        val result = recordSearchHistory(existing, "new")
        assertEquals(15, result.size)
        assertEquals("new", result.first())
    }

    @Test
    fun `搜索词超长时截断`() {
        val result = recordSearchHistory(emptyList(), "x".repeat(200))
        assertEquals(80, result.single().length)
    }

    @Test
    fun `看完一集后再播标记为回看`() {
        assertEquals(EpisodeWatchState.PLAYING_AGAIN, EpisodeWatchState.COMPLETED.onPlaying())
        assertEquals(EpisodeWatchState.WATCHING, EpisodeWatchState.WATCHING.onPlaying())
    }

    @Test
    fun `仅回看状态允许在进度内恢复播放`() {
        assertTrue(EpisodeWatchState.PLAYING_AGAIN.canResumeAt(positionMs = 1_000L, durationMs = 2_000L))
        assertFalse(EpisodeWatchState.PLAYING_AGAIN.canResumeAt(positionMs = 2_000L, durationMs = 2_000L))
        assertFalse(EpisodeWatchState.COMPLETED.canResumeAt(positionMs = 1_000L, durationMs = 2_000L))
        // 时长未知（<=0）时不做上限判断，避免刚打开的剧集被误判。
        assertTrue(EpisodeWatchState.PLAYING_AGAIN.canResumeAt(positionMs = 9_999L, durationMs = 0L))
    }
}
