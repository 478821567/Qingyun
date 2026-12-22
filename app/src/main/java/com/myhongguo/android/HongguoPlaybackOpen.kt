package com.myhongguo.android

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun HongguoViewModel.openPreparedDrama(
    card: DramaCard,
    detail: DramaDetail,
    selected: Int,
    resume: LibraryEntry? = null,
    downloadId: String? = null,
    positionOverrideMs: Long? = null,
    fromImmersiveFeed: Boolean = false,
    immersiveMedia: ImmersivePlaybackMedia? = null,
) {
    val historyOwner = accounts.state.value.profile?.id
    detailHistoryOwner = historyOwner
    pendingLibrary = resume
    pendingAutoPlay = true
    cancelSearch()
    cancelDetailAndMedia()
    if (fromImmersiveFeed) {
        immersivePlaybackCardId = card.id
        immersivePlayback.begin(card.id, historyOwner, immersiveMedia)
    }
    val version = ++detailVersion
    val position = positionOverrideMs?.coerceAtLeast(0)
    mutableState.update {
        it.copy(
            settings = it.settings.copy(sessionPlaybackSpeed = null),
            series = it.series.copy(
                selectedCard = card,
                detail = detail,
                loadingDetail = false,
                detailError = null,
                related = emptyList(),
                reviewFirstPage = null
            ),
            playback = it.playback.copy(
                video = null,
                queuedNextVideo = null,
                preparing = false,
                preparationStage = "",
                playbackError = null,
                episodePosition = selected,
                playbackStatus = "",
                firstFrameRendered = false,
                resumePositionMs = position ?: 0,
                resumePlayWhenReady = true,
                playerOpen = true,
                detailReturnsToPlayer = false,
                playerReturnsToDetail = false,
                lastTransitionAutomatic = false,
                offlinePlayback = downloadId != null
            )
        )
    }
    if (downloadId == null) {
        follows.updateDetail(detail)
        val cardSnapshot = cardFor(detail)
        libraryPersistence.launch {
            library.refreshCard(cardSnapshot)
            if (historyOwner != null) library.forHistoryOwner(historyOwner).refreshCard(cardSnapshot)
        }
    }
    startEpisode(selected, resumeOverrideMs = position, downloadId = downloadId, fromImmersiveFeed = fromImmersiveFeed)
    if (downloadId == null) loadRelatedWorks(card.id, version)
}

internal fun HongguoViewModel.openDrama(card: DramaCard) = openDramaInternal(card, null, returnsToDetail = true)

/** Opens the drama and starts its last-watched (or first) episode as soon as the episode list arrives. */
internal fun HongguoViewModel.playDrama(card: DramaCard) =
    openDramaInternal(card, null, autoPlay = true, returnsToDetail = false)

/**
 * 自动连播接档的下一部：只换正在播放的剧集，不去接管首页试播区的沉浸播放器。
 * 接管沉浸路由会让新剧开场走媒体交接路径，接档容易停在上一部的结尾画面；
 * 首页试播区靠 [HongguoUiState.feedFollowCardId] 在回到首页时跟随到这部新剧即可。
 */
internal fun HongguoViewModel.playFollowingDrama(card: DramaCard) {
    openDramaInternal(card, null, autoPlay = true, returnsToDetail = false)
}

@Suppress("TooGenericExceptionCaught") // TODO(P0): narrow repository failure handling
internal fun HongguoViewModel.loadRelatedWorks(seriesId: String, version: Int) {
    relatedJob?.cancel()
    relatedJob = viewModelScope.launch {
        // Secondary content: a failure leaves the section out without affecting the drama itself.
        val works = try {
            repository.related(seriesId)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return@launch
        }
        if (version == detailVersion) mutableState.update { it.copy(
                                                                  series = it.series.copy(related = works),
                                                              ) }
        // The related plan carries no release date; look up the few upcoming works one by one.
        for (work in works.filter { it.upcoming }.take(3)) {
            val text = try {
                repository.upcomingRelease(work)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ""
            }
            if (text.isEmpty() || version != detailVersion) continue
            mutableState.update { state -> state.copy(
                                                    series = state.series.copy(related = state.series.related.map {
                if (it.series.id == work.series.id) it.copy(releaseText = text) else it }),
                                                ) }
        }
    }
}

