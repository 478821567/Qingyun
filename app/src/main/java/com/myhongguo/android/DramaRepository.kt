package com.myhongguo.android

import com.hongguo.account.protocol.RankBoard
import com.hongguo.account.protocol.RankPage
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.UpcomingRankPage
import com.hongguo.account.protocol.WebsiteCatalogClient
import com.hongguo.account.protocol.RelatedWorksClient
import com.hongguo.api.core.Safeguards
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import com.hongguo.api.service.Client
import com.hongguo.api.service.AppSource
import com.hongguo.api.service.PlaybackDevice
import com.hongguo.api.service.PublicEpisodeSource
import com.hongguo.api.service.Stream
import com.hongguo.api.service.ProgressiveMedia
import com.myhongguo.android.source.PlaybackProviders
import com.hongguo.api.util.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

data class DramaCard(
    val id: String,
    val title: String,
    val cover: String,
    val episodeCount: Int,
    val summary: String,
    val firstEpisodeVid: String = "",
    val commentCount: Long = 0,
)

data class Episode(val id: String, val index: Int, val title: String, val commentCount: Long = 0)

/**
 * 主线路取源偶发抖动（连接被重置、瞬时 5xx、风控短时拒绝）时，先原地短退避重试两次再滑官网兜底。
 * 实测大多数失败是一次抖动，重试一次就能续上，用户看不到兜底页，也省掉一次官网整链路请求。
 * 间隔刻意压得短（0.4s、0.9s）：这只是补抖动，不是硬撞风控。
 */
private val SOURCE_RETRY_DELAYS_MS = longArrayOf(400L, 900L)

/** 漫剧榜单通道不可用后，直接用分类落地页兜底的保持时长。 */
private const val COMIC_RANK_BACKOFF_MS = 5 * 60 * 1000L

/** Compact count formatter for vertical action rails (e.g. 856, 5.9万, 1.2亿); falls back to [fallback] when unavailable. */
internal fun formatRailCount(count: Long, fallback: String): String {
    if (count <= 0L) return fallback
    return when {
        count >= 100_000_000L -> {
            val tenths = (count + 5_000_000L) / 10_000_000L
            if (tenths % 10L == 0L) "${tenths / 10L}亿" else "${tenths / 10L}.${tenths % 10L}亿"
        }
        count >= 10_000L -> {
            val tenths = (count + 500L) / 1_000L
            if (tenths % 10L == 0L) "${tenths / 10L}万" else "${tenths / 10L}.${tenths % 10L}万"
        }
        else -> count.toString()
    }
}

/** One entry of the detail payload's celebrities list; upstream may omit any field. */
data class CastMember(
    val id: String,
    val name: String,
    val role: String,
    val avatar: String,
    val intro: String,
)

data class DramaDetail(
    val id: String,
    val title: String,
    val cover: String,
    val summary: String,
    val episodes: List<Episode>,
    /** Empty when the platform returns no cast data; the detail page hides the section then. */
    val cast: List<CastMember> = emptyList(),
    /** Official heat text from the detail payload, e.g. "红果热度值8480万". */
    val heatText: String = "",
    /** Numeric heat, shown when the text is absent. */
    val hotScore: Long = 0,
    /** Followers/favorites count from the detail payload. */
    val favorites: Long = 0,
    /** True for a running series, false for a completed series, null when unspecified. */
    val serializing: Boolean? = null,
    val updateFrequency: String = "",
)

data class DramaPage(
    val items: List<DramaCard>,
    val hasMore: Boolean,
    val nextOffset: Int,
    val retryNeeded: Boolean = false,
)
data class PreparedVideo(
    val episodeId: String,
    val path: String,
    val requestId: Long = 0,
    val session: ProgressiveMedia.Session? = null,
    val qualityLabel: String = "",
    /** 本次实际命中的取源线路展示名，例如 OOIUA；来自线路缓存或历史路径时为空。 */
    val providerLabel: String = "",
)

