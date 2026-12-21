package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书架、历史与追更的持久化边界：这里一旦回退，用户就会丢收藏或看到错位的播放进度，
 * 所以把合并、去重、占位标题回填和坏数据兜底都固定成测试。
 */
class LibraryCodecTest {
    private fun card(id: String, title: String = "剧名$id", episodeCount: Int = 12) = DramaCard(
        id = id,
        title = title,
        cover = "cover-$id",
        episodeCount = episodeCount,
        summary = "摘要$id",
    )

    private fun entry(
        id: String,
        updatedAt: Long,
        title: String = "剧名$id",
        positionMs: Long = 0,
        completed: Boolean = false,
    ) = LibraryEntry(
        card = card(id, title),
        episodeId = "ep-$id",
        episodeIndex = 1,
        positionMs = positionMs,
        updatedAt = updatedAt,
        completed = completed,
    )

    @Test
    fun `encode then decode keeps order and ids as strings`() {
        val snapshot = LibrarySnapshot(
            favorites = listOf(entry("9", updatedAt = 100)),
            history = listOf(entry("10", updatedAt = 200), entry("11", updatedAt = 150)),
        )

        val decoded = LibraryCodec.decode(LibraryCodec.encode(snapshot))

        assertEquals(listOf("10", "11"), decoded.history.map { it.card.id })
        assertEquals(listOf("9"), decoded.favorites.map { it.card.id })
        assertEquals(200L, decoded.history.first().updatedAt)
        assertEquals("ep-10", decoded.history.first().episodeId)
    }

    @Test
    fun `missing payload decodes to an empty library`() {
        assertEquals(LibrarySnapshot(), LibraryCodec.decode(null))
        assertEquals(LibrarySnapshot(), LibraryCodec.decode("   "))
    }

    @Test
    fun `unreadable payload never throws on the lenient path`() {
        assertEquals(LibrarySnapshot(), LibraryCodec.decode("{not-json"))
    }

    @Test
    fun `unknown storage version is rejected instead of silently resetting`() {
        val payload = """{"version":2,"favorites":[],"history":[]}"""

        assertThrows(IllegalArgumentException::class.java) { LibraryCodec.decodeChecked(payload) }
    }

    @Test
    fun `normalize keeps the newest copy of a card and its position`() {
        val clean = LibraryCodec.normalize(
            LibrarySnapshot(
                history = listOf(
                    entry("1", updatedAt = 100, positionMs = 10),
                    entry("1", updatedAt = 300, positionMs = 30),
                    entry("2", updatedAt = 200),
                ),
            ),
        )

        assertEquals(listOf("1", "2"), clean.history.map { it.card.id })
        assertEquals(30L, clean.history.first().positionMs)
    }

    @Test
    fun `favorite inherits playback position from history`() {
        val clean = LibraryCodec.normalize(
            LibrarySnapshot(
                favorites = listOf(entry("1", updatedAt = 100)),
                history = listOf(entry("1", updatedAt = 300, positionMs = 42, completed = true)),
            ),
        )

        assertEquals(42L, clean.favorites.single().positionMs)
        assertTrue(clean.favorites.single().completed)
    }

    @Test
    fun `placeholder title is replaced by an older real title`() {
        val merged = LibraryCodec.latestHistory(
            listOf(
                entry("1", updatedAt = 200, title = "剧集 1"),
                entry("1", updatedAt = 100, title = "真实剧名"),
            ),
        )

        assertEquals(1, merged.size)
        assertEquals("真实剧名", merged.single().card.title)
        assertEquals(200L, merged.single().updatedAt)
    }

    @Test
    fun `merged favorites report device and account sources separately`() {
        val merged = LibraryCodec.mergedFavorites(
            device = listOf(entry("1", updatedAt = 200), entry("2", updatedAt = 100)),
            cloud = listOf(entry("1", updatedAt = 300), entry("3", updatedAt = 50)),
        )

        assertEquals(listOf("1", "2", "3"), merged.map { it.entry.card.id })
        val shared = merged.first { it.entry.card.id == "1" }
        assertTrue(shared.onDevice)
        assertTrue(shared.inAccount)
        val localOnly = merged.first { it.entry.card.id == "2" }
        assertTrue(localOnly.onDevice)
        assertFalse(localOnly.inAccount)
        val cloudOnly = merged.first { it.entry.card.id == "3" }
        assertFalse(cloudOnly.onDevice)
        assertTrue(cloudOnly.inAccount)
    }

    @Test
    fun `history is capped so storage cannot grow without bound`() {
        val oversized = (1..(LibraryCodec.MAX_ENTRIES + 20)).map { index ->
            entry("card-$index", updatedAt = index.toLong())
        }

        val clean = LibraryCodec.normalize(LibrarySnapshot(history = oversized))

        assertEquals(LibraryCodec.MAX_ENTRIES, clean.history.size)
        assertEquals("card-${LibraryCodec.MAX_ENTRIES + 20}", clean.history.first().card.id)
    }
}
