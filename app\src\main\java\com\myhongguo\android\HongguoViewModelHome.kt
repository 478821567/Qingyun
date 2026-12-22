package com.myhongguo.android

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.refresh
import com.hongguo.account.restore
import com.myhongguo.android.danmaku.DanmakuPrefs
import com.myhongguo.android.danmaku.DanmakuSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首页与猜你喜欢：频道切换、分页、去重与本地缓存回填。
 */

/**
 * 首页与猜你喜欢：频道切换、分页、去重与本地缓存回填。
 */

    internal fun HongguoViewModel.selectHomeFeed(feed: HomeFeed) {
        if (state.value.homeFeed == feed && (state.value.home.loaded || state.value.home.loading)) return
        mutableState.update { it.copy(homeFeed = feed) }
        refreshHome()
    }

    internal fun HongguoViewModel.refreshHome() = requestHome(false)
    internal fun HongguoViewModel.loadMoreHome() = requestHome(true)

    internal fun HongguoViewModel.retryHome() {
        if (state.value.home.loading || state.value.home.loadingMore) return
        requestHome(append = false, retry = true)
    }

    /**
     * 看过的剧同时记进推荐账本和三个首页频道的已看清单：重开应用后无论先落到真人剧、漫剧还是推荐，
     * 都不会再把同一部剧推到最前面；写推荐账本时保留原有 [com.hongguo.account.protocol.GuessCheckpoint]。
     */
    internal fun HongguoViewModel.rememberWatchedDrama(seriesId: String) {
        if (seriesId.isEmpty() || !seriesId.all { it in '0'..'9' }) return
        val owner = accounts.ownerKey
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                recommendationHistory.rememberSeen(accounts.recommendationHistoryKey(owner), listOf(seriesId))
                HomeFeed.entries.forEach { feed ->
                    // 已记录过的频道按原偏移原样写回，只追加这一部已看作品，不影响续位。
                    recommendationHistory.rememberFeedSeen(
                        feed.name, listOf(seriesId), recommendationHistory.feedResumeOffset(feed.name),
                    )
                }
            }
        }
    }

    /** 另外两个首页频道最近展示过的作品：一栏看过的剧不在另一栏重复出现。 */
    internal fun HongguoViewModel.crossFeedSeen(feedKey: String): List<String> {
        val others = mutableListOf<String>()
        HomeFeed.entries.forEach { feed ->
            if (feed.name != feedKey) others += recommendationHistory.feedSeen(feed.name)
        }
        return others.distinct().takeLast(CROSS_FEED_FILTER)
    }

    internal fun HongguoViewModel.requestHome(append: Boolean, retry: Boolean = false, readStartupCard: Boolean = false) {
        val current = state.value
        val guess = current.homeFeed == HomeFeed.GUESS
        if (append && (current.home.loading || current.home.loadingMore || !current.home.hasMore)) return
        val ownerAtRequest = if (guess) accounts.ownerKey else null
        val samePager = guessPager?.let { it.owner == ownerAtRequest } == true
        val continuing = append && (!guess || samePager)
        if (!continuing) clearRecommendationPreloads(includeSelected = true)
        // A failed first page can leave a playable cached card. Keep it visible through a retry.
        val keepFirst = retry && guess && samePager && current.home.items.isNotEmpty() && !current.home.hasMore
        val previous = if (continuing || keepFirst) current.home else FeedState()
        val retryEmpty = retry && current.home.items.isEmpty()
        val version = ++homeVersion
        homeJob?.cancel()
        mutableState.update { it.copy(home = previous.copy(
                loading = !continuing,
                error = null,
                loadingMore = continuing,
            )) }
        homeJob = viewModelScope.launch {
            var owner = ownerAtRequest
            var firstCard = if (keepFirst) previous.items.first() else null
            // 首页三个频道各自记近期待过的作品和下次该接着取的位置：请求前取一次快照，成功后就地追加。
            val feedKey = current.homeFeed.name
            val seenBefore = if (guess) emptyList() else
                withContext(Dispatchers.IO) { recommendationHistory.feedSeen(feedKey) }
            val resumeOffset = if (guess) 0 else
                withContext(Dispatchers.IO) { recommendationHistory.feedResumeOffset(feedKey) }
            val otherSeen = if (guess) emptyList() else
                withContext(Dispatchers.IO) { crossFeedSeen(feedKey) }
            val home = try {
                val page = if (guess) {
                    awaitRecommendationAccount()
                    owner = accounts.ownerKey
                    if (owner != ownerAtRequest && previous.items.isNotEmpty()) {
                        refreshHome()
                        return@launch
                    }
                    if (readStartupCard) {
                        val historyKey = accounts.recommendationHistoryKey(owner)
                        firstCard = withContext(Dispatchers.IO) { recommendationHistory.recentHomeCards(historyKey).firstOrNull() }
                        if (owner != accounts.ownerKey) {
                            requestHome(append = false, readStartupCard = true)
                            return@launch
                        }
                        firstCard?.let { card ->
                            // The first network page owns pagination. The cached card is already playable.
                            mutableState.update { it.copy(home = FeedState(items = listOf(card), loading = true)) }
                        }
                    }
                    guessPage(continuing, owner, retryEmpty)
                } else {
                    // 刷新接着上次的位置往下取，同时把本机记录的近期已展示作品回传给上游 filter_ids：
                    // 服务端先按已看去重，重开应用、下拉刷新都不会又拿到同一批热榜剧；
                    // 本地过滤只用当前列表，避免整屏都算看过而刷出空白页。
                    val start = if (continuing) previous.nextOffset else resumeOffset
                    val localSeen = previous.items.map { it.id }
                    // 服务端 filter_ids 只有约 180 个位置：本频道最近 120 条 + 其它频道最近 60 条，
                    // 三栏内容互相不撞车，同时保留足够历史继续往下刷。
                    val crossSeen = otherSeen + seenBefore.takeLast(DiscoveryMapper.SEEN_LIMIT - CROSS_FEED_FILTER)
                    val filterSeen = if (continuing) localSeen else localSeen + crossSeen
                    var loaded = repository.discover(current.homeFeed, start, filterSeen, localSeen)
                    if (!continuing && loaded.items.isEmpty()) {
                        // 偏移探到内容池外面了：从头重取一次，首页不能因此空着。
                        if (start > 0) {
                            withContext(Dispatchers.IO) { recommendationHistory.resetFeedOffset(feedKey) }
                            loaded = repository.discover(current.homeFeed, 0, filterSeen, localSeen)
                        }
                        if (loaded.items.isEmpty()) {
                            // 完整历史把内容池排得太狠时，只保留最近少量已看去重，宁可少量重复也不给空首页。
                            loaded = repository.discover(
                                current.homeFeed, 0, seenBefore.takeLast(RELAXED_FEED_FILTER), localSeen,
                            )
                        }
                    }
                    loaded
                }
                val fresh = mergePage(previous, page, continuing)
                val merged = firstCard?.let { card -> fresh.copy(items = listOf(card) + fresh.items.filterNot { it.id == card.id }) } ?: fresh
                if (guess) merged else merged.copy(items = deferSeen(merged.items, seenBefore))
            } catch (error: CancellationException) { throw error } catch (error: Exception) {
                previous.copy(
                items = firstCard?.let { listOf(it) } ?: previous.items,
                loading = false,
                loaded = true,
                error = readableFailure(error, if (guess) "加载推荐" else "加载首页"),
                loadingMore = false,
            )
            }
            if (version != homeVersion || !currentCoroutineContext().isActive) return@launch
            if (guess && owner != accounts.ownerKey) refreshHome()
            else {
                mutableState.update { it.copy(home = home) }
                if (guess && home.error == null && home.items.isNotEmpty()) {
                    persistUnviewedHomeCache(owner, home.items)
                }
                // 只记当前频道这次真正展示出来的作品，下一次刷新/翻页它们就排到后面；翻到底了就从头再来。
                if (!guess && home.error == null && home.items.isNotEmpty()) {
                    val ids = home.items.map { it.id }
                    val next = if (home.hasMore) home.nextOffset else 0
                    withContext(Dispatchers.IO) { recommendationHistory.rememberFeedSeen(feedKey, ids, next) }
                }
            }
        }
    }

    /**
     * 把近期已经展示过的作品按原顺序沉到后面，没看过的留在顶部。
     * 只重排不删除：内容池枯竭时也不会出现空白页，用户先看到的永远是新的。
     */
    internal fun HongguoViewModel.deferSeen(items: List<DramaCard>, seen: List<String>): List<DramaCard> {
        if (seen.isEmpty() || items.isEmpty()) return items
        val seenIds = seen.toHashSet()
        val fresh = ArrayList<DramaCard>(items.size)
        var repeated: ArrayList<DramaCard>? = null
        for (card in items) {
            if (card.id in seenIds) (repeated ?: ArrayList<DramaCard>().also { repeated = it }) += card else fresh += card
        }
        val rest = repeated ?: return items
        fresh += rest
        return fresh
    }

    /** Signed in: the account's own feed; otherwise the anonymous one. A changed owner restarts the round. */
    internal suspend fun HongguoViewModel.guessPage(append: Boolean, owner: String?, retryEmpty: Boolean): DramaPage {
        val pager = guessPager?.takeIf { it.owner == owner && (append || (retryEmpty && it.canRetryEmptyPage)) }
            ?: run {
                val previous = guessPager
                val historyKey = accounts.recommendationHistoryKey(owner)
                val firstLoadForOwner = loadedRecommendationOwners.add(historyKey)
                val activeCheckpoint = previous?.takeIf { it.owner == owner }?.activeCheckpoint()
                GuessFeedPager(
                    owner = owner,
                    fetch = accounts::recommendations,
                    previous = previous,
                    history = recommendationHistory,
                    historyKey = historyKey,
                    restoreCheckpoint = firstLoadForOwner,
                    initialCheckpoint = activeCheckpoint,
                    pullRefresh = !firstLoadForOwner,
                    fallbackOldestOnEmpty = true,
                    onImpressions = { impressionOwner, impressions ->
                        viewModelScope.launch { accounts.reportRecommendationImpressions(impressionOwner, impressions) }
                    },
                ).also { guessPager = it }
            }
        val page = pager.next(autoContinueEmpty = !append && !retryEmpty)
        if (!append && page.items.isEmpty() && pager.rememberedCount > 0)
            throw NoNewRecommendationsException(pager.rememberedCount)
        return page
    }
