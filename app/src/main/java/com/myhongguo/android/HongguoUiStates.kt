package com.myhongguo.android

import com.hongguo.account.protocol.RankBoard
import com.hongguo.account.protocol.RankEntry
import com.hongguo.account.protocol.RelatedWork
import com.myhongguo.android.comments.SeriesReviewPage
import com.myhongguo.android.danmaku.DanmakuSettings
import kotlinx.coroutines.flow.map

internal data class HistoryResume(val episodePosition: Int, val positionMs: Long, val seriesEnded: Boolean)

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