/** UI uses the on-device Java core directly; no localhost service is involved. */
class DramaRepository {
    /** 漫剧榜单通道最近一次失败的退避截止时间，期间直接走分类落地页兜底。 */
    @Volatile
    private var comicRankDownUntil = 0L

    /**
     * @param seenIds 回传上游 filter_ids 的已展示作品；跨启动恢复的本地记录也走这里，服务端去重后才不会
     *                重开应用又给同一批热榜剧。
     * @param localSeenIds 只用于本地兜底过滤的已展示作品，通常是当前列表的 id，避免服务端忽略 filter_ids
     *                     时同一屏出现重复卡片。
     */
    suspend fun discover(
        feed: HomeFeed,
        offset: Int,
        seenIds: List<String>,
        localSeenIds: List<String> = seenIds,
    ): DramaPage = runInterruptible(Dispatchers.IO) {
        val start = offset.coerceAtLeast(0)
        val seen = DiscoveryMapper.seenTail(seenIds)
        val localSeen = DiscoveryMapper.seenTail(localSeenIds)
        when (feed) {
            HomeFeed.RECOMMEND, HomeFeed.LIVE_ACTION -> {
                val page = Client.browsePage(
                    "short_play",
                    mapOf("sort" to "hot_score", "limit" to DiscoveryMapper.PAGE_SIZE.toString()),
                    seen,
                    start,
                )
                DiscoveryMapper.page(page.items, page.hasMore, page.nextSkip, start, localSeen)
            }
            HomeFeed.GUESS -> throw IllegalStateException("猜你喜欢由账号推荐流分页加载")
            HomeFeed.LATEST -> {
                val page = Client.latestPage("short_play", false, DiscoveryMapper.PAGE_SIZE, start == 0, seen, start)
                DiscoveryMapper.page(page.items, page.hasMore, page.nextSkip, start, localSeen)
            }
            HomeFeed.COMIC -> comicDiscover(start, seen, localSeen)
        }
    }

