// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.app.Application
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.protocol.RankBoard
import com.hongguo.account.protocol.RankEntry
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.RelatedWorks
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentPage
import com.myhongguo.android.comments.SeriesReviewApi
import com.myhongguo.android.comments.SeriesReviewPage
import com.myhongguo.android.danmaku.DanmakuPrefs
import com.myhongguo.android.danmaku.DanmakuSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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
import com.hongguo.account.refresh

/** 账号会话与 Tab 导航相关的 ViewModel 行为。 */
internal fun HongguoViewModel.onAccountSession(signedIn: Boolean) {
    if (!signedIn) librarySourceChosen = false
    if (!librarySourceChosen) mutableState.update { it.copy(library = it.library.copy(libraryCloud = signedIn)) }
}


/** Profile data may already be on disk while the recommendation owner is still unverified. */
internal suspend fun HongguoViewModel.awaitRecommendationAccount() {
    if (accounts.state.value.sessionStatus != AccountSessionStatus.RESTORING) return
    val settled = withTimeoutOrNull(4_000L) {
        accounts.state.first { it.sessionStatus != AccountSessionStatus.RESTORING }
    }
    if (settled != null) return
    // Leave the page usable on slow or failed restoration. A late result resumes this request;
    // retrying, switching feeds or clearing the ViewModel cancels this wait.
    mutableState.update { it.copy(home = FeedState(loaded = true, error = "账号恢复时间较长，正在等待验证")) }
    accounts.state.first { it.sessionStatus != AccountSessionStatus.RESTORING }
    mutableState.update { it.copy(home = FeedState(loading = true)) }
}

internal fun HongguoViewModel.onHomeCardViewed(cardId: String) {
    if (cardId.isBlank() || cardId == lastViewedHomeCardId) return
    lastViewedHomeCardId = cardId
    if (state.value.homeFeed != HomeFeed.GUESS) return
    val items = state.value.home.items
    if (items.size <= 1) return
    persistUnviewedHomeCache(accounts.ownerKey, items)
}

/** 首页试播区已经翻到那部剧了，把一次性跟随标记清掉。 */
internal fun HongguoViewModel.consumeFeedFollow() {
    if (state.value.feedFollowCardId != null) mutableState.update { it.copy(library = it.library.copy(feedFollowCardId = null)) }
}

internal fun HongguoViewModel.persistUnviewedHomeCache(owner: String?, items: List<DramaCard>) {
    if (items.isEmpty()) return
    val historyKey = runCatching { accounts.recommendationHistoryKey(owner) }.getOrNull() ?: return
    val viewedIdx = lastViewedHomeCardId?.let { id -> items.indexOfFirst { it.id == id } } ?: -1
    val toCache = if (viewedIdx in 0 until items.lastIndex) {
        items.drop(viewedIdx + 1)
    } else {
        items
    }.take(12)
    if (toCache.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
        recommendationHistory.rememberHomeCards(historyKey, toCache)
    }
}

internal fun HongguoViewModel.selectTab(tab: AppTab) = navigate(tab, rememberOrigin = true)

internal fun HongguoViewModel.openLibraryTab() = selectTab(state.value.settings.libraryTabOrder.defaultTab)

internal fun HongguoViewModel.navigate(tab: AppTab, rememberOrigin: Boolean) {
    if (tab != AppTab.HOME) {
        // The feed survives tab navigation. Keep its positions, but release media and pending loads.
        recommendationPreloads.clear()
        recentFeedPreviews.clearMedia()
        immersivePlayback.clear()
    }
    val enteringSearchFresh = rememberOrigin && tab == AppTab.SEARCH && state.value.tab != AppTab.SEARCH
    if (enteringSearchFresh) {
        searchOrigin = state.value.tab
        suggestionJob?.cancel()
        cancelSearch()
    }
    if (rememberOrigin && tab == AppTab.RANK && state.value.tab != AppTab.RANK) rankOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.NEW_DRAMA_CALENDAR && state.value.tab != AppTab.NEW_DRAMA_CALENDAR) calendarOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.ACCOUNT && state.value.tab != AppTab.ACCOUNT) {
        if (!(state.value.tab == AppTab.ACCOUNT_SETTINGS && accountSettingsOrigin == AppTab.ACCOUNT)) {
            accountOrigin = state.value.tab
        }
    }
    if (rememberOrigin && tab == AppTab.SETTINGS && state.value.tab != AppTab.SETTINGS) settingsOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.THEME_STYLE && state.value.tab != AppTab.THEME_STYLE) themeOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.PLAYBACK_SETTINGS && state.value.tab != AppTab.PLAYBACK_SETTINGS) playbackSettingsOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.ACCOUNT_SETTINGS && state.value.tab != AppTab.ACCOUNT_SETTINGS) {
        if (!(state.value.tab == AppTab.ACCOUNT && accountOrigin == AppTab.ACCOUNT_SETTINGS)) {
            accountSettingsOrigin = state.value.tab
        }
    }
    if (rememberOrigin && tab == AppTab.STORAGE_SETTINGS && state.value.tab != AppTab.STORAGE_SETTINGS) storageSettingsOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.DOWNLOADS && state.value.tab != AppTab.DOWNLOADS) downloadsOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.DOWNLOAD_SETTINGS && state.value.tab != AppTab.DOWNLOAD_SETTINGS) downloadSettingsOrigin = state.value.tab
    if (rememberOrigin && tab == AppTab.ABOUT && state.value.tab != AppTab.ABOUT) aboutOrigin = state.value.tab
    if (rememberOrigin && tab in setOf(AppTab.PLAY_HISTORY, AppTab.LOCAL_FAVORITES) && state.value.tab !in setOf(AppTab.PLAY_HISTORY, AppTab.LOCAL_FAVORITES)) myLibraryOrigin = state.value.tab
    if (rememberOrigin && tab.isLibrary && !state.value.tab.isLibrary && state.value.tab != AppTab.ACCOUNT) libraryOrigin = state.value.tab
    if (state.value.series.selectedCard != null) backToSearch()
    mutableState.update {
        if (enteringSearchFresh) {
            it.copy(
                tab = tab,
                search = it.search.copy(
                    query = "",
                    searchedQuery = "",
                    results = emptyList(),
                    suggestions = emptyList(),
                    searchError = null,
                    hasMore = false,
                    nextOffset = 0,
                ),
            )
        } else {
            it.copy(tab = tab)
        }
    }
    when (tab) {
        AppTab.HOME -> if (!state.value.home.loaded && !state.value.home.loading) refreshHome()
        AppTab.PLAY_HISTORY, AppTab.HISTORY, AppTab.FAVORITES, AppTab.OVERVIEW, AppTab.FOLLOWING -> {
            val account = accounts.state.value
            val now = android.os.SystemClock.elapsedRealtime()
            val cloudPage = tab == AppTab.FAVORITES && state.value.libraryCloud
            if (!cloudPage && account.sessionStatus == AccountSessionStatus.LOGGED_IN && !account.busy &&
                (account.profile?.id != lastLibraryRefreshOwner || now - lastLibraryRefreshAt >= 60_000)) {
                lastLibraryRefreshOwner = account.profile?.id
                lastLibraryRefreshAt = now
                accounts.refresh()
            }
        }
        AppTab.CATEGORY -> if (!state.value.category.loaded && !state.value.category.loading) {
            reloadFilters()
            applyBrowse()
        }
        else -> Unit
    }
}
