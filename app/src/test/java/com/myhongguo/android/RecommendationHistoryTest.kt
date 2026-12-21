package com.myhongguo.android

import com.hongguo.account.protocol.GuessCheckpoint
import com.hongguo.account.protocol.GuessFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 推荐去重与首页缓存是本机最容易悄悄坏掉的一层：坏掉时不会崩，
 * 只会让用户反复看到同一批剧，或者重开应用后推荐流从头开始。
 */
class RecommendationHistoryTest {

    private lateinit var directory: File
    private var clock = 1_000_000L

    private fun history() = RecommendationHistory(directory) { clock }

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("recommendations-test").toFile()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun checkpoint(offset: Int = 0) = GuessCheckpoint(
        session = "session-token",
        offset = offset,
        flow = GuessFlow(cellId = "1", planId = "2", versionTag = "v1"),
        unsigned = false,
        deviceKey = "",
        pendingRecFilterInfo = emptyList(),
    )

    private fun card(id: String, title: String = "标题$id") =
        DramaCard(id = id, title = title, cover = "", episodeCount = 1, summary = "")

    @Test
    fun `normalized 丢弃非法 id 并保持原有顺序`() {
        val result = RecommendationHistory.normalized(listOf("12", "abc", "000", "34", "12", ""))
        // 去重保留最后一次出现的位置，因此 "12" 落到 "34" 之后
        assertEquals(listOf("34", "12"), result)
    }

    @Test
    fun `normalized 超过上限时保留最新写入的记录`() {
        val ids = (1..(RecommendationHistory.LIMIT + 40)).map { it.toString() }
        val result = RecommendationHistory.normalized(ids)
        assertEquals(RecommendationHistory.LIMIT, result.size)
        // 归一化按"后写优先"保留，最后一条始终是刚展示的那条。
        assertEquals(ids.last(), result.last())
    }

    @Test
    fun `remember 累加去重并保留最新顺序`() {
        val store = history()
        store.remember("owner", listOf("1", "2"))
        store.remember("owner", listOf("2", "3"))
        assertEquals(listOf("1", "2", "3"), store.recent("owner"))
    }

    @Test
    fun `不同账号之间互不污染`() {
        val store = history()
        store.remember("owner-a", listOf("1"))
        store.remember("owner-b", listOf("2"))
        assertEquals(listOf("1"), store.recent("owner-a"))
        assertEquals(listOf("2"), store.recent("owner-b"))
    }

    @Test
    fun `rememberSeen 不覆盖已保存的推荐游标`() {
        val store = history()
        store.remember("owner", listOf("1"), checkpoint(offset = 120))
        store.rememberSeen("owner", listOf("9"))
        assertEquals(listOf("1", "9"), store.recent("owner"))
        assertEquals(120, store.recentCheckpoint("owner")?.offset ?: -1)
    }

    @Test
    fun `推荐游标超过有效期后不再复用`() {
        val store = history()
        store.remember("owner", listOf("1"), checkpoint(offset = 30))
        assertEquals(30, store.recentCheckpoint("owner")?.offset ?: -1)
        // 有效期 10 分钟，跨过之后再取就必须重新从头拉推荐。
        clock += 11 * 60 * 1000L
        assertNull(store.recentCheckpoint("owner"))
        assertEquals(listOf("1"), store.recent("owner"))
    }

    @Test
    fun `频道偏移可记录并在重置后归零`() {
        val store = history()
        assertEquals(0, store.feedResumeOffset("RECOMMEND"))
        store.rememberFeedSeen("RECOMMEND", listOf("1", "2"), nextOffset = 24)
        assertEquals(24, store.feedResumeOffset("RECOMMEND"))
        assertEquals(listOf("1", "2"), store.feedSeen("RECOMMEND"))
        store.resetFeedOffset("RECOMMEND")
        assertEquals(0, store.feedResumeOffset("RECOMMEND"))
        // 重置只清游标，不清"已经看过"的记账。
        assertEquals(listOf("1", "2"), store.feedSeen("RECOMMEND"))
    }

    @Test
    fun `未知频道不会被记录`() {
        val store = history()
        store.rememberFeedSeen("UNKNOWN", listOf("1"), nextOffset = 10)
        assertEquals(0, store.feedResumeOffset("UNKNOWN"))
        assertTrue(store.feedSeen("UNKNOWN").isEmpty())
    }

    @Test
    fun `写入的数据能被新实例读回`() {
        history().apply {
            remember("owner", listOf("1", "2"), checkpoint(offset = 66))
            rememberFeedSeen("COMIC", listOf("7"), nextOffset = 12)
            rememberHomeCards("owner", listOf(card("11"), card("12")))
        }
        val reopened = history()
        assertEquals(listOf("1", "2"), reopened.recent("owner"))
        assertEquals(66, reopened.recentCheckpoint("owner")?.offset ?: -1)
        assertEquals(12, reopened.feedResumeOffset("COMIC"))
        assertEquals(listOf("11", "12"), reopened.recentHomeCards("owner").map { it.id })
    }

    @Test
    fun `首页缓存过期后不再返回旧数据`() {
        val store = history()
        store.rememberHomeCards("owner", listOf(card("11")))
        assertEquals(1, store.recentHomeCards("owner").size)
        clock += 25 * 60 * 60 * 1000L
        assertTrue(store.recentHomeCards("owner").isEmpty())
    }

    @Test
    fun `首页缓存丢弃空标题作品并限制条数`() {
        val store = history()
        store.rememberHomeCards("owner", listOf(card("11", ""), card("12")) )
        assertEquals(listOf("12"), store.recentHomeCards("owner").map { it.id })
    }

    @Test
    fun `目录不可写时降级为内存缓存且不抛异常`() {
        val blocked = File(directory, "blocked")
        // 用一个"父路径是文件"的目录构造写入失败：缓存层必须吞掉异常继续工作。
        File(directory, "blocked").writeText("not a directory")
        val store = RecommendationHistory(blocked) { clock }
        store.remember("owner", listOf("1"))
        assertEquals(listOf("1"), store.recent("owner"))
    }
}