    /**
     * 漫剧频道数据。
     *
     * 榜单接口（bookmall/cell/change）在上游调整参数或节流时会整体报错，而此时
     * 分类落地页（distribution/category/landpage）仍然可用；为了让漫剧界面不至于
     * 直接变成「加载首页失败」，榜单失败或返回空时自动切换到漫剧分类落地页，
     * 并按热度排序保持原来的排位观感。失败后短时间内直接走兜底，避免每次都先
     * 等一次必败请求。
     */
    private fun comicDiscover(start: Int, seen: List<String>, localSeen: List<String>): DramaPage {
        val now = System.currentTimeMillis()
        if (now < comicRankDownUntil) return comicBrowse(start, seen, localSeen)
        val ranked = try {
            Client.rankPage("recommend", DiscoveryMapper.PAGE_SIZE, start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // 页面已离开或请求被取消时不兜底，直接把取消语义往上抛。
            if (Thread.currentThread().isInterrupted) throw error
            comicRankDownUntil = now + COMIC_RANK_BACKOFF_MS
            null
        }
        if (ranked != null && ranked.items.isNotEmpty()) {
            val page = DiscoveryMapper.page(ranked.items, ranked.hasMore, ranked.nextOffset, start, localSeen)
            // 榜单接口不支持 filter_ids：整页都可能落在本机已展示的剧上。此时改走能回传 filter_ids 的
            // 分类落地页补齐这一屏，漫剧栏才不会在同几部剧上空转。
            if (page.items.isNotEmpty()) return page
            val fresh = comicBrowse(start, seen, localSeen)
            if (fresh.items.isNotEmpty()) return fresh
            return page
        }
        comicRankDownUntil = now + COMIC_RANK_BACKOFF_MS
        return comicBrowse(start, seen, localSeen)
    }

    private fun comicBrowse(start: Int, seen: List<String>, localSeen: List<String>): DramaPage {
        val page = Client.browsePage(
            "comic_series",
            mapOf("sort" to "hot_score", "limit" to DiscoveryMapper.PAGE_SIZE.toString()),
            seen,
            start,
        )
        return DiscoveryMapper.page(page.items, page.hasMore, page.nextSkip, start, localSeen)
    }

    suspend fun filters(genre: String): List<FilterGroup> = runInterruptible(Dispatchers.IO) {
        DiscoveryMapper.filterGroups(Client.filters(genre))
    }

    suspend fun browse(selection: BrowseSelection, offset: Int, seenIds: List<String>): DramaPage =
        runInterruptible(Dispatchers.IO) {
            val start = offset.coerceAtLeast(0)
            val seen = DiscoveryMapper.seenTail(seenIds)
            val page = Client.browsePage(selection.genre, DiscoveryMapper.options(selection), seen, start)
            DiscoveryMapper.page(page.items, page.hasMore, page.nextSkip, start, seen)
        }

    suspend fun calendarPage(
        genre: String, recent14: Boolean, offset: Int, seenIds: List<String>,
    ): DramaPage =
        runInterruptible(Dispatchers.IO) {
            val page = Client.calendarPage(genre, recent14, DiscoveryMapper.PAGE_SIZE, seenIds, offset)
            DramaPage(DiscoveryMapper.cards(page.items), page.hasMore, page.nextSkip, page.retryNeeded)
        }

    suspend fun search(query: String, offset: Int): DramaPage = runInterruptible(Dispatchers.IO) {
        val page = Client.searchPage(query, 20, offset)
        val cards = page.items.mapNotNull { raw ->
            val item = Json.optObj(raw) ?: return@mapNotNull null
            val id = Json.optStr(item["series_id"], "")
            if (id.isBlank()) return@mapNotNull null
            DramaCard(
                id = id,
                title = Json.optStr(item["title"], "未命名短剧"),
                cover = Json.optStr(item["cover"], ""),
                episodeCount = Json.optInt(item["episode_cnt"], 0),
                summary = Json.optStr(item["abstract"], ""),
            )
        }
        DramaPage(cards, page.hasMore, page.nextSkip)
    }

    private val publicHttp by lazy { OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build() }
    private val relatedClient by lazy { RelatedWorksClient(publicHttp) }
    private val websiteClient by lazy { WebsiteCatalogClient(publicHttp) }

    suspend fun rank(board: RankBoard, page: Int): RankPage = runInterruptible(Dispatchers.IO) { websiteClient.rank(board, page) }

    internal suspend fun calendarUpcoming(page: Int): UpcomingRankPage =
        runInterruptible(Dispatchers.IO) { websiteClient.upcomingRank(page) }

    suspend fun actorRank(board: ActorRankBoard, cursor: ActorRankCursor?): ActorRankPage = runInterruptible(Dispatchers.IO) {
        ActorRankCatalog.page(board, cursor)
    }

    suspend fun suggestions(query: String): List<String> = runInterruptible(Dispatchers.IO) { websiteClient.suggestions(query) }

    suspend fun related(id: String): List<RelatedWork> = runInterruptible(Dispatchers.IO) { relatedClient.related(id) }

    /** 待上线作品的预计上线文案；查不到时为空。 */
    suspend fun upcomingRelease(work: RelatedWork): String = runInterruptible(Dispatchers.IO) {
        val release = Client.upcomingRelease(work.series.id, work.series.title) ?: return@runInterruptible ""
        releaseLabel(Json.optStr(release["text"], ""), Json.optLong(release["publish_at"], 0))
    }

    suspend fun details(card: DramaCard): DramaDetail = runInterruptible(Dispatchers.IO) {
        detail(card, Client.getEpisodes(card.id))
    }

    /** Refresh only the supplied series. Callers keep their local snapshot for missing IDs. */
    suspend fun refreshedDetails(cards: List<DramaCard>): Map<String, DramaDetail> {
        val validId = Regex("[0-9]{1,30}")
        val requests = cards.filter { validId.matches(it.id) }.distinctBy { it.id }
        val updated = linkedMapOf<String, DramaDetail>()
        for (batch in requests.chunked(Client.EPISODE_BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            try {
                runInterruptible(Dispatchers.IO) {
                    val response = Client.refreshEpisodesBatch(batch.map { it.id })
                    for (card in batch) {
                        val result = response[card.id] ?: continue
                        updated[card.id] = detail(card, result)
                    }
                }
            } catch (error: Safeguards.ApiError) {
                if (error !is Safeguards.UpstreamResponseError) break
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
            }
        }
        return updated
    }

    private fun detail(card: DramaCard, result: Map<String, Any>): DramaDetail {
        val meta = Json.optObj(result["meta"]) ?: emptyMap<String, Any>()
        val episodes = Json.optArr(result["episodes"]).mapNotNull { raw ->
            val item = Json.optObj(raw) ?: return@mapNotNull null
            val id = Json.optStr(item["vid"], "")
            if (id.isBlank()) return@mapNotNull null
            Episode(
                id = id,
                index = Json.optInt(item["index"], 0),
                title = Json.optStr(item["title"], ""),
                commentCount = Json.optLong(item["comment_count"], 0L),
            )
        }.sortedBy { it.index }
        if (episodes.isEmpty()) throw IOException("EMPTY_EPISODES")
        // Client normalizes celebrity rows to Chinese keys (演员/角色/头像/简介); upstream rows
        // carry the English names, so both spellings are accepted here.
        val cast = Json.optArr(meta["celebrities"]).mapNotNull { raw ->
            val item = Json.optObj(raw) ?: return@mapNotNull null
            val name = Json.optStr(item["nickname"], "").ifBlank { Json.optStr(item["演员"], "") }.trim()
            if (name.isBlank()) return@mapNotNull null
            CastMember(
                id = Json.optStr(item["celebrity_id"], name),
                name = name,
                role = Json.optStr(item["role_name"], "").ifBlank { Json.optStr(item["角色"], "") }.trim(),
                avatar = cleanUrl(Json.optStr(item["avatar"], "").ifBlank { Json.optStr(item["头像"], "") }),
                intro = Json.optStr(item["intro"], "").ifBlank { Json.optStr(item["简介"], "") }.replace(Regex("<[^>]+>"), "").trim(),
            )
        }
        return DramaDetail(
            id = card.id,
            title = Json.optStr(meta["title"], card.title),
            cover = Json.optStr(meta["cover"], card.cover),
            summary = Json.optStr(meta["abstract"], card.summary),
            episodes = episodes,
            cast = cast,
            heatText = Json.optStr(meta["heat_text"], "").trim(),
            hotScore = Json.optLong(meta["hot_score"], 0),
            favorites = Json.optLong(meta["followed_cnt"], 0),
            serializing = when (meta["status"]) {
                "连载中" -> true
                "完结" -> false
                else -> null
            },
            updateFrequency = Json.optStr(meta["update_frequency"], ""),
        )
    }

    /** Detail payloads escape separators; covers keep working after unescaping them. */
    private fun cleanUrl(value: String) = value.replace("\\/", "/").replace("\\u002F", "/").replace("&amp;", "&")

    suspend fun prepare(episode: Episode, seriesId: String, allowFallback: Boolean = true, quality: String = "",
                        progress: (String, Long, Long) -> Unit): PreparedVideo {
        val context = currentCoroutineContext()
        var allocated: ProgressiveMedia.Session? = null
        var handedOff = false
        try {
            val result = runInterruptible(Dispatchers.IO) {
                Stream.cachedPath(episode.id, quality)?.let { return@runInterruptible PreparedVideo(episode.id, it) }
                var opening = true
                val listener = object : Stream.Progress {
                    override fun update(stage: String, done: Long, total: Long) { progress(stage, done, total) }
                    override fun isCancelled(): Boolean = Thread.currentThread().isInterrupted || (opening && !context.isActive)
                }
                listener.update("resolving", 0, -1)
                // 主线路取源先原地短退避重试两次再滑官网兜底：只有“被明确拒绝”才不重试，
                // 其余瞬时失败补一次大多就能续上，用户看不到兜底页，也省一次官网整链路请求。
                fun <T> withSourceRetry(block: () -> T): T {
                    var attempt = 0
                    while (true) {
                        try {
                            return block()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            if (failure is AppSource.PlaybackRejectedException ||
                                attempt >= SOURCE_RETRY_DELAYS_MS.size || listener.isCancelled()) throw failure
                            try {
                                Thread.sleep(SOURCE_RETRY_DELAYS_MS[attempt])
                            } catch (interrupted: InterruptedException) {
                                Thread.currentThread().interrupt()
                                throw failure
                            }
                            attempt++
                        }
                    }
                }
                val routed = try {
                    withSourceRetry { PlaybackProviders.fetchRouted(episode.id, quality, seriesId) }
                } catch (failure: Exception) {
                    context.ensureActive()
                    if (quality.isEmpty() && failure !is CancellationException && !listener.isCancelled()) {
                        Stream.cachedLegacyAutomaticPath(episode.id)?.let { return@runInterruptible PreparedVideo(episode.id, it) }
                    }
                    throw failure
                }
                context.ensureActive()
                val track = routed.track
                val providerLabel = routed.providerLabel
                val qualityLabel = track.definition.orEmpty().takeUnless { it == "?" }.orEmpty()
                track.publicDurationSeconds?.let { duration ->
                    Stream.cachedPath(episode.id, quality, duration)?.let {
                        return@runInterruptible PreparedVideo(episode.id, it, qualityLabel = qualityLabel, providerLabel = providerLabel)
                    }
                }
                try {
                    allocated = ProgressiveMedia.open(track, listener)
                    opening = false
                    PreparedVideo(episode.id, "", session = allocated, qualityLabel = qualityLabel, providerLabel = providerLabel)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (unsupported: ProgressiveMedia.UnsupportedException) {
                    if (!allowFallback) throw unsupported
                    progress("compatibility", 0, -1)
                    val path = Stream.prepare(episode.id, quality, track, object : Stream.Progress {
                        override fun update(stage: String, done: Long, total: Long) { if (context.isActive) progress(stage, done, total) }
                        override fun isCancelled(): Boolean = !context.isActive || Thread.currentThread().isInterrupted
                    })
                    PreparedVideo(episode.id, path, qualityLabel = qualityLabel, providerLabel = providerLabel)
                }
            }
            handedOff = true
            return result
        } finally {
            if (!handedOff) allocated?.close()
        }
    }

    internal suspend fun prepareOfflineSource(episode: Episode, seriesId: String, quality: String, target: File,
                                              progress: (String, Long, Long) -> Unit) {
        val context = currentCoroutineContext()
        runInterruptible(Dispatchers.IO) {
            val listener = object : Stream.Progress {
                override fun update(stage: String, done: Long, total: Long) = progress(stage, done, total)
                override fun isCancelled(): Boolean = !context.isActive || Thread.currentThread().isInterrupted
            }
            if (Stream.copyCachedForDownload(episode.id, quality, null, target.toPath(), listener)) return@runInterruptible
            listener.update("resolving", 0, -1)
            val track = PlaybackProviders.fetch(episode.id, quality, seriesId)
            context.ensureActive()
            if (track.publicDurationSeconds == null ||
                !Stream.copyCachedForDownload(episode.id, quality, track.publicDurationSeconds, target.toPath(), listener)) {
                Stream.prepareForDownload(track, target.toPath(), listener)
            }
        }
    }

    suspend fun warmNext(video: PreparedVideo, onReader: (ProgressiveMedia.Reader?) -> Unit = {}) =
        warmRecommendation(video, 0L, onReader)

    /** Read a bounded range starting at the sync sample for the saved position, or at the start for a new episode. */
    internal suspend fun warmRecommendation(video: PreparedVideo, positionMs: Long, onReader: (ProgressiveMedia.Reader?) -> Unit) {
        val session = video.session ?: return
        runInterruptible(Dispatchers.IO) {
            session.newReader().use { reader ->
                onReader(reader)
                try {
                    val buffer = ByteArray(64 * 1024)
                    var position = previewWarmOffset(session, positionMs)
                    val limit = minOf(session.length(), position + 512L * 1024)
                    while (position < limit && !Thread.currentThread().isInterrupted) {
                        val count = reader.read(position, buffer, 0, minOf(buffer.size.toLong(), limit - position).toInt())
                        if (count <= 0) break
                        position += count
                    }
                } finally { onReader(null) }
            }
        }
    }
}

/** Never expose provider response bodies, signed URLs or device identifiers in UI. */
fun readableFailure(error: Throwable, action: String): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val hint = chain.joinToString(" ") { it.message.orEmpty() }.lowercase()
    // 上游自带文案只有“短且纯中文”才可以直接给用户看，其它一律换成固定人话，
    // 免得把接口名、状态码、英文键名这些技术原文推到播放页上。
    fun readableHint(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 40) return null
        if (text.any { ch -> ch.code < 128 && !ch.isWhitespace() && !ch.isDigit() }) return null
        return text
    }
    chain.firstNotNullOfOrNull { it as? NoNewRecommendationsException }?.let {
        return "推荐接口暂未返回新作品（最近已去重 ${it.remembered} 部），可稍后刷新，或切换其他分类继续发现。"
    }
    if (chain.any { it is PublicEpisodeSource.GuestUnavailableException }) {
        return "这集暂时取不到片源，可以稍后重试，或先看别的集。"
    }
    chain.filterIsInstance<PublicEpisodeSource.GuestPlaybackException>().firstOrNull()
        ?.let { readableHint(it.message) }?.let { return it }
    chain.firstNotNullOfOrNull { it as? AppSource.PlaybackRejectedException }?.let {
        return readableHint(it.message) ?: "播放服务暂时没响应，稍后重试即可。"
    }
    if (chain.any { it is AppSource.EmptyPlaybackResponseException }) {
        return "播放服务连续返回空响应，请稍后重试或选择其他集。"
    }
    val registration = chain.filterIsInstance<PlaybackDevice.RegistrationException>().firstOrNull()?.message
    return when {
        chain.any { it is UnknownHostException } -> "网络已切换，正在重连，请稍候。"
        chain.any { it is SocketTimeoutException } -> "网络已切换，正在重连，请稍候。"
        chain.any { it is SSLException } -> "安全连接失败，请检查网络和设备时间。"
        registration != null -> registration
        hint.contains("no space") || hint.contains("enospc") -> "设备存储空间不足，请清理空间后重试。"
        hint.contains("上游未返回数据") -> "内容服务暂未返回数据，请稍后重试。"
        hint.contains("empty_episodes") -> "暂时没有获取到可播放剧集，请稍后重试。"
        hint.contains("风控") || hint.contains("risk") || hint.contains("429") -> "片源服务暂时限制访问，请稍后重试。"
        hint.contains("bytevc2") -> "该集目前只有本机无法解码的 ByteVC2 片源，重试也无法播放，请选择其他集或稍后再试。"
        hint.contains("官网片源时长与完整分集不符") -> "官网返回的视频时长与本集不符，请选择其他集或稍后重试。"
        hint.contains("无直链") || hint.contains("video_model") || hint.contains("片源") -> "该集片源暂时不可用，可重试或选择其他集。"
        hint.contains("解密") || hint.contains("cenc") || hint.contains("decrypt") ||
            hint.contains("封装") || hint.contains("媒体校验") || hint.contains("密钥格式") ||
            hint.contains("媒体索引") || hint.contains("媒体样本") -> "该集媒体格式暂不支持，可重试或选择其他集。"
        else -> "${action}失败，正在重连，请稍候。"
    }
}
