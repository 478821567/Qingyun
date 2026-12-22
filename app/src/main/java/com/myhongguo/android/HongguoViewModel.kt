package com.myhongguo.android

import com.hongguo.account.protocol.RankBoard
import com.hongguo.account.protocol.RankEntry
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.RelatedWorks
import android.app.Application
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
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
import kotlinx.coroutines.withTimeoutOrNull
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountSessionStatus
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentPage
import com.myhongguo.android.comments.SeriesReviewApi
import com.myhongguo.android.comments.SeriesReviewPage
import com.myhongguo.android.danmaku.DanmakuPrefs
import com.myhongguo.android.danmaku.DanmakuSettings
import com.hongguo.account.refresh
import com.hongguo.account.restore

internal val mediaCleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@OptIn(ExperimentalCoroutinesApi::class)
internal val libraryPersistence = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

internal const val PERIODIC_CHECKPOINT_INTERVAL_MS = 10_000L
internal const val PERIODIC_CLOUD_REPORT_INTERVAL_MS = 15_000L

/** 下一集预取失败后的重试节奏：只重试 1 次，间隔 4 秒（网络抖动给一次机会，够用且不折腾）。 */
internal const val MAX_PREFETCH_RETRIES = 1
internal const val PREFETCH_RETRY_DELAY_MS = 4_000L

/** 首页去重兜底：完整历史把内容池排空时，只保留最近这些已看作品再去重，避免首页空白。 */
private const val RELAXED_FEED_FILTER = 36

/** 首页去重名额里留给其它频道的位置：真人剧 / 漫剧 / 推荐三栏的内容不再互相撞车。 */
private const val CROSS_FEED_FILTER = 60

internal fun isPeriodicSaveDue(lastAtMs: Long, nowMs: Long, intervalMs: Long): Boolean =
    lastAtMs == 0L || nowMs < lastAtMs || nowMs - lastAtMs >= intervalMs

internal fun releaseSessionAsync(session: com.hongguo.api.service.ProgressiveMedia.Session?) {
    if (session == null) return
    mediaCleanup.launch { runCatching { session.close() } }
}

internal data class HistoryResume(val episodePosition: Int, val positionMs: Long, val seriesEnded: Boolean)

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
    NEW_DRAMA_CALENDAR, DOWNLOADS, DOWNLOAD_SETTINGS, OVERVIEW, FOLLOWING,
}

data class FeedState(
    val items: List<DramaCard> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val error: String? = null,
    val loaded: Boolean = false,
)

/** 播放与外观设置域：仅在用户改设置时变化，与播放进度/榜单等高频状态解耦。 */
data class SettingsUiState(
    val autoPlayNext: Boolean = true,
    val autoPictureInPicture: Boolean = false,
    val backgroundPlayback: Boolean = false,
    val portraitImmersiveIdleSeconds: Int = PortraitImmersiveRules.DEFAULT_SECONDS,
    val sleepTimer: SleepTimerUiState = SleepTimerUiState(),
    val sleepTimerPauseToken: Int = 0,
    val playerNotice: String? = null,
    val playbackSpeed: Float = 1f,
    val sessionPlaybackSpeed: Float? = null,
    val playbackQuality: String = "",
    val playbackSource: String = com.myhongguo.android.source.PlaybackProviders.AUTO,
    val playerAspectMode: PlayerAspectMode = PlayerAspectMode.FIT,
    val danmaku: DanmakuSettings = DanmakuSettings(),
    val playerGestures: PlayerGestureSettings = PlayerGestureSettings(),
    val themeMode: ThemeMode? = null,
    val navBarStyle: NavBarStyle = NavBarStyle.CLASSIC,
    val libraryTabOrder: LibraryTabOrder = LibraryTabOrder.DEFAULT,
)

/** 搜索域：关键词、建议词、结果分页与历史记录，和整页其它状态解耦。 */
data class SearchUiState(
    val query: String = "",
    val searchedQuery: String = "",
    val results: List<DramaCard> = emptyList(),
    val searching: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val searchError: String? = null,
    val suggestions: List<String> = emptyList(),
    val searchHistory: List<String> = emptyList(),
)

/** 剧集详情域：选中卡片、详情数据、评价首屏与相关推荐，打开详情/播放时整体替换。 */
data class SeriesUiState(
    val selectedCard: DramaCard? = null,
    val detail: DramaDetail? = null,
    val loadingDetail: Boolean = false,
    val detailError: String? = null,
    val reviewFirstPage: SeriesReviewPage? = null,
    val related: List<RelatedWork> = emptyList(),
)

/** Rank / actor-rank browsing state. Kept in its own object so a rank refresh never touches page-wide fields. */

