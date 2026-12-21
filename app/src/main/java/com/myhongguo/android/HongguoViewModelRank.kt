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

/** 榜单域：排行榜与演员榜的打开、切换、翻页和加载，独立出 ViewModel 主文件。 */

internal fun HongguoViewModel.openRank() {
    selectTab(AppTab.RANK)
    if (state.value.rank.rankPage == 0 && !state.value.rank.rankLoading) loadRank()
}

internal fun HongguoViewModel.selectRankBoard(board: RankBoard) = changeRankBoard(board, actors = false)

internal fun HongguoViewModel.selectActorRank() = selectActorRankBoard(state.value.rank.actorRankBoard)

internal fun HongguoViewModel.selectActorRankBoard(board: ActorRankBoard) = changeRankBoard(state.value.rank.rankBoard, actors = true, actorBoard = board)

internal fun HongguoViewModel.changeRankBoard(board: RankBoard, actors: Boolean, actorBoard: ActorRankBoard = state.value.rank.actorRankBoard) {
    val current = state.value
    if (board == current.rank.rankBoard && actors == current.rank.actorRankSelected && actorBoard == current.rank.actorRankBoard) return
    mutableState.update {
        it.copy(
            rank = RankUiState(rankBoard = board, actorRankSelected = actors, actorRankBoard = actorBoard, rankLoading = true),
        )
    }
    loadRank()
}

internal fun HongguoViewModel.loadMoreRank() {
    val current = state.value
    if (!current.rank.rankLoading && current.rank.rankError == null && current.rank.hasMoreRanks) loadRank()
}

internal fun HongguoViewModel.retryRank() {
    if (!state.value.rank.rankLoading) loadRank()
}

internal fun HongguoViewModel.searchRankActor(name: String) {
    selectTab(AppTab.SEARCH)
    pickSuggestion(name)
}

internal fun HongguoViewModel.loadRank() {
    val current = state.value
    rankJob?.cancel()
    val version = ++rankVersion
    mutableState.update { it.copy(rank = it.rank.copy(rankLoading = true, rankError = null)) }
    rankJob = viewModelScope.launch {
        try {
            if (current.rank.actorRankSelected) {
                val result = repository.actorRank(current.rank.actorRankBoard, current.rank.actorRankCursor)
                if (version != rankVersion) return@launch
                val entries = (current.rank.actorRankEntries + result.entries).distinctBy(ActorRankEntry::id)
                mutableState.update {
                    it.copy(
                        rank = it.rank.copy(
                            rankLoading = false,
                            rankPage = current.rank.rankPage + 1,
                            actorRankEntries = entries,
                            actorRankCursor = result.next.takeIf { entries.size > current.rank.actorRankEntries.size },
                        ),
                    )
                }
            } else {
                val result = repository.rank(current.rank.rankBoard, current.rank.rankPage + 1)
                if (version != rankVersion) return@launch
                mutableState.update {
                    it.copy(
                        rank = it.rank.copy(
                            rankLoading = false,
                            rankPage = result.page,
                            rankTotalPages = result.totalPages,
                            rankEntries = (it.rank.rankEntries + result.entries).distinctBy { row -> row.series.id },
                        ),
                    )
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (version == rankVersion) mutableState.update { it.copy(rank = it.rank.copy(rankLoading = false, rankError = readableFailure(error, "加载榜单"))) }
        }
    }
}
