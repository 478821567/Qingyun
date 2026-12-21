package com.myhongguo.android

import com.hongguo.account.protocol.GuessCheckpoint
import com.hongguo.account.protocol.GuessFeedClient
import com.hongguo.account.protocol.GuessFlow
import com.hongguo.api.util.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Bounded recent series IDs and a short-lived recommendation checkpoint per hashed owner. */
internal class RecommendationHistory(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Record(val ids: List<String>, val updatedAt: Long, val checkpoint: GuessCheckpoint?)
    private data class HomeCacheRecord(val cards: List<DramaCard>, val updatedAt: Long)
    private data class FeedSeenRecord(val ids: List<String>, val updatedAt: Long, val nextOffset: Int = 0)
    private val file = File(directory, "recommendations-v1.json")
    private val homeCacheFile = File(directory, "home-cache-v1.json")
    private val feedSeenFile = File(directory, "home-feeds-v1.json")
    private var records: MutableMap<String, Record>? = null
    private var homeCache: MutableMap<String, HomeCacheRecord>? = null
    private var feedSeen: MutableMap<String, FeedSeenRecord>? = null
    private var writable = true
    private var homeCacheWritable = true
    private var feedSeenWritable = true

    @Synchronized fun recent(owner: String): List<String> = load()[key(owner)]?.ids.orEmpty()

    @Synchronized fun recentCheckpoint(owner: String): GuessCheckpoint? {
        val record = load()[key(owner)] ?: return null
        val time = now()
        return record.checkpoint?.takeIf { record.updatedAt in 1..time && time - record.updatedAt < CHECKPOINT_TTL_MS }
    }

    @Synchronized fun remember(owner: String, ids: List<String>, checkpoint: GuessCheckpoint? = null) {
        val current = load()
        val ownerKey = key(owner)
        current[ownerKey] = Record(normalized(current[ownerKey]?.ids.orEmpty() + ids), now(), checkpoint?.validated())
        persist(current)
    }

    /**
     * 记下"已经看过"的作品但保留原有推荐游标：从真人剧 / 漫剧栏目点开的剧同样要从推荐流里排掉，
     * 而这条记录不该把 [GuessCheckpoint] 清空，否则重开应用后推荐流会白白从头再取一遍。
     */
    @Synchronized fun rememberSeen(owner: String, ids: List<String>) {
        if (ids.isEmpty()) return
        val current = load()
        val ownerKey = key(owner)
        val before = current[ownerKey]
        val merged = normalized(before?.ids.orEmpty() + ids)
        if (merged == before?.ids) return
        current[ownerKey] = Record(merged, now(), before?.checkpoint)
        persist(current)
    }

    /** 只保留最近更新的几个账号记录后落盘；写盘失败就降级成纯内存缓存，不影响推荐。 */
    private fun persist(current: MutableMap<String, Record>) {
        val keep = current.entries.sortedByDescending { it.value.updatedAt }.take(OWNER_KEEP).map { it.key }.toSet()
        current.keys.retainAll(keep)
        if (!writable) return
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("recommendations-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                buildMap {
                    put("ids", row.ids)
                    put("updated_at", row.updatedAt)
                    row.checkpoint?.let { put("checkpoint", it.toJson()) }
                }
            }))
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { /* Optional cache: continue recommending if storage is unavailable. */ }
        finally { temporary?.delete() }
    }

    /**
     * 首页各频道（真人剧 / 漫剧 / 推荐）近期已经展示过的作品。
     * 只在本机记账：刷新、翻页、重开应用时都能据此把看过的内容排到后面，不至于上滑几次全是同一批剧。
     */
    @Synchronized fun feedSeen(feed: String): List<String> = loadFeedSeen()[feed]?.ids.orEmpty()

    /** 该频道下次刷新该从第几条接着取：重开应用也接着上次的位置，不回头重复同一批剧。 */
    @Synchronized fun feedResumeOffset(feed: String): Int = loadFeedSeen()[feed]?.nextOffset ?: 0

    /** 记录这次展示的作品；[nextOffset] 传 0 表示下次从头开始（翻到底了就重来一轮）。 */
    @Synchronized fun rememberFeedSeen(feed: String, ids: List<String>, nextOffset: Int) {
        if (feed !in FEEDS) return
        val current = loadFeedSeen()
        val before = current[feed]
        val merged = normalized(before?.ids.orEmpty() + ids).takeLast(FEED_SEEN_LIMIT)
        val resume = if (nextOffset in 0..FEED_OFFSET_LIMIT) nextOffset else 0
        if (merged == before?.ids && resume == before?.nextOffset) return
        current[feed] = FeedSeenRecord(merged, now(), resume)
        if (!feedSeenWritable) return
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("home-feeds-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                mapOf("ids" to row.ids, "updated_at" to row.updatedAt, "next_offset" to row.nextOffset)
            }))
            Files.move(temporary.toPath(), feedSeenFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { /* Optional cache: keep showing the feed if storage is unavailable. */ }
        finally { temporary?.delete() }
    }

    /** 偏移已经探到内容池外面时归零，保证首页不会因为越界而空白。 */
    @Synchronized fun resetFeedOffset(feed: String) {
        val current = loadFeedSeen()
        val before = current[feed] ?: return
        if (before.nextOffset == 0) return
        rememberFeedSeen(feed, emptyList(), 0)
    }

    @Synchronized fun recentHomeCards(owner: String): List<DramaCard> {
        val record = loadHomeCache()[key(owner)] ?: return emptyList()
        val time = now()
        return if (record.updatedAt in 1..time && time - record.updatedAt < HOME_CACHE_TTL_MS) record.cards else emptyList()
    }

    @Synchronized fun rememberHomeCards(owner: String, cards: List<DramaCard>) {
        val cleaned = cards.asSequence()
            .filter { it.id.matches(NUMERIC_ID) && it.title.isNotBlank() }
            .distinctBy { it.id }
            .take(HOME_CACHE_LIMIT)
            .toList()
        if (cleaned.isEmpty()) return
        val current = loadHomeCache()
        val ownerKey = key(owner)
        current[ownerKey] = HomeCacheRecord(cleaned, now())
        val keep = current.entries.sortedByDescending { it.value.updatedAt }.take(8).map { it.key }.toSet()
        current.keys.retainAll(keep)
        if (!homeCacheWritable) return
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("home-cache-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                mapOf(
                    "updated_at" to row.updatedAt,
                    "cards" to row.cards.map { card ->
                        buildMap<String, Any> {
                            put("id", card.id)
                            put("title", card.title)
                            put("cover", card.cover)
                            put("episode_cnt", card.episodeCount)
                            put("summary", card.summary)
                            if (card.firstEpisodeVid.isNotBlank()) put("vid", card.firstEpisodeVid)
                        }
                    },
                )
            }))
            Files.move(temporary.toPath(), homeCacheFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { /* Optional startup cache: ignore IO failures. */ }
        finally { temporary?.delete() }
    }

    private fun loadHomeCache(): MutableMap<String, HomeCacheRecord> {
        homeCache?.let { return it }
        val loaded = linkedMapOf<String, HomeCacheRecord>()
        try {
            if (homeCacheFile.exists()) {
                require(homeCacheFile.length() <= 512 * 1024)
                val root = Json.parseObject(homeCacheFile.readText())
                require(root.size <= 8)
                root.forEach { (owner, value) ->
                    require(SHA256.matches(owner))
                    val row = Json.optObj(value) ?: error("Invalid home cache")
                    val cards = Json.optArr(row["cards"]).mapNotNull { raw ->
                        val item = Json.optObj(raw) ?: return@mapNotNull null
                        val id = Json.optStr(item["id"]).trim()
                        val title = Json.optStr(item["title"]).trim()
                        if (!id.matches(NUMERIC_ID) || title.isBlank()) return@mapNotNull null
                        val vid = Json.optStr(item["vid"]).trim().takeIf { it.matches(NUMERIC_ID) }.orEmpty()
                        DramaCard(
                            id = id,
                            title = title,
                            cover = Json.optStr(item["cover"]).trim(),
                            episodeCount = Json.optInt(item["episode_cnt"], 0).coerceAtLeast(0),
                            summary = Json.optStr(item["summary"]).trim(),
                            firstEpisodeVid = vid,
                        )
                    }.distinctBy { it.id }.take(HOME_CACHE_LIMIT)
                    loaded[owner] = HomeCacheRecord(cards, Json.optLong(row["updated_at"], 0))
                }
            }
        } catch (_: Exception) { loaded.clear(); homeCacheWritable = false }
        homeCache = loaded
        return loaded
    }

    private fun loadFeedSeen(): MutableMap<String, FeedSeenRecord> {
        feedSeen?.let { return it }
        val loaded = linkedMapOf<String, FeedSeenRecord>()
        try {
            if (feedSeenFile.exists()) {
                require(feedSeenFile.length() <= 256 * 1024)
                val root = Json.parseObject(feedSeenFile.readText())
                require(root.size <= FEEDS.size)
                root.forEach { (feed, value) ->
                    if (feed !in FEEDS) return@forEach
                    val row = Json.optObj(value) ?: return@forEach
                    val ids = normalized(Json.optArr(row["ids"]).filterIsInstance<String>()).takeLast(FEED_SEEN_LIMIT)
                    val nextOffset = Json.optLong(row["next_offset"], 0).toInt().let {
                        if (it in 0..FEED_OFFSET_LIMIT) it else 0
                    }
                    loaded[feed] = FeedSeenRecord(ids, Json.optLong(row["updated_at"], 0), nextOffset)
                }
            }
        } catch (_: Exception) { loaded.clear(); feedSeenWritable = false }
        feedSeen = loaded
        return loaded
    }

    private fun load(): MutableMap<String, Record> {
        records?.let { return it }
        val loaded = linkedMapOf<String, Record>()
        try {
            if (file.exists()) {
                require(file.length() <= 2 * 1024 * 1024)
                val root = Json.parseObject(file.readText())
                require(root.size <= 8)
                root.forEach { (owner, value) ->
                    require(SHA256.matches(owner))
                    val row = Json.optObj(value) ?: error("Invalid recommendation history")
                    loaded[owner] = Record(normalized(Json.optArr(row["ids"]).filterIsInstance<String>()),
                        Json.optLong(row["updated_at"], 0), readCheckpoint(row["checkpoint"]))
                }
            }
        } catch (_: Exception) { loaded.clear(); writable = false }
        records = loaded
        return loaded
    }

    private fun readCheckpoint(value: Any?): GuessCheckpoint? {
        val row = Json.optObj(value) ?: return null
        val session = row["session"] as? String ?: return null
        val offset = (row["offset"] as? Long)?.takeIf { it in 0..GuessFeedClient.MAX_OFFSET }?.toInt() ?: return null
        val cellId = row["cell_id"] as? String ?: return null
        val planId = row["plan_id"] as? String ?: return null
        val versionTag = row["version_tag"] as? String ?: return null
        val unsigned = row["unsigned"] as? Boolean ?: return null
        val deviceKey = row["device_key"] as? String ?: return null
        val records = row["rec_filter_info_list"] as? List<*> ?: return null
        if (records.size > MAX_FILTER_RECORDS) return null
        val raw = records.map { it as? String ?: return null }
        return GuessCheckpoint(session, offset, GuessFlow(cellId, planId, versionTag), unsigned, deviceKey, raw).validated()
    }

    private fun GuessCheckpoint.validated(): GuessCheckpoint? {
        if (session.isBlank() || session.length > MAX_TOKEN_LENGTH || session.any(Char::isISOControl) ||
            offset !in 0..GuessFeedClient.MAX_OFFSET ||
            !FLOW_ID.matches(flow.cellId) || !FLOW_ID.matches(flow.planId) ||
            flow.versionTag.length > MAX_TOKEN_LENGTH || flow.versionTag.any(Char::isISOControl) ||
            (deviceKey.isNotEmpty() && !SHA256.matches(deviceKey)) || pendingRecFilterInfo.size > MAX_FILTER_RECORDS) return null
        var filterBytes = 0
        for (raw in pendingRecFilterInfo) {
            if (raw.length > MAX_FILTER_BYTES - filterBytes) return null
            filterBytes += raw.toByteArray(Charsets.UTF_8).size
            if (filterBytes > MAX_FILTER_BYTES || runCatching { Json.optObj(Json.parse(raw)) }.getOrNull() == null) return null
        }
        return copy(pendingRecFilterInfo = pendingRecFilterInfo.toList())
    }

    private fun GuessCheckpoint.toJson() = mapOf(
        "session" to session,
        "offset" to offset,
        "cell_id" to flow.cellId,
        "plan_id" to flow.planId,
        "version_tag" to flow.versionTag,
        "unsigned" to unsigned,
        "device_key" to deviceKey,
        "rec_filter_info_list" to pendingRecFilterInfo,
    )

    private fun key(owner: String) = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        const val LIMIT = 540
        private const val OWNER_KEEP = 8
        private const val HOME_CACHE_LIMIT = 12
        // 每个频道记住最近约 20 屏的展示作品，够避重又不至于把内容池刷空。
        private const val FEED_SEEN_LIMIT = 360

        /** 每频道刷新偏移的上限：约 40 屏，再往后就没有可见收益，直接从头开始。 */
        private const val FEED_OFFSET_LIMIT = 720
        private val FEEDS = setOf("RECOMMEND", "LIVE_ACTION", "COMIC")
        private const val HOME_CACHE_TTL_MS = 24 * 60 * 60 * 1000L
        private const val CHECKPOINT_TTL_MS = 10 * 60 * 1000L
        private const val MAX_TOKEN_LENGTH = 4096
        private const val MAX_FILTER_RECORDS = 64
        private const val MAX_FILTER_BYTES = 16 * 1024
        private val FLOW_ID = Regex("[1-9][0-9]{0,29}")
        private val NUMERIC_ID = Regex("[0-9]{1,30}")
        private val SHA256 = Regex("[a-f0-9]{64}")

        fun normalized(ids: List<String>): List<String> = ids.asReversed().asSequence()
            .filter { it.matches(Regex("[0-9]{1,30}")) && it.any { digit -> digit != '0' } }
            .distinct().take(LIMIT).toList().asReversed()
    }
}