data class RankUiState(
    val rankBoard: RankBoard = RankBoard.ALL,
    val rankEntries: List<RankEntry> = emptyList(),
    val actorRankSelected: Boolean = false,
    val actorRankBoard: ActorRankBoard = ActorRankBoard.DRAMA_STARS,
    val actorRankEntries: List<ActorRankEntry> = emptyList(),
    val actorRankCursor: ActorRankCursor? = null,
    val rankPage: Int = 0,
    val rankTotalPages: Int = 0,
    val rankLoading: Boolean = false,
    val rankError: String? = null,
) {
    val hasMoreRanks: Boolean
        get() = if (actorRankSelected) actorRankCursor != null else rankPage < rankTotalPages
}

data class LibraryUiState(
    val favorites: List<LibraryEntry> = emptyList(),
    val chaseFavorites: List<ChaseFavorite> = favorites.map { ChaseFavorite(it, onDevice = true, inAccount = false) },
    val chaseFavoritesError: String? = null,
    val libraryError: String? = null,
    val history: List<LibraryEntry> = emptyList(),
    val historyOwnerId: String? = null,
    val following: List<FollowingEntry> = emptyList(),
    val followingReady: Boolean = false,
    val followingRefreshing: Boolean = false,
    val followingError: String? = null,
    val immersiveResume: LibraryEntry? = null,
    val feedFollowCardId: String? = null,
    val historyError: String? = null,
    val libraryCloud: Boolean = false,
)

/** 播放域：播放器句柄、准备进度、错误与各种入口返回标记，单独成域避免整页状态被高频播放更新带走。 */
data class PlaybackUiState(
    /** 当前播放集在 [series].detail 里的下标，-1 表示尚未定位。 */
    val episodePosition: Int = -1,
    val preparing: Boolean = false,
    val preparationStage: String = "",
    val preparationDone: Long = 0,
    val preparationTotal: Long = 0,
    val video: PreparedVideo? = null,
    /** Next sequential episode already resolved for seamless playback in the active ExoPlayer queue. */
    val queuedNextVideo: PreparedVideo? = null,
    val playbackError: String? = null,
    val playbackStatus: String = "",
    val firstFrameRendered: Boolean = false,
    val resumePositionMs: Long = 0,
    val playerOpen: Boolean = false,
    val offlinePlayback: Boolean = false,
    val activeDownloadId: String? = null,
    /** True when the latest episode change came from automatic连播 rather than a manual swipe or picker choice. */
    val lastTransitionAutomatic: Boolean = false,
    val episodeTransitionToken: Long = 0,
    /** The detail page was opened from the player's title: back returns to the player, which kept its episode. */
    val detailReturnsToPlayer: Boolean = false,
    /** Whether closing the player returns to the detail page (false when launched directly from feed/continue-watching). */
    val playerReturnsToDetail: Boolean = true,
    /** 播放中退出时回退到首页推荐；只对首页以外入口（历史/收藏/搜索/下载等）直接开播生效，默认关闭。 */
    val exitPlaybackToHome: Boolean = false,
    val resumePlayWhenReady: Boolean = true,
)

data class HongguoUiState(
    val tab: AppTab = AppTab.HOME,
    val accountPageVisit: Long = 0,
    val homeFeed: HomeFeed = HomeFeed.GUESS,
    val home: FeedState = FeedState(),
    val category: FeedState = FeedState(),
    val browseDraft: BrowseSelection = BrowseSelection(),
    val browseApplied: BrowseSelection = BrowseSelection(),
    val filterGroups: List<FilterGroup> = emptyList(),
    val filtersLoading: Boolean = false,
    val filtersError: String? = null,
    val series: SeriesUiState = SeriesUiState(),
    /** 榜单与演员榜共用一次加载状态，独立成一个域避免污染整页状态。 */
    val rank: RankUiState = RankUiState(),
    val search: SearchUiState = SearchUiState(),
    val settings: SettingsUiState = SettingsUiState(),
    val library: LibraryUiState = LibraryUiState(),
    val playback: PlaybackUiState = PlaybackUiState(),
) {
    val episodePosition get() = playback.episodePosition
    val preparing get() = playback.preparing
    val preparationStage get() = playback.preparationStage
    val preparationDone get() = playback.preparationDone
    val preparationTotal get() = playback.preparationTotal
    val video get() = playback.video
    val queuedNextVideo get() = playback.queuedNextVideo
    val playbackError get() = playback.playbackError
    val playbackStatus get() = playback.playbackStatus
    val firstFrameRendered get() = playback.firstFrameRendered
    val resumePositionMs get() = playback.resumePositionMs
    val playerOpen get() = playback.playerOpen
    val offlinePlayback get() = playback.offlinePlayback
    val activeDownloadId get() = playback.activeDownloadId
    val lastTransitionAutomatic get() = playback.lastTransitionAutomatic
    val episodeTransitionToken get() = playback.episodeTransitionToken
    val detailReturnsToPlayer get() = playback.detailReturnsToPlayer
    val playerReturnsToDetail get() = playback.playerReturnsToDetail
    val exitPlaybackToHome get() = playback.exitPlaybackToHome
    val resumePlayWhenReady get() = playback.resumePlayWhenReady
    val favorites get() = library.favorites
    val chaseFavorites get() = library.chaseFavorites
    val chaseFavoritesError get() = library.chaseFavoritesError
    val libraryError get() = library.libraryError
    val history get() = library.history
    val historyOwnerId get() = library.historyOwnerId
    val following get() = library.following
    val followingReady get() = library.followingReady
    val followingRefreshing get() = library.followingRefreshing
    val followingError get() = library.followingError
    val historyError get() = library.historyError
    val libraryCloud get() = library.libraryCloud
    val immersiveResume get() = library.immersiveResume
    val feedFollowCardId get() = library.feedFollowCardId

    val reviewCount: Int? get() = series.reviewFirstPage?.total
    /** 实际播放速率：会话锁定值优先于默认设置。 */
    val effectivePlaybackSpeed: Float get() = settings.sessionPlaybackSpeed ?: settings.playbackSpeed
    val holdPlaybackSpeed: Float get() = maxOf(3f, effectivePlaybackSpeed)
}