@Suppress("TooGenericExceptionCaught") // TODO(P0): narrow detail failure handling
internal fun HongguoViewModel.openDramaInternal(
    card: DramaCard,
    resume: LibraryEntry?,
    autoPlay: Boolean = false,
    returnsToDetail: Boolean = true,
    fromImmersiveFeed: Boolean = false,
    immersiveMedia: ImmersivePlaybackMedia? = null,
    fromWatchHistoryEntry: Boolean = false,
) {
    playbackFromWatchHistoryEntry = fromWatchHistoryEntry
    val historyOwner = accounts.state.value.profile?.id
    detailHistoryOwner = historyOwner
    pendingLibrary = resume
    pendingAutoPlay = autoPlay
    cancelSearch()
    cancelDetailAndMedia()
    if (fromImmersiveFeed) {
        immersivePlaybackCardId = card.id
        immersivePlayback.begin(card.id, historyOwner, immersiveMedia)
    }
    val version = ++detailVersion
    mutableState.update {
        it.copy(
            settings = it.settings.copy(sessionPlaybackSpeed = null),
            series = it.series.copy(
                selectedCard = card,
                detail = null,
                loadingDetail = true,
                detailError = null,
                related = emptyList(),
                reviewFirstPage = null
            ),
            playback = it.playback.copy(
                offlinePlayback = false,
                video = null,
                queuedNextVideo = null,
                preparing = false,
                preparationStage = "",
                playbackError = null,
                episodePosition = -1,
                playbackStatus = "",
                firstFrameRendered = false,
                resumePositionMs = 0,
                resumePlayWhenReady = true,
                playerOpen = false,
                detailReturnsToPlayer = false,
                playerReturnsToDetail = returnsToDetail,
                lastTransitionAutomatic = false
            )
        )
    }
    loadRelatedWorks(card.id, version)
    rememberWatchedDrama(card.id)
    detailJob = viewModelScope.launch {
        try {
            val detail = if (state.value.tab.isLibrary) repository.details(card)
                else recommendationPreloads.cachedDetail(card.id, historyOwner) ?: repository.details(card)
            val stillCurrent = version == detailVersion &&
                currentCoroutineContext().isActive &&
                accounts.state.value.profile?.id == historyOwner
            if (!stillCurrent) return@launch
            follows.updateDetail(detail)
            val watched = resume ?: visibleHistoryFor(card.id, historyOwner)
            val checkpoint = watched?.let { historyResume(detail.episodes, it) }
            val selected = checkpoint?.episodePosition ?: 0
            val shouldAutoPlay = autoPlay || (resume != null && checkpoint != null && !checkpoint.seriesEnded)
            mutableState.update {
                it.copy(
            series = it.series.copy(detail = detail, loadingDetail = false),
            playback = it.playback.copy(
                episodePosition = selected,
                playerReturnsToDetail = if (shouldAutoPlay) it.playerReturnsToDetail else true
            )
        )
            }
            val cardSnapshot = cardFor(detail)
            libraryPersistence.launch {
                library.refreshCard(cardSnapshot)
                if (historyOwner != null) library.forHistoryOwner(historyOwner).refreshCard(cardSnapshot)
            }
            if (shouldAutoPlay) {
                startEpisode(selected, resumeOverrideMs = checkpoint?.positionMs, fromImmersiveFeed = fromImmersiveFeed)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (version == detailVersion) mutableState.update {
                it.copy(
                      series = it.series.copy(loadingDetail = false, detailError = readableFailure(error, "获取剧集")),
                  )
            }
        }
    }
}

internal fun HongguoViewModel.retryDetails() {
    val current = state.value
    current.series.selectedCard?.let { card ->
        openDramaInternal(card, pendingLibrary, pendingAutoPlay, current.playerReturnsToDetail,
            fromImmersiveFeed = immersivePlaybackCardId == card.id,
            // 重试算同一次开播：历史入口进来后失败重试，退出时照样回首页。
            fromWatchHistoryEntry = playbackFromWatchHistoryEntry)
    }
}
