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

internal fun HongguoViewModel.updateQuery(value: String) {
        if (value.isEmpty()) {
            suggestionJob?.cancel()
            cancelSearch()
            mutableState.update {
                it.copy(
                    query = "",
                    searchedQuery = "",
                    results = emptyList(),
                    suggestions = emptyList(),
                    searchError = null,
                    hasMore = false,
                    nextOffset = 0,
                )
            }
            return
        }
        mutableState.update { it.copy(query = value) }
        suggestionJob?.cancel()
        val query = value.trim()
        if (query.isEmpty() || query == state.value.searchedQuery) { mutableState.update { it.copy(suggestions = emptyList()) }; return }
        suggestionJob = viewModelScope.launch {
            delay(250)
            // Optional help while typing: a failure simply shows no suggestions.
            val rows = try { repository.suggestions(query) }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { emptyList() }
            if (state.value.query.trim() == query) mutableState.update { it.copy(suggestions = rows) }
        }
    }

internal fun HongguoViewModel.pickSuggestion(value: String) {
        suggestionJob?.cancel()
        mutableState.update { it.copy(query = value, suggestions = emptyList()) }
        search()
    }

internal fun HongguoViewModel.removeSearchHistory(term: String) {
        val next = state.value.searchHistory.filterNot { it == term }
        saveSearchHistory(preferences, next)
        mutableState.update { it.copy(searchHistory = next) }
    }

internal fun HongguoViewModel.clearSearchHistory() {
        saveSearchHistory(preferences, emptyList())
        mutableState.update { it.copy(searchHistory = emptyList()) }
    }

internal fun HongguoViewModel.search() {
        val query = state.value.query.trim()
        if (query.isEmpty()) return
        suggestionJob?.cancel()
        mutableState.update { it.copy(suggestions = emptyList()) }
        cancelSearch()
        cancelDetailAndMedia()
        val nextHistory = recordSearchHistory(state.value.searchHistory, query)
        saveSearchHistory(preferences, nextHistory)
        val version = ++searchVersion
        mutableState.update { it.copy(tab = AppTab.SEARCH, query = query, searchedQuery = query,
            searchHistory = nextHistory,
            results = emptyList(), searching = true, loadingMore = false, hasMore = false, nextOffset = 0,
            searchError = null, selectedCard = null, detail = null, reviewFirstPage = null, video = null, queuedNextVideo = null,
            preparing = false, playbackError = null, firstFrameRendered = false, playerOpen = false,
            detailReturnsToPlayer = false, lastTransitionAutomatic = false, offlinePlayback = false, sessionPlaybackSpeed = null) }
        searchJob = viewModelScope.launch {
            try {
                val page = repository.search(query, 0)
                if (version != searchVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update {
                    it.copy(results = page.items.distinctBy(DramaCard::id), searching = false,
                        hasMore = page.hasMore, nextOffset = page.nextOffset)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (version == searchVersion) mutableState.update {
                    it.copy(searching = false, searchError = readableFailure(error, "搜索"))
                }
            }
        }
    }

internal fun HongguoViewModel.loadMore() {
        val current = state.value
        if (current.searching || current.loadingMore || !current.hasMore || current.selectedCard != null) return
        val version = ++searchVersion
        mutableState.update { it.copy(loadingMore = true, searchError = null) }
        searchJob = viewModelScope.launch {
            try {
                val page = repository.search(current.searchedQuery, current.nextOffset)
                if (version != searchVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update {
                    val merged = (it.results + page.items).distinctBy(DramaCard::id)
                    it.copy(results = merged, loadingMore = false, nextOffset = page.nextOffset,
                        hasMore = page.hasMore && page.nextOffset > current.nextOffset && merged.size > it.results.size)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (version == searchVersion) mutableState.update {
                    it.copy(loadingMore = false, searchError = readableFailure(error, "加载更多"))
                }
            }
        }
    }

internal fun HongguoViewModel.cancelSearch() {
        ++searchVersion
        searchJob?.cancel()
        mutableState.update { it.copy(searching = false, loadingMore = false) }
    }

internal fun HongguoViewModel.backToSearch() {
        flushPendingPlaybackPosition()
        pendingLibrary = null
        pendingAutoPlay = false
        cancelDetailAndMedia()
        mutableState.update { it.copy(selectedCard = null, detail = null, loadingDetail = false, detailError = null, reviewFirstPage = null,
            preparing = false, video = null, queuedNextVideo = null, playbackError = null, episodePosition = -1,
            playbackStatus = "", firstFrameRendered = false, resumePlayWhenReady = true, playerOpen = false,
            detailReturnsToPlayer = false, playerReturnsToDetail = true, lastTransitionAutomatic = false, offlinePlayback = false,
            sessionPlaybackSpeed = null) }
    }