/** A library click can outlive its account's list. Only currently visible positions can be resumed. */
internal fun HongguoUiState.libraryResumeFor(cardId: String): LibraryEntry? =
    history.firstOrNull { it.card.id == cardId } ?: favorites.firstOrNull { it.card.id == cardId }

class HongguoViewModel(application: Application) : AndroidViewModel(application) {
    internal val repository = DramaRepository()
    internal val immersivePlayback = ImmersivePlaybackHandoff()
    internal val recentFeedPreviews = RecentFeedPreviews()
    internal var immersivePlaybackCardId: String? = null
    // 「播放退出回首页」只认历史相关入口：我的-继续观看、历史频道、我的-观看历史。
    internal var playbackFromWatchHistoryEntry = false

    /** 历史相关入口：我的-继续观看、历史频道、我的-观看历史。收藏、概览、追剧不算。 */
    internal fun isHistoryPlaybackTab(tab: AppTab) =
        tab == AppTab.MINE || tab == AppTab.HISTORY || tab == AppTab.PLAY_HISTORY
    internal val downloadManager by lazy { OfflineDownloadManager.get(application) }
    internal val library = LibraryStore(application, loadImmediately = false)
    internal val accounts = (application as HongguoApplication).accountRepository
    internal val episodeCommentAccount get() = accounts.state
    internal val episodeCommentOwner get() = accounts.ownerKey
    internal val preferences = application.getSharedPreferences(ThemePreferences.FILE, 0)
    // 旧版本允许「后台播放」与「返回桌面自动画中画」同时开启，两者抢同一路音频与前台服务，
    // 表现为返回桌面后只有后台听剧、不出小窗。启动时归一化一次：保留「后台播放」，关掉后者并写回，
    // 否则老用户升级后即使有了互斥逻辑，持久化里的双开会让它继续复现。
    internal val initialBackgroundPlayback = preferences.getBoolean("background_playback", false)
    internal val initialAutoPictureInPicture = preferences.getBoolean("auto_picture_in_picture", false).let { enabled ->
        if (!enabled || !initialBackgroundPlayback) enabled else {
            preferences.edit { putBoolean("auto_picture_in_picture", false) }
            false
        }
    }
    internal val mutableState = MutableStateFlow(HongguoUiState(
                search = SearchUiState(
            query = "",
            searchHistory = loadSearchHistory(preferences),
        ),
                settings = SettingsUiState(
            autoPlayNext = preferences.getBoolean("auto_play_next", true),
            autoPictureInPicture = initialAutoPictureInPicture,
            backgroundPlayback = initialBackgroundPlayback,
            portraitImmersiveIdleSeconds = PortraitImmersiveRules.normalize(
                preferences.getInt("portrait_immersive_idle_seconds", PortraitImmersiveRules.DEFAULT_SECONDS)),
            sleepTimer = SleepTimerUiState(
                finishCurrentEpisodeAfterCountdown = preferences.getBoolean("sleep_timer_finish_episode", true),
            ),
            playbackQuality = preferences.getString("playback_quality", "").orEmpty().takeIf { it in PlaybackQualities } ?: "",
            playbackSource = preferences.getString("playback_source", com.myhongguo.android.source.PlaybackProviders.AUTO)
                .orEmpty()
                .takeIf { it in com.myhongguo.android.source.PlaybackProviders.optionIds() } 
                ?: com.myhongguo.android.source.PlaybackProviders.AUTO,
            playerAspectMode = PlayerAspectMode.fromKey(preferences.getString("player_aspect_mode", null)),
            playbackSpeed = runCatching { preferences.getFloat("playback_speed", 1f) }.getOrDefault(1f)
                .takeIf { it in PlaybackSpeeds } ?: 1f,
            danmaku = DanmakuSettings(
                enabled = preferences.getBoolean("danmaku_enabled", true),
                // 屏占比现在按千分数落盘（200/250/333/500/1000），没存过时从旧的下标键换算。
                coverage = preferences.getInt("danmaku_coverage_permille", 0).let { permille ->
                    if (permille > 0) DanmakuPrefs.coverageFromPermille(permille)
                    else DanmakuPrefs.coverageFromLegacy(
                        preferences.getInt("danmaku_coverage", DanmakuPrefs.COVERAGE_LEGACY_DEFAULT))
                },
                font = preferences.getInt("danmaku_font", DanmakuPrefs.FONT_DEFAULT),
                opacity = preferences.getInt("danmaku_opacity", DanmakuPrefs.OPACITY_DEFAULT),
                effect = preferences.getInt("danmaku_effect", DanmakuPrefs.EFFECT_DEFAULT),
                speed = preferences.getInt("danmaku_speed", DanmakuPrefs.SPEED_DEFAULT),
                // 档位顺序改过（稀疏在前），旧键的值含义已不同，直接换新键从默认档开始。
                density = preferences.getInt("danmaku_density_v2", DanmakuPrefs.DENSITY_DEFAULT),
                blockedWords = DanmakuPrefs.decodeBlockedWords(preferences.getString("danmaku_blocked_words", null)),
            ).normalized(),
            playerGestures = loadPlayerGestures(),
            themeMode = ThemeMode.stored(preferences.getString(ThemePreferences.MODE, null),
                preferences.getBoolean(ThemePreferences.DARK_FOLLOWS_SYSTEM, false)),
            navBarStyle = NavBarStyle.resolve(preferences.getString(ThemePreferences.NAV_BAR_STYLE, null), SystemRom.isHyperOs),
            libraryTabOrder = LibraryTabOrder.fromKey(preferences.getString(ThemePreferences.LIBRARY_TAB_ORDER, null)),
        ),
                playback = PlaybackUiState(exitPlaybackToHome = preferences.getBoolean("exit_playback_to_home", false))
            ))
    val state = mutableState.asStateFlow()
    internal val follows = FollowingController(viewModelScope, mutableState, FollowingStore(application), repository) {
        accounts.state.value.profile?.id
    }
    internal var searchJob: Job? = null
    internal var detailJob: Job? = null
    internal var mediaJob: Job? = null
    internal var nextPreload: EpisodePreload? = null
    internal val recommendationPreloads = RecommendationPreloads(
        viewModelScope, repository::details, ::preparePreviewSource,
        warm = repository::warmRecommendation, release = ::releaseVideo,
        checkpointPosition = recentFeedPreviews::checkpointPosition,
    )
    internal var playerForeground = false
    internal var resumePreparationOnForeground = false
    internal var bufferReadyForPrefetch = false
    internal var prefetchAttemptedFor = -1L
    internal var prefetchRetryFor = -1L
    internal var prefetchRetryCount = 0
    internal var homeJob: Job? = null
    internal var lastViewedHomeCardId: String? = null
    internal var guessPager: GuessFeedPager? = null
    internal val recommendationHistory = RecommendationHistory(application.filesDir.resolve("recommendations"))
    internal val loadedRecommendationOwners = mutableSetOf<String>()
    internal var relatedJob: Job? = null
    internal var categoryJob: Job? = null
    internal var filtersJob: Job? = null
    internal var pendingLibrary: LibraryEntry? = null
    internal var pendingAutoPlay = false
    internal var detailHistoryOwner: String? = null
    internal data class AccountPlayback(
        val entry: LibraryEntry,
        val historyOwner: String?,
        val store: LibraryStore,
        val owner: String?,
        val offline: Boolean = false,
        var rendered: Boolean = false,
        var watchState: EpisodeWatchState = EpisodeWatchState.WATCHING,
        var durationMs: Long = 0,
        var lastPositionMs: Long = 0,
        var hasObservedPosition: Boolean = false,
        var hasPendingPersist: Boolean = false,
        var lastCheckpointAt: Long = 0,
        var lastCloudReportAt: Long = 0,
    )
    internal val accountPlaybacks = LinkedHashMap<Long, AccountPlayback>()
    internal var lastRenderedRequest: Long? = null
    internal data class AccountLibrary(
        val owner: String?, val history: List<LibraryEntry>, val favorites: List<LibraryEntry>,
        val historyError: String?, val favoritesError: String?,
    )
    internal var lastLibraryRefreshOwner: String? = null
    internal var lastLibraryRefreshAt = 0L
    @Volatile internal var searchVersion = 0
    @Volatile internal var detailVersion = 0
    @Volatile internal var mediaVersion = 0
    internal var requestCounter = 0L
    internal fun nextRequestId(): Long = ++requestCounter
    internal var homeVersion = 0
    internal var categoryVersion = 0
    internal var filtersVersion = 0
    internal var searchOrigin = AppTab.HOME
    internal var rankOrigin = AppTab.HOME
    internal var calendarOrigin = AppTab.HOME
    internal var librarySourceChosen = false
    internal var rankJob: Job? = null
    internal var rankVersion = 0L
    internal var suggestionJob: Job? = null
    internal var sleepTimerJob: Job? = null
    internal var playerNoticeJob: Job? = null
    internal var playerCurrentlyPlaying = false
    internal var accountOrigin = AppTab.MINE
    internal var libraryOrigin = AppTab.HOME
    internal var myLibraryOrigin = AppTab.MINE
    internal var settingsOrigin = AppTab.MINE
    internal var themeOrigin = AppTab.SETTINGS
    internal var playbackSettingsOrigin = AppTab.SETTINGS
    internal var accountSettingsOrigin = AppTab.SETTINGS
    internal var storageSettingsOrigin = AppTab.SETTINGS
    internal var downloadsOrigin = AppTab.MINE
    internal var downloadSettingsOrigin = AppTab.SETTINGS
    internal var aboutOrigin = AppTab.MINE

