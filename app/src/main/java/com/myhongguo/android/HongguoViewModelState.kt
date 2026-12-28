package com.myhongguo.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal val mediaCleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@OptIn(ExperimentalCoroutinesApi::class)
internal val libraryPersistence = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

internal const val PERIODIC_CHECKPOINT_INTERVAL_MS = 10_000L
internal const val PERIODIC_CLOUD_REPORT_INTERVAL_MS = 15_000L

/** 下一集预取失败后的重试节奏：最多 4 次，间隔 4 秒（累计扛住约 16 秒的断网/换网，够走完一轮抖动）。 */
internal const val MAX_PREFETCH_RETRIES = 4
internal const val PREFETCH_RETRY_DELAY_MS = 4_000L

/** 片源获取的软提醒：超过这个时长仍未就绪，把状态文案换成"网络不稳，正在重试"，别让界面看起来在正常播放。 */
internal const val PREPARE_SOFT_NOTICE_MS = 12_000L

/** 片源获取的硬上限：内部取源重试最坏约 37 秒，40 秒兜底取消，回滚成可重试状态等亮屏自愈。 */
internal const val PREPARE_HARD_TIMEOUT_MS = 40_000L

/** 首页去重兜底：完整历史把内容池排空时，只保留最近这些已看作品再去重，避免首页空白。 */
internal const val RELAXED_FEED_FILTER = 36

/** 首页去重名额里留给其它频道的位置：真人剧 / 漫剧 / 推荐三栏的内容不再互相撞车。 */
internal const val CROSS_FEED_FILTER = 60

internal fun isPeriodicSaveDue(lastAtMs: Long, nowMs: Long, intervalMs: Long): Boolean =
    lastAtMs == 0L || nowMs < lastAtMs || nowMs - lastAtMs >= intervalMs

internal fun releaseSessionAsync(session: com.hongguo.api.service.ProgressiveMedia.Session?) {
    if (session == null) return
    mediaCleanup.launch { runCatching { session.close() } }
}

internal fun historyResume(episodes: List<Episode>, entry: LibraryEntry): HistoryResume? {
    val byId = episodes.indexOfFirst { it.id == entry.episodeId }
    val position = if (byId >= 0) byId else episodes.indexOfFirst { entry.episodeIndex > 0 && it.index == entry.episodeIndex }
    if (position < 0) return null
    if (!entry.completed) return HistoryResume(position, entry.positionMs, false)
    return HistoryResume((position + 1).coerceAtMost(episodes.lastIndex), 0, position == episodes.lastIndex)
}

internal enum class EpisodeWatchState {
    WATCHING, COMPLETED, PLAYING_AGAIN;

    fun onPlaying(): EpisodeWatchState = if (this == COMPLETED) PLAYING_AGAIN else this

    fun canResumeAt(positionMs: Long, durationMs: Long): Boolean =
        this == PLAYING_AGAIN && positionMs >= 0 && (durationMs <= 0 || positionMs < durationMs)
}

/** SETTINGS (软件设置), ABOUT (关于软件) and settings sub-pages have no bottom bar and return to their origin. */
enum class AppTab {
    HOME, CATEGORY, SEARCH, FAVORITES, MINE, HISTORY, ACCOUNT, SETTINGS, THEME_STYLE,
    PLAYBACK_SETTINGS, ACCOUNT_SETTINGS, STORAGE_SETTINGS, ABOUT, RANK, PLAY_HISTORY, LOCAL_FAVORITES,
    NEW_DRAMA_CALENDAR, OVERVIEW, FOLLOWING,
}

/** A library click can outlive its account's list. Only currently visible positions can be resumed. */
internal fun HongguoUiState.libraryResumeFor(cardId: String): LibraryEntry? =
    history.firstOrNull { it.card.id == cardId } ?: favorites.firstOrNull { it.card.id == cardId }
