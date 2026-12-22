package com.myhongguo.android

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun HongguoViewModel.updateQuery(value: String) {
        if (value.isEmpty()) {
            suggestionJob?.cancel()
            cancelSearch()
            mutableState.update {
                it.copy(
                search = it.search.copy(query = "", searchedQuery = "", results = emptyList(), suggestions = emptyList(), searchError = null, hasMore = false, nextOffset = 0),
            )
            }
            return
        }
        mutableState.update { it.copy(
                search = it.search.copy(query = value),
            ) }
        suggestionJob?.cancel()
        val query = value.trim()
        if (query.isEmpty() || query == state.value.search.searchedQuery) { mutableState.update { it.copy(
                search = it.search.copy(suggestions = emptyList()),
            ) }; return }
        suggestionJob = viewModelScope.launch {
            delay(250)
            // Optional help while typing: a failure simply shows no suggestions.
            val rows = try { repository.suggestions(query) } catch (error: CancellationException) { throw error } catch (_: Exception) { emptyList() }
            if (state.value.search.query.trim() == query) mutableState.update { it.copy(
                search = it.search.copy(suggestions = rows),
            ) }
        }
    }

internal fun HongguoViewModel.pickSuggestion(value: String) {
        suggestionJob?.cancel()
        mutableState.update { it.copy(
                search = it.search.copy(query = value, suggestions = emptyList()),
            ) }
        search()
    }

internal fun HongguoViewModel.removeSearchHistory(term: String) {
        val next = state.value.search.searchHistory.filterNot { it == term }
        saveSearchHistory(preferences, next)
        mutableState.update { it.copy(
                search = it.search.copy(searchHistory = next),
            ) }
    }

internal fun HongguoViewModel.clearSearchHistory() {
        saveSearchHistory(preferences, emptyList())
        mutableState.update { it.copy(
                search = it.search.copy(searchHistory = emptyList()),
            ) }
    }

internal fun HongguoViewModel.search() {
        val query = state.value.search.query.trim()
        if (query.isEmpty()) return
        suggestionJob?.cancel()
        mutableState.update { it.copy(
                search = it.search.copy(suggestions = emptyList()),
            ) }
        cancelSearch()
        cancelDetailAndMedia()
        val nextHistory = recordSearchHistory(state.value.search.searchHistory, query)
        saveSearchHistory(preferences, nextHistory)
        val version = ++searchVersion
        mutableState.update { it.copy(
                tab = AppTab.SEARCH,
                settings = it.settings.copy(sessionPlaybackSpeed = null),
                search = it.search.copy(query = query, searchedQuery = query, searchHistory = nextHistory, results = emptyList(), searching = true, loadingMore = false, hasMore = false, nextOffset = 0, searchError = null),
                series = it.series.copy(selectedCard = null, detail = null, reviewFirstPage = null),
                playback = it.playback.copy(video = null, queuedNextVideo = null, preparing = false, playbackError = null, firstFrameRendered = false, playerOpen = false, detailReturnsToPlayer = false, lastTransitionAutomatic = false, offlinePlayback = false)
            ) }
        searchJob = viewModelScope.launch {
            try {
                val page = repository.search(query, 0)
                if (version != searchVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update {
                    it.copy(
                search = it.search.copy(results = page.items.distinctBy(DramaCard::id), searching = false, hasMore = page.hasMore, nextOffset = page.nextOffset),
            )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (version == searchVersion) mutableState.update {
                    it.copy(
                search = it.search.copy(searching = false, searchError = readableFailure(error, "搜索")),
            )
                }
            }
        }
    }

internal fun HongguoViewModel.loadMore() {
        val current = state.value
        if (current.search.searching || current.search.loadingMore || !current.search.hasMore || current.series.selectedCard != null) return
        val version = ++searchVersion
        mutableState.update { it.copy(
                search = it.search.copy(loadingMore = true, searchError = null),
            ) }
        searchJob = viewModelScope.launch {
            try {
                val page = repository.search(current.search.searchedQuery, current.search.nextOffset)
                if (version != searchVersion || !currentCoroutineContext().isActive) return@launch
                mutableState.update {
                    val merged = (it.search.results + page.items).distinctBy(DramaCard::id)
                    it.copy(
                search = it.search.copy(results = merged, loadingMore = false, nextOffset = page.nextOffset, hasMore = page.hasMore && page.nextOffset > current.search.nextOffset && merged.size > it.search.results.size),
            )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (version == searchVersion) mutableState.update {
                    it.copy(
                search = it.search.copy(loadingMore = false, searchError = readableFailure(error, "加载更多")),
            )
                }
            }
        }
    }

internal fun HongguoViewModel.cancelSearch() {
        ++searchVersion
        searchJob?.cancel()
        mutableState.update { it.copy(
                search = it.search.copy(searching = false, loadingMore = false),
            ) }
    }

internal fun HongguoViewModel.backToSearch() {
        flushPendingPlaybackPosition()
        pendingLibrary = null
        pendingAutoPlay = false
        cancelDetailAndMedia()
        mutableState.update { it.copy(
                settings = it.settings.copy(sessionPlaybackSpeed = null),
                series = it.series.copy(selectedCard = null, detail = null, loadingDetail = false, detailError = null, reviewFirstPage = null),
                playback = it.playback.copy(preparing = false, video = null, queuedNextVideo = null, playbackError = null, episodePosition = -1, playbackStatus = "", firstFrameRendered = false, resumePlayWhenReady = true, playerOpen = false, detailReturnsToPlayer = false, playerReturnsToDetail = true, lastTransitionAutomatic = false, offlinePlayback = false)
            ) }
    }