    internal suspend fun loadCalendarUpcoming(page: Int) = repository.calendarUpcoming(page)

    internal suspend fun loadCalendarPage(genre: String, recent14: Boolean, offset: Int, seenIds: List<String>): DramaPage =
        repository.calendarPage(genre, recent14, offset, seenIds)

    /** 播放历史 is a page of where it was opened from, so back returns there; it is not the 追剧 tab. */
    /** TV offers separate device and cloud shelves. */

    /** A signed-in account's records come first, until the user picks a source themself. Signing out resets this. */
    init {
        pruneLegacyResumePrefs()
        com.myhongguo.android.source.PlaybackProviders.applySelected(state.value.settings.playbackSource)
        viewModelScope.launch(Dispatchers.IO) { library.reload() }
        viewModelScope.launch {
            accounts.state.map { it.profile?.id }.distinctUntilChanged().collectLatest { owner ->
                follows.switchOwner(owner)
                if (state.value.series.selectedCard != null && detailHistoryOwner != owner) backToSearch()
                if (state.value.historyOwnerId != owner) {
                    clearRecommendationPreloads(includeSelected = true)
                    immersivePlayback.clear()
                    mutableState.update {
                        it.copy(library = it.library.copy(immersiveResume = null, history = emptyList(), chaseFavorites = emptyList(), historyError = null, chaseFavoritesError = null))
                    }
                }
                val personal = owner?.let { withContext(Dispatchers.IO) { library.forHistoryOwner(it) }.state } ?: flowOf(null)
                val accountLibrary = accounts.state.map {
                    AccountLibrary(it.profile?.id, it.history, it.favorites, it.historyError, it.favoritesError)
                }.distinctUntilChanged()
                combine(library.state, personal, accountLibrary) { device, scoped, account ->
                    Triple(device, scoped, account)
                }.collectLatest { (device, scoped, account) ->
                    if (account.owner == owner && accounts.state.value.profile?.id == owner) {
                        val (history, chaseFavorites) = withContext(Dispatchers.Default) {
                            LibraryCodec.mergedHistory(device, scoped, account.history) to
                                LibraryCodec.mergedFavorites(device.favorites, if (owner == null) emptyList() else account.favorites)
                        }
                        if (accounts.state.value.profile?.id == owner) {
                            mutableState.update {
                                val closing = it.immersiveResume
                                val synced = closing != null && history.any { entry ->
                                    entry.card.id == closing.card.id && (entry.updatedAt > closing.updatedAt ||
                                        (entry.episodeId == closing.episodeId && entry.positionMs == closing.positionMs &&
                                            entry.completed == closing.completed))
                                }
                                it.copy(library = it.library.copy(favorites = device.favorites, chaseFavorites = chaseFavorites, chaseFavoritesError = account.favoritesError.takeIf { owner != null }, history = history, historyOwnerId = owner, historyError = account.historyError, immersiveResume = closing?.takeUnless { synced }, libraryError = device.storageError ?: scoped?.storageError))
                            }
                            follows.markWatched(history)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            // Login, logout or switching account changes whose feed 猜你喜欢 shows.
            accounts.state.map { accounts.ownerKey }.distinctUntilChanged().collect { owner ->
                val pager = guessPager
                if (state.value.homeFeed == HomeFeed.GUESS && pager != null && pager.owner != owner) refreshHome()
            }
        }
        requestHome(append = false, readStartupCard = true)
    }

    fun selectHomeFeed(feed: HomeFeed) {
        if (state.value.homeFeed == feed && (state.value.home.loaded || state.value.home.loading)) return
        mutableState.update { it.copy(homeFeed = feed) }
        refreshHome()
    }

    fun refreshHome() = requestHome(false)
    fun loadMoreHome() = requestHome(true)

    fun retryHome() {
        if (state.value.home.loading || state.value.home.loadingMore) return
        requestHome(append = false, retry = true)
    }

    /**
     * 看过的剧同时记进推荐账本和三个首页频道的已看清单：重开应用后无论先落到真人剧、漫剧还是推荐，
     * 都不会再把同一部剧推到最前面；写推荐账本时保留原有 [com.hongguo.account.protocol.GuessCheckpoint]。
     */
    internal fun rememberWatchedDrama(seriesId: String) {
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
    internal fun crossFeedSeen(feedKey: String): List<String> {
        val others = mutableListOf<String>()
        HomeFeed.entries.forEach { feed ->
            if (feed.name != feedKey) others += recommendationHistory.feedSeen(feed.name)
        }
        return others.distinct().takeLast(CROSS_FEED_FILTER)
    }

    internal fun requestHome(append: Boolean, retry: Boolean = false, readStartupCard: Boolean = false) {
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
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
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
    internal fun deferSeen(items: List<DramaCard>, seen: List<String>): List<DramaCard> {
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
    internal suspend fun guessPage(append: Boolean, owner: String?, retryEmpty: Boolean): DramaPage {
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

    fun changeGenre(genre: String) {
        if (genre !in setOf("short_play", "comic_series", "ai_series")) return
        if (genre == state.value.browseDraft.genre) return
        mutableState.update { it.copy(browseDraft = BrowseSelection(genre), filterGroups = emptyList(), filtersError = null) }
        reloadFilters()
        applyBrowse()
    }

    fun selectFilter(key: String, value: String) {
        if (key !in setOf("theme", "setting", "background", "sort", "gender", "status", "days")) return
        mutableState.update {
            val options = it.browseDraft.options.toMutableMap()
            if (value.isBlank() || options[key] == value) options.remove(key) else options[key] = value
            it.copy(browseDraft = it.browseDraft.copy(options = options.toMap()))
        }
    }

    fun reloadFilters() {
        val genre = state.value.browseDraft.genre
        val version = ++filtersVersion
        filtersJob?.cancel()
        mutableState.update { it.copy(filtersLoading = true, filtersError = null) }
        filtersJob = viewModelScope.launch {
            try {
                val groups = repository.filters(genre)
                if (version != filtersVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update { it.copy(filterGroups = groups, filtersLoading = false) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (version == filtersVersion) mutableState.update { it.copy(filtersLoading = false,
                    filtersError = readableFailure(error, "获取筛选条件")) }
            }
        }
    }

    fun applyBrowse() {
        mutableState.update { it.copy(browseApplied = it.browseDraft.copy(options = it.browseDraft.options.toMap())) }
        requestBrowse(false)
    }

    fun resetBrowse() {
        mutableState.update { it.copy(browseDraft = BrowseSelection(it.browseDraft.genre)) }
        applyBrowse()
    }

    /** Drops unapplied filter choices (e.g. a filter sheet dismissed without 查看结果). */
    fun discardBrowseDraft() {
        mutableState.update {
            if (it.browseDraft == it.browseApplied) it
            else it.copy(browseDraft = it.browseApplied.copy(options = it.browseApplied.options.toMap()))
        }
    }

    fun loadMoreBrowse() {
        if (state.value.browseDraft != state.value.browseApplied) return
        requestBrowse(true)
    }

    internal fun requestBrowse(append: Boolean) {
        val current = state.value
        if (append && (current.category.loading || current.category.loadingMore || !current.category.hasMore)) return
        val version = ++categoryVersion
        categoryJob?.cancel()
        val previous = if (append) current.category else FeedState()
        val selection = current.browseApplied
        mutableState.update { it.copy(category = previous.copy(
                loading = !append,
                error = null,
                loadingMore = append,
            )) }
        categoryJob = viewModelScope.launch {
            try {
                val page = repository.browse(selection, if (append) previous.nextOffset else 0, previous.items.map { it.id })
                if (version != categoryVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update { it.copy(category = mergePage(previous, page, append)) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (version == categoryVersion) mutableState.update { it.copy(category = previous.copy(
                loading = false,
                loaded = true,
                error = readableFailure(error, "加载分类"),
                loadingMore = false,
            )) }
            }
        }
    }

    internal fun mergePage(previous: FeedState, page: DramaPage, append: Boolean): FeedState {
        val items = ((if (append) previous.items else emptyList()) + page.items).distinctBy { it.id }
        val advances = page.nextOffset > (if (append) previous.nextOffset else -1)
        val added = !append || items.size > previous.items.size
        return FeedState(items = items, hasMore = page.hasMore && advances && added,
            nextOffset = page.nextOffset, loaded = true)
    }

    /** Unified favorite toggle: guest writes locally; signed-in writes to cloud; removal clears both local and cloud. */
    fun toggleFavorite(card: DramaCard) {
        val detail = state.value.series.detail?.takeIf { it.id == card.id }
        val target = if (detail == null) card else cardFor(detail)
        val acc = accounts.state.value
        val owner = accounts.ownerKey
        val signedIn = acc.sessionStatus == AccountSessionStatus.LOGGED_IN && acc.profile != null && owner != null
        if (target.id in acc.favoriteUncertainIds) {
            if (signedIn) {
                accounts.resolveFavorite(target.id)
            } else {
                accounts.refresh()
            }
            return
        }
        val onDevice = state.value.favorites.any { it.card.id == target.id }
        val inAccount = state.value.historyOwnerId != null &&
            (acc.favorites.any { it.card.id == target.id } || target.id in acc.favoriteUncertainIds)
        if (onDevice || inAccount) {
            removeFavorite(target)
        } else if (signedIn) {
            accounts.setFavorite(target, add = true, expectedOwner = owner)
        } else {
            library.toggleFavorite(target)
        }
    }

    /** Removes a favorite from both device and signed-in account so no ghost copy remains. */
    fun removeFavorite(card: DramaCard) {
        val acc = accounts.state.value
        val owner = accounts.ownerKey
        val signedIn = acc.sessionStatus == AccountSessionStatus.LOGGED_IN && acc.profile != null && owner != null
        val onDevice = state.value.favorites.any { it.card.id == card.id }
        val inAccount = state.value.historyOwnerId != null &&
            (acc.favorites.any { it.card.id == card.id } || card.id in acc.favoriteUncertainIds)
        if (onDevice) library.removeFavorite(card.id)
        if (inAccount && signedIn) {
            if (card.id in acc.favoriteUncertainIds) accounts.resolveFavorite(card.id)
            else accounts.setFavorite(card, add = false, expectedOwner = owner)
        }
    }
    fun removeHistory(id: String) {
        val view = state.value
        if (view.historyOwnerId != accounts.state.value.profile?.id) return
        val entry = view.history.firstOrNull { it.card.id == id } ?: return
        recentFeedPreviews.forget(id)
        mutableState.update { it.copy(library = it.library.copy(immersiveResume = it.immersiveResume?.takeUnless { saved -> saved.card.id == id })) }
        library.forHistoryOwner(view.historyOwnerId).deleteHistory(entry)
    }
    fun reloadLibrary() {
        library.reload()
        val account = accounts.state.value
        account.profile?.id?.let { library.forHistoryOwner(it).reload() }
        if (account.profile != null && !account.busy) accounts.refresh()
    }
    /** Automatically refreshes cloud favorites when cached entries still hold placeholder IDs (`剧集 <id>`). */
    fun backfillPlaceholderFavoritesIfNeeded() {
        val account = accounts.state.value
        if (account.sessionStatus != AccountSessionStatus.LOGGED_IN || account.busy) return
        if (account.favorites.any { !it.hasKnownTitle || it.card.cover.isBlank() }) {
            accounts.refresh()
        }
    }
    fun clearFavorites() = library.clearFavorites()
    fun removeLocalFavorite(id: String) = library.removeFavorite(id)
    fun clearHistory() {
        val view = state.value
        if (view.historyOwnerId != accounts.state.value.profile?.id) return
        recentFeedPreviews.clear()
        mutableState.update { it.copy(library = it.library.copy(immersiveResume = null)) }
        library.forHistoryOwner(view.historyOwnerId).clearHistory(view.history)
    }
    fun openLibrary(entry: LibraryEntry) {
        val view = state.value
        if (view.historyOwnerId != accounts.state.value.profile?.id) return
        val resume = view.libraryResumeFor(entry.card.id)
        // 历史相关入口才置标记：我的-继续观看、历史频道、我的-观看历史；收藏/概览/云端库不算。
        openDramaInternal(entry.card, resume, returnsToDetail = resume == null,
            fromWatchHistoryEntry = isHistoryPlaybackTab(view.tab))
    }

    fun toggleFollowing(detail: DramaDetail) = follows.toggle(detail)
    fun removeFollowing(ids: Set<String>) = follows.remove(ids)
    fun restoreFollowing(ownerId: String?, entries: List<FollowingEntry>) = follows.restore(ownerId, entries)
    fun refreshFollowing(force: Boolean = false) = follows.refresh(force)

    fun playFromLibrary(card: DramaCard) {
        val view = state.value
        if (view.historyOwnerId != accounts.state.value.profile?.id) return
        // The follow button promises episode 1 after history is cleared. Ignore stale favorite checkpoints.
        val resume = view.history.firstOrNull { it.card.id == card.id } ?: LibraryEntry(card, episodeIndex = 1)
        // 首页历史频道的卡片走这里；概览「在追」与追剧列表复用同一方法，但不算历史入口。
        openDramaInternal(card, resume, autoPlay = true, returnsToDetail = false,
            fromWatchHistoryEntry = view.tab == AppTab.HISTORY)
    }

    internal suspend fun libraryEpisodes(card: DramaCard): DramaDetail {
        val owner = state.value.historyOwnerId
        return repository.details(card).also {
            if (owner == state.value.historyOwnerId) follows.updateDetail(it)
        }
    }

    internal fun playLibraryEpisode(card: DramaCard, detail: DramaDetail, selected: Int) {
        val view = state.value
        if (card.id != detail.id || selected !in detail.episodes.indices ||
            view.historyOwnerId != accounts.state.value.profile?.id) return
        val resume = view.history.firstOrNull { it.card.id == card.id }
        val checkpoint = resume?.let { historyResume(detail.episodes, it) }
        val position = checkpoint?.takeIf { it.episodePosition == selected }?.positionMs ?: 0L
        openPreparedDrama(card, detail, selected, resume = resume, positionOverrideMs = position)
    }

    internal fun preloadRecommended(card: DramaCard?) {
        val current = state.value
        val owner = accounts.state.value.profile?.id
        if (card == null || current.tab != AppTab.HOME ||
            current.homeFeed != HomeFeed.GUESS || current.series.selectedCard != null || current.playerOpen ||
            owner != current.historyOwnerId || current.home.items.none { it.id == card.id }) return
        val resume = immersiveHistoryFor(card.id)
        if (recentFeedPreviews.contains(card, owner, current.settings.playbackQuality, resume)) return
        recommendationPreloads.request(card, owner, current.settings.playbackQuality, resume)
    }

    internal fun clearRecommendationPreloads(includeSelected: Boolean = false) {
        recommendationPreloads.clear(if (includeSelected) null else state.value.series.selectedCard?.id)
        if (includeSelected) recentFeedPreviews.clear()
    }

    override fun onCleared() {
        clearRecommendationPreloads(includeSelected = true)
        flushPendingPlaybackPosition()
        cancelSearch()
        cancelDetailAndMedia()
        homeJob?.cancel()
        categoryJob?.cancel()
        filtersJob?.cancel()
        super.onCleared()
    }
}

private const val PREF_SEARCH_HISTORY = "search_history"
private const val MAX_SEARCH_HISTORY = 15

internal fun recordSearchHistory(existing: List<String>, query: String): List<String> {
    val clean = query.trim().take(80)
    if (clean.isEmpty()) return existing
    return (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_SEARCH_HISTORY)
}

private fun loadSearchHistory(prefs: android.content.SharedPreferences): List<String> {
    val raw = prefs.getString(PREF_SEARCH_HISTORY, null)
    if (!raw.isNullOrBlank()) {
        val decoded = runCatching {
            val array = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optString(i, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }.take(MAX_SEARCH_HISTORY)
        }.getOrDefault(emptyList())
        if (decoded.isNotEmpty()) return decoded
    }
    val legacy = prefs.getString("last_query", "").orEmpty().trim()
    return if (legacy.isNotEmpty()) listOf(legacy) else emptyList()
}

internal fun saveSearchHistory(prefs: android.content.SharedPreferences, history: List<String>) {
    val array = org.json.JSONArray()
    history.take(MAX_SEARCH_HISTORY).forEach { array.put(it) }
    prefs.edit {
        putString(PREF_SEARCH_HISTORY, array.toString())
        remove("last_query")
    }
}
