package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 续播位置算错会直接让用户从第一集重看，属于必须锁死的纯逻辑。 */
class HistoryResumeTest {

    private fun episodes(count: Int): List<Episode> = (1..count).map { index ->
        Episode(id = "ep$index", index = index, title = "第${index}集")
    }

    private fun entry(
        episodeId: String = "",
        episodeIndex: Int = 0,
        positionMs: Long = 0,
        completed: Boolean = false,
    ): LibraryEntry = LibraryEntry(
        card = DramaCard(id = "series", title = "剧集", cover = "", episodeCount = 3, summary = ""),
        episodeId = episodeId,
        episodeIndex = episodeIndex,
        positionMs = positionMs,
        completed = completed,
    )

    @Test
    fun `未看完时按集 id 定位并带出进度`() {
        val result = historyResume(episodes(3), entry(episodeId = "ep2", positionMs = 1_234L))
        assertEquals(1, result?.episodePosition)
        assertEquals(1_234L, result?.positionMs)
        assertFalse(result?.seriesEnded ?: true)
    }

    @Test
    fun `集 id 失效时回落到集号定位`() {
        val result = historyResume(episodes(3), entry(episodeId = "gone", episodeIndex = 3, positionMs = 500L))
        assertEquals(2, result?.episodePosition)
        assertEquals(500L, result?.positionMs)
    }

    @Test
    fun `集号为零时不参与回落定位`() {
        assertNull(historyResume(episodes(3), entry(episodeId = "gone", episodeIndex = 0)))
    }

    @Test
    fun `两者都匹配不到时返回空`() {
        assertNull(historyResume(episodes(3), entry(episodeId = "gone", episodeIndex = 99)))
    }

    @Test
    fun `看完一集顺延到下一集且清零进度`() {
        val result = historyResume(episodes(3), entry(episodeId = "ep1", completed = true))
        assertEquals(1, result?.episodePosition)
        assertEquals(0L, result?.positionMs)
        assertFalse(result?.seriesEnded ?: true)
    }

    @Test
    fun `看完最后一集停在末集并标记剧终`() {
        val result = historyResume(episodes(3), entry(episodeId = "ep3", completed = true))
        assertEquals(2, result?.episodePosition)
        assertTrue(result?.seriesEnded ?: false)
    }

    @Test
    fun `单集剧看完后停在唯一一集并标记剧终`() {
        val result = historyResume(episodes(1), entry(episodeId = "ep1", completed = true))
        assertEquals(0, result?.episodePosition)
        assertTrue(result?.seriesEnded ?: false)
    }
}
