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
            series = it.series.copy(selectedCard = card, detail = detail, loadingDetail = false, detailError = null, related = emptyList(), reviewFirstPage = null),
            playback = it.playback.copy(video = null, queuedNextVideo = null, preparing = false, preparationStage = "", playbackError = null, episodePosition = selected, playbackStatus = "", firstFrameRendered = false, resumePositionMs = position ?: 0, resumePlayWhenReady = true, playerOpen = true, detailReturnsToPlayer = false, playerReturnsToDetail = false, lastTransitionAutomatic = false, offlinePlayback = downloadId != null)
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
internal fun HongguoViewModel.playDrama(card: DramaCard) = openDramaInternal(card, null, autoPlay = true, returnsToDetail = false)

/**
 * 自动连播接档的下一部：只换正在播放的剧集，不去接管首页试播区的沉浸播放器。
 * 接管沉浸路由会让新剧开场走媒体交接路径，接档容易停在上一部的结尾画面；
 * 首页试播区靠 [HongguoUiState.feedFollowCardId] 在回到首页时跟随到这部新剧即可。
 */
internal fun HongguoViewModel.playFollowingDrama(card: DramaCard) {
    openDramaInternal(card, null, autoPlay = true, returnsToDetail = false)
}

internal fun HongguoViewModel.loadRelatedWorks(seriesId: String, version: Int) {
    relatedJob?.cancel()
    relatedJob = viewModelScope.launch {
        // Secondary content: a failure leaves the section out without affecting the drama itself.
        val works = try { repository.related(seriesId) }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { return@launch }
        if (version == detailVersion) mutableState.update { it.copy(
                                                                  series = it.series.copy(related = works),
                                                              ) }
        // The related plan carries no release date; look up the few upcoming works one by one.
        for (work in works.filter { it.upcoming }.take(3)) {
            val text = try { repository.upcomingRelease(work) }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { "" }
            if (text.isEmpty() || version != detailVersion) continue
            mutableState.update { state -> state.copy(
                                                    series = state.series.copy(related = state.series.related.map {
                if (it.series.id == work.series.id) it.copy(releaseText = text) else it }),
                                                ) }
        }
    }
}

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
            series = it.series.copy(selectedCard = card, detail = null, loadingDetail = true, detailError = null, related = emptyList(), reviewFirstPage = null),
            playback = it.playback.copy(offlinePlayback = false, video = null, queuedNextVideo = null, preparing = false, preparationStage = "", playbackError = null, episodePosition = -1, playbackStatus = "", firstFrameRendered = false, resumePositionMs = 0, resumePlayWhenReady = true, playerOpen = false, detailReturnsToPlayer = false, playerReturnsToDetail = returnsToDetail, lastTransitionAutomatic = false)
        )
    }
    loadRelatedWorks(card.id, version)
    rememberWatchedDrama(card.id)
    detailJob = viewModelScope.launch {
        try {
            val detail = if (state.value.tab.isLibrary) repository.details(card)
                else recommendationPreloads.cachedDetail(card.id, historyOwner) ?: repository.details(card)
            if (version != detailVersion || !currentCoroutineContext().isActive || accounts.state.value.profile?.id != historyOwner) return@launch
            follows.updateDetail(detail)
            val watched = resume ?: visibleHistoryFor(card.id, historyOwner)
            val checkpoint = watched?.let { historyResume(detail.episodes, it) }
            val selected = checkpoint?.episodePosition ?: 0
            val shouldAutoPlay = autoPlay || (resume != null && checkpoint != null && !checkpoint.seriesEnded)
            mutableState.update {
                it.copy(
            series = it.series.copy(detail = detail, loadingDetail = false),
            playback = it.playback.copy(episodePosition = selected, playerReturnsToDetail = if (shouldAutoPlay) it.playerReturnsToDetail else true)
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

internal suspend fun HongguoViewModel.preloadReviewSummary(seriesId: String) {
    if (state.value.series.detail?.id != seriesId || state.value.series.reviewFirstPage != null) return
    try {
        loadSeriesReviews(seriesId, 0)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        // The entry remains available. Opening it can retry and show any error in the panel.
    }
}

internal suspend fun HongguoViewModel.loadSeriesReviews(seriesId: String, offset: Int): SeriesReviewPage {
    val version = detailVersion
    val current = state.value
    if (offset == 0 && current.series.detail?.id == seriesId) current.series.reviewFirstPage?.let { return it }
    val page = SeriesReviewApi.repository.page(seriesId, offset)
    if (offset == 0) mutableState.update {
        if (version == detailVersion && it.series.detail?.id == seriesId) it.copy(
                                                                                series = it.series.copy(reviewFirstPage = page),
                                                                            ) else it
    }
    return page
}

internal suspend fun HongguoViewModel.loadEpisodeComments(seriesId: String, episodeId: String, cursor: String? = null,
                                         expectedOwner: String? = episodeCommentOwner): EpisodeCommentPage =
    accounts.loadEpisodeComments(seriesId, episodeId, cursor, expectedOwner)

internal suspend fun HongguoViewModel.sendEpisodeComment(seriesId: String, episodeId: String, text: String,
                                         expectedOwner: String? = episodeCommentOwner): EpisodeComment? =
    accounts.sendEpisodeComment(seriesId, episodeId, text, expectedOwner)

internal fun HongguoViewModel.visibleHistoryFor(id: String, owner: String?): LibraryEntry? =
    state.value.takeIf { it.historyOwnerId == owner }?.history?.firstOrNull { it.card.id == id }

// The unprefixed keys belong to guest playback saved by earlier versions.
internal fun HongguoViewModel.resumeKey(owner: String?, seriesId: String): String =
    if (owner == null) seriesId else "account.${owner.length}.$owner.$seriesId"

internal fun HongguoViewModel.setPlaybackQuality(quality: String, positionMs: Long, playWhenReady: Boolean) {
    val current = state.value
    if (current.offlinePlayback || quality !in PlaybackQualities || quality == current.settings.playbackQuality || !current.playerOpen) return
    discardPrefetch()
    clearRecommendationPreloads(includeSelected = true)
    preferences.edit { putString("playback_quality", quality) }
    mutableState.update { it.copy(settings = it.settings.copy(playbackQuality = quality)) }
    playEpisode(current.episodePosition, resumeOverrideMs = positionMs.takeIf { it >= 0 } ?: currentResumePositionMs(current),
        playWhenReady = playWhenReady)
}

internal fun HongguoViewModel.playEpisode(position: Int, restart: Boolean = false, resumeOverrideMs: Long? = null, automatic: Boolean = false,
                playWhenReady: Boolean = true) =
    startEpisode(position, restart, resumeOverrideMs, automatic, playWhenReady)

internal fun HongguoViewModel.startEpisode(
    position: Int,
    restart: Boolean = false,
    resumeOverrideMs: Long? = null,
    automatic: Boolean = false,
    playWhenReady: Boolean = true,
    downloadId: String? = null,
    fromImmersiveFeed: Boolean = false,
) {
    val current = state.value
    val detail = current.series.detail ?: return
    val episode = detail.episodes.getOrNull(position) ?: return
    val historyOwner = detailHistoryOwner
    if (historyOwner != accounts.state.value.profile?.id) return
    val uploadOwner = accounts.ownerKey
    if (historyOwner != accounts.state.value.profile?.id) return
    val local = run {
        val preferredId = downloadId ?: if (current.offlinePlayback) current.activeDownloadId else null
        completedDownload(detail.id, episode.id, preferredId)?.takeIf { downloadManager.setPlaybackInUse(it.id) }
    }
    if (local == null) releaseDownload()
    val reusedQueued = current.queuedNextVideo?.takeIf { it.episodeId == episode.id }
    val staleQueued = current.queuedNextVideo?.takeIf { it !== reusedQueued }
    if (reusedQueued != null) {
        nextPreload?.discard()
        nextPreload = null
    } else if (nextPreload?.episodeId != episode.id) {
        nextPreload?.discard()
        nextPreload = null
    }
    val preload = nextPreload
    nextPreload = null
    if (fromImmersiveFeed && local != null) immersivePlayback.discardOffer()
    val ready = reusedQueued ?: preload?.takeReady()
        ?: if (fromImmersiveFeed && local == null) immersivePlayback.offeredVideo(episode.id, current.settings.playbackQuality) else null
    ++mediaVersion
    mediaJob?.cancel()
    resumePreparationOnForeground = false
    bufferReadyForPrefetch = false
    prefetchAttemptedFor = -1
    val version = mediaVersion
    val requestId = reusedQueued?.requestId ?: nextRequestId()
    val readyVideo = when {
        reusedQueued != null -> reusedQueued
        ready != null -> ready.copy(requestId = requestId)
        else -> null
    }
    accountPlaybacks[requestId] = HongguoViewModel.AccountPlayback(
        LibraryEntry(cardFor(detail), episode.id, episode.index), historyOwner, library.forHistoryOwner(historyOwner), uploadOwner,
        offline = current.offlinePlayback)
    while (accountPlaybacks.size > 16) accountPlaybacks.remove(accountPlaybacks.keys.first())
    val checkpoint = visibleHistoryFor(detail.id, historyOwner)?.let { historyResume(detail.episodes, it) }
    val savedPosition = if (restart || automatic) 0 else resumeOverrideMs
        ?: checkpoint?.takeIf { it.episodePosition == position }?.positionMs ?: 0
    mutableState.update {
        it.copy(
            playback = it.playback.copy(episodePosition = position, preparing = readyVideo == null, video = readyVideo, activeDownloadId = local?.id, queuedNextVideo = null, preparationStage = if (current.offlinePlayback) "正在读取下载文件" else "正在获取片源", preparationDone = 0, preparationTotal = 0, playbackError = null, playbackStatus = if (readyVideo == null) "" else "正在载入播放器", firstFrameRendered = false, resumePositionMs = savedPosition, resumePlayWhenReady = playWhenReady, playerOpen = true, detailReturnsToPlayer = false, lastTransitionAutomatic = automatic, episodeTransitionToken = it.episodeTransitionToken + 1)
        )
    }
    releaseVideo(staleQueued)
    releaseVideo(current.video)
    if (readyVideo != null) return
    CrashLogger.updatePlayback(
        stage = if (current.offlinePlayback) "prepare-offline" else "prepare-online",
        quality = current.settings.playbackQuality,
        videoId = episode.id,
        seriesId = detail.id,
        extra = "index=" + episode.index,
    )
    mediaJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            val prepared = if (current.offlinePlayback) {
                val video = local?.let { downloadManager.verifiedVideo(it) }
                if (video == null && version == mediaVersion) {
                    releaseDownload()
                    mutableState.update { it.copy(
            playback = it.playback.copy(preparing = false, playbackError = if (local == null)
                        "本集未下载。" else "无法读取下载文件，请检查保存位置或重新下载。", playbackStatus = "")
        ) }
                }
                video ?: return@launch
            } else {
                val localVideo = local?.let { downloadManager.verifiedVideo(it) }
                if (localVideo != null) {
                    localVideo
                } else {
                    if (local != null) releaseDownload()
                    preload?.awaitVideo()
                        ?: recommendationPreloads.takeEpisode(detail, episode, historyOwner, current.settings.playbackQuality)
                        ?: repository.prepare(episode, detail.id, quality = current.settings.playbackQuality) { stage, done, total ->
                        if (version == mediaVersion) mutableState.update {
                            it.copy(
            playback = it.playback.copy(preparationStage = stage, preparationDone = done, preparationTotal = total)
        )
                        }
                    }
                }
            }
            if (version != mediaVersion || !currentCoroutineContext().isActive) {
                releaseVideo(prepared)
                return@launch
            }
            mutableState.update { it.copy(
            playback = it.playback.copy(video = prepared.copy(requestId = requestId), preparing = false, playbackStatus = "正在载入播放器")
        ) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // 取不到片源这条路径以前完全静默：界面只弹一句"准备播放失败"，日志里什么都没有。
            com.hongguo.api.util.Log.error("准备播放失败", error)
            CrashLogger.updatePlayback(
                stage = "prepare-failed",
                extra = error.javaClass.name,
            )
            if (version == mediaVersion) {
                releaseDownload()
                mutableState.update {
                    it.copy(
            playback = it.playback.copy(preparing = false, playbackError = if (current.offlinePlayback)
                        "无法读取下载文件，请检查保存位置或重新下载。" else readableFailure(error, "准备播放"), playbackStatus = "")
        )
                }
            }
        }
    }
}

internal fun HongguoViewModel.completedDownload(seriesId: String, episodeId: String, preferredId: String? = null): OfflineDownload? {
    val records = downloadManager.downloads.value
    return records.firstOrNull { it.id == preferredId && it.series.id == seriesId &&
        it.episode.id == episodeId && it.state == DownloadState.COMPLETED }
        ?: records.firstOrNull { it.series.id == seriesId && it.episode.id == episodeId && it.state == DownloadState.COMPLETED }
}

internal fun HongguoViewModel.releaseDownload() {
    if (state.value.activeDownloadId == null) return
    downloadManager.setPlaybackInUse(null)
    mutableState.update { it.copy(
            playback = it.playback.copy(activeDownloadId = null)
        ) }
}

internal fun HongguoViewModel.cancelPreparation() {
    ++mediaVersion
    mediaJob?.cancel()
    if (state.value.video == null) releaseDownload()
    resumePreparationOnForeground = false
    discardPrefetch()
    mutableState.update { it.copy(
            playback = it.playback.copy(preparing = false, preparationStage = "", playbackStatus = "已取消，可重新选择剧集")
        ) }
}

internal fun HongguoViewModel.retryPlayback() {
    val current = state.value
    if (current.episodePosition >= 0) {
        playEpisode(current.episodePosition, resumeOverrideMs = currentResumePositionMs(current),
            playWhenReady = current.resumePlayWhenReady)
    }
}

internal fun HongguoViewModel.openPlayer() {
    val current = state.value
    // An episode still being prepared carries on; the player picks it up when it is ready.
    if (current.video != null || current.preparing) mutableState.update { it.copy(
            playback = it.playback.copy(playerOpen = true, detailReturnsToPlayer = false)
        ) }
    else playEpisode(current.episodePosition.coerceAtLeast(0))
}

/**
 * The player's title opens the drama's detail page without ending the episode: its prepared media stays, and
 * back on that page (or 继续播放) reopens the player where it was. Anything else that leaves the page releases it.
 */
internal fun HongguoViewModel.showDetailFromPlayer() {
    flushPendingPlaybackPosition()
    val current = state.value
    if (current.series.selectedCard == null || current.series.detail == null) return closePlayer()
    current.video?.let { accounts.flushProgress(accountPlaybacks[it.requestId]?.owner) }
    discardPrefetch()
    mutableState.update { it.copy(
            playback = it.playback.copy(playerOpen = false, detailReturnsToPlayer = true)
        ) }
}

/** 返回 on a detail page: back to the player it was opened from, otherwise back to the list behind it. */
internal fun HongguoViewModel.closeDetail() {
    if (state.value.detailReturnsToPlayer && state.value.series.detail != null) openPlayer() else backToSearch()
}

internal fun HongguoViewModel.closePlayer(fallBackToHome: Boolean = true) {
    val current = state.value
    if (!current.playerOpen) return
    val previous = current.video
    val exitToOrigin = !current.playerReturnsToDetail
    // 播放退出回首页：只作用于历史相关入口（继续观看、历史频道、观看历史）。
    // 首页试播与自动连播接档仍回原频道；收藏/追剧/榜单/搜索/下载等入口保持原行为。
    // 历史入口开播时都不带下载记录，离线播放不会与标记同时成立，这里不再重复判断。
    val fallBackToHomeFeed = fallBackToHome && exitToOrigin && current.exitPlaybackToHome &&
        playbackFromWatchHistoryEntry
    val cardId = current.series.detail?.id ?: current.series.selectedCard?.id
    val owner = accounts.state.value.profile?.id
    val returningToFeed = exitToOrigin && !current.offlinePlayback && cardId != null &&
        cardId == immersivePlaybackCardId && current.tab == AppTab.HOME &&
        detailHistoryOwner == owner
    immersivePlayback.closePlayer(cardId, owner, returningToFeed)
    flushPendingPlaybackPosition()
    val closing = if (returningToFeed) closingImmersiveResume(cardId, owner) else null
    immersivePlaybackCardId = null
    setSleepTimerOff(silent = true)
    playerCurrentlyPlaying = false
    current.video?.let { accounts.flushProgress(accountPlaybacks[it.requestId]?.owner) }
    if (exitToOrigin) {
        pendingLibrary = null
        pendingAutoPlay = false
        ++detailVersion
        detailJob?.cancel()
        relatedJob?.cancel()
    }
    ++mediaVersion
    mediaJob?.cancel()
    discardPrefetch()
    resumePreparationOnForeground = false
    mutableState.update {
        if (exitToOrigin) {
            it.copy(
            tab = if (fallBackToHomeFeed) AppTab.HOME else it.tab,
            homeFeed = if (fallBackToHomeFeed) HomeFeed.GUESS else it.homeFeed,
            // 回到首页就跟着当前这部走：不管是沉浸预览进去的，还是接档换过的剧，试播区都要停在同一部上。
                settings = it.settings.copy(sessionPlaybackSpeed = null),
            series = it.series.copy(selectedCard = null, detail = null, loadingDetail = false, detailError = null, related = emptyList(), reviewFirstPage = null),
            library = it.library.copy(immersiveResume = closing ?: it.immersiveResume, feedFollowCardId = if (cardId != null && current.tab == AppTab.HOME) cardId else it.feedFollowCardId),
            playback = it.playback.copy(playerOpen = false, video = null, queuedNextVideo = null, preparing = false, preparationStage = "", playbackError = null, playbackStatus = "", episodePosition = -1, firstFrameRendered = false, resumePlayWhenReady = true, detailReturnsToPlayer = false, playerReturnsToDetail = true, lastTransitionAutomatic = false, offlinePlayback = false)
        )
        } else {
            it.copy(
            settings = it.settings.copy(sessionPlaybackSpeed = null),
            playback = it.playback.copy(playerOpen = false, video = null, queuedNextVideo = null, preparing = false, preparationStage = "", playbackError = null, playbackStatus = "", firstFrameRendered = false, resumePlayWhenReady = true, detailReturnsToPlayer = false, lastTransitionAutomatic = false)
        )
        }
    }
    releaseVideo(previous)
    releaseDownload()
    playbackFromWatchHistoryEntry = false
    if (fallBackToHomeFeed && (current.homeFeed != HomeFeed.GUESS || current.home.items.isEmpty())) {
        // 首页只存一份数据：原来停在真人剧/漫剧时那份列表不能当推荐用，必须按推荐频道重拉；
        // 已经是推荐频道且有内容就保持原样，退出瞬间不闪白屏，也不重置试播位。
        refreshHome()
    }
}

internal fun HongguoViewModel.closingImmersiveResume(cardId: String?, owner: String?): LibraryEntry? {
    val playback = lastRenderedRequest?.let(accountPlaybacks::get) ?: return null
    if (!playback.rendered || playback.entry.card.id != cardId || playback.historyOwner != owner ||
        !playback.hasObservedPosition) return null
    val completed = playback.watchState == EpisodeWatchState.COMPLETED
    return playback.entry.copy(
        positionMs = if (completed) playback.durationMs else playback.lastPositionMs,
        completed = completed,
        updatedAt = System.currentTimeMillis(),
    )
}

internal fun HongguoViewModel.onPlayerForeground(active: Boolean) {
    if (active && !playerForeground) prefetchAttemptedFor = -1
    playerForeground = active
    if (!active) {
        flushPendingPlaybackPosition()
        state.value.video?.let { accounts.flushProgress(accountPlaybacks[it.requestId]?.owner) }
        if (state.value.settings.backgroundPlayback && state.value.playerOpen) {
            return
        }
        discardPrefetch()
        if (state.value.playerOpen && state.value.preparing) {
            ++mediaVersion
            mediaJob?.cancel()
            resumePreparationOnForeground = true
            mutableState.update { it.copy(
            playback = it.playback.copy(preparing = false, preparationStage = "", playbackStatus = "返回后继续播放")
        ) }
        }
    } else if (resumePreparationOnForeground && state.value.playerOpen && state.value.video == null) {
        playEpisode(state.value.episodePosition, resumeOverrideMs = currentResumePositionMs(state.value), playWhenReady = state.value.resumePlayWhenReady)
    } else if (state.value.firstFrameRendered) prefetchNext()
}

internal fun HongguoViewModel.canPreloadNext(current: HongguoUiState): Boolean =
    current.playerOpen && !current.offlinePlayback && (playerForeground || current.settings.backgroundPlayback) &&
        current.settings.autoPlayNext && !current.settings.sleepTimer.blocksAutoAdvance && current.playbackError == null

internal fun HongguoViewModel.prefetchNext() {
    val current = state.value
    if (!canPreloadNext(current) || !bufferReadyForPrefetch || !current.firstFrameRendered) return
    val requestId = current.video?.requestId ?: return
    val detail = current.series.detail ?: return
    val episode = detail.episodes.getOrNull(current.episodePosition + 1) ?: return
    if (current.queuedNextVideo?.episodeId == episode.id || nextPreload?.episodeId == episode.id) return
    if (prefetchAttemptedFor == requestId) return
    prefetchAttemptedFor = requestId
    discardPrefetch()
    val preload = EpisodePreload(episode.id, ::releaseVideo)
    nextPreload = preload
    preload.start(viewModelScope,
        prepare = {
            val local = completedDownload(detail.id, episode.id)
            local?.let { downloadManager.verifiedVideo(it) }
                ?: repository.prepare(episode, detail.id, allowFallback = false, quality = current.settings.playbackQuality) { _, _, _ -> }
        },
        warm = repository::warmNext,
        onReady = { prepared -> acceptPreloadedNext(requestId, episode.id, preload, prepared) },

        onUnavailable = { schedulePrefetchRetry(requestId, episode.id) })
}

/**
 * 下一集预取失败（网络抖动、签名失败、上游拒绝）后隔几秒再试，最多 [MAX_PREFETCH_RETRIES] 次。
 * 原逻辑只标记一次尝试位，失败后就彻底放弃；这样切下一集只能现场拉流，起播明显变慢。
 */
internal fun HongguoViewModel.schedulePrefetchRetry(forRequestId: Long, episodeId: String) {
    if (prefetchRetryFor != forRequestId) {
        prefetchRetryFor = forRequestId
        prefetchRetryCount = 0
    }
    if (prefetchRetryCount >= MAX_PREFETCH_RETRIES) return
    prefetchRetryCount += 1
    viewModelScope.launch {
        delay(PREFETCH_RETRY_DELAY_MS)
        val current = state.value
        if (current.video?.requestId != forRequestId) return@launch
        if (current.series.detail?.episodes?.getOrNull(current.episodePosition + 1)?.id != episodeId) return@launch
        if (prefetchAttemptedFor != forRequestId) return@launch
        prefetchAttemptedFor = -1L
        bufferReadyForPrefetch = true
        prefetchNext()
    }
}

internal fun HongguoViewModel.acceptPreloadedNext(
    forRequestId: Long,
    episodeId: String,
    preload: EpisodePreload,
    prepared: PreparedVideo,
): Boolean {
    val current = state.value
    if (nextPreload !== preload || !canPreloadNext(current)) return false
    if (current.video?.requestId != forRequestId) return false
    val expectedNext = current.series.detail?.episodes?.getOrNull(current.episodePosition + 1) ?: return false
    if (expectedNext.id != episodeId) return false
    nextPreload = null
    prefetchRetryCount = 0
    val previousQueued = current.queuedNextVideo
    val queued = prepared.copy(requestId = nextRequestId())
    mutableState.update { it.copy(
            playback = it.playback.copy(queuedNextVideo = queued)
        ) }
    if (previousQueued != null) releaseVideo(previousQueued)
    return true
}

internal fun HongguoViewModel.onSeamlessNextEpisode(
    oldEpisodeId: String,
    oldRequestId: Long,
    oldDurationMs: Long,
    nextEpisodeId: String,
    nextRequestId: Long,
) {
    val current = state.value
    val detail = current.series.detail ?: return
    val oldVideo = current.video ?: return
    val nextVideo = current.queuedNextVideo ?: return
    if (oldVideo.episodeId != oldEpisodeId || oldVideo.requestId != oldRequestId) return
    if (nextVideo.episodeId != nextEpisodeId || nextVideo.requestId != nextRequestId) return
    val nextPosition = current.episodePosition + 1
    val nextEpisode = detail.episodes.getOrNull(nextPosition) ?: return
    if (nextEpisode.id != nextEpisodeId) return
    val historyOwner = detailHistoryOwner
    if (historyOwner != accounts.state.value.profile?.id) return
    val uploadOwner = accounts.ownerKey
    if (historyOwner != accounts.state.value.profile?.id) return

    savePosition(oldEpisodeId, oldDurationMs, oldRequestId, oldDurationMs, force = true, completed = true)

    ++mediaVersion
    mediaJob?.cancel()
    nextPreload?.discard()
    nextPreload = null
    resumePreparationOnForeground = false
    bufferReadyForPrefetch = false
    prefetchAttemptedFor = -1

    val nextEntry = LibraryEntry(cardFor(detail), nextEpisode.id, nextEpisode.index)
    val store = library.forHistoryOwner(historyOwner)
    val now = System.currentTimeMillis()
    accountPlaybacks[nextRequestId] = HongguoViewModel.AccountPlayback(
        nextEntry, historyOwner, store, uploadOwner, rendered = true,
        lastCheckpointAt = now, lastCloudReportAt = now,
    )
    while (accountPlaybacks.size > 16) accountPlaybacks.remove(accountPlaybacks.keys.first())
    lastRenderedRequest = nextRequestId
    libraryPersistence.launch {
        store.recordPlayback(nextEntry.card, nextEpisode.id, nextEpisode.index, 0L)
    }

    mutableState.update {
        it.copy(
            playback = it.playback.copy(episodePosition = nextPosition, preparing = false, video = nextVideo, queuedNextVideo = null, preparationStage = "", preparationDone = 0, preparationTotal = 0, playbackError = null, playbackStatus = "正在播放", firstFrameRendered = true, resumePositionMs = 0L, resumePlayWhenReady = true, playerOpen = true, detailReturnsToPlayer = false, lastTransitionAutomatic = true, episodeTransitionToken = it.episodeTransitionToken + 1)
        )
    }
    releaseVideo(oldVideo)
}

internal fun HongguoViewModel.onQueuedNextFailed(requestId: Long) {
    val queued = state.value.queuedNextVideo ?: return
    if (queued.requestId != requestId) return
    mutableState.update { it.copy(
            playback = it.playback.copy(queuedNextVideo = null)
        ) }
    releaseVideo(queued)
}

internal fun HongguoViewModel.discardPrefetch() {
    nextPreload?.discard()
    nextPreload = null
    val queued = state.value.queuedNextVideo
    if (queued != null) {
        mutableState.update { it.copy(
            playback = it.playback.copy(queuedNextVideo = null)
        ) }
        releaseVideo(queued)
    }
}

internal fun HongguoViewModel.releaseVideo(video: PreparedVideo?) {
    releaseSessionAsync(video?.session)
}

internal fun HongguoViewModel.nextEpisode() {
    val current = state.value
    val detail = current.series.detail ?: return
    if (current.offlinePlayback) {
        val target = nextDownloadedPosition(detail, current.episodePosition)
        if (target != null) {
            if (target > current.episodePosition + 1) {
                showPlayerNotice("已跳过未下载剧集，播放第 ${detail.episodes[target].index} 集")
            }
            playEpisode(target)
        } else {
            showPlayerNotice("后续暂无已下载剧集")
        }
        return
    }
    if (current.episodePosition < detail.episodes.lastIndex) playEpisode(current.episodePosition + 1)
}

internal fun HongguoViewModel.previousEpisode() {
    val current = state.value
    val detail = current.series.detail ?: return
    if (current.offlinePlayback) {
        val target = previousDownloadedPosition(detail, current.episodePosition)
        if (target != null) {
            if (target < current.episodePosition - 1) {
                showPlayerNotice("已跳过未下载剧集，播放第 ${detail.episodes[target].index} 集")
            }
            playEpisode(target)
        } else {
            showPlayerNotice("前面暂无已下载剧集")
        }
        return
    }
    if (current.episodePosition > 0) playEpisode(current.episodePosition - 1)
}

internal fun HongguoViewModel.nextDownloadedPosition(detail: DramaDetail, fromPosition: Int): Int? {
    for (i in (fromPosition + 1)..detail.episodes.lastIndex) {
        if (completedDownload(detail.id, detail.episodes[i].id) != null) return i
    }
    return null
}

internal fun HongguoViewModel.previousDownloadedPosition(detail: DramaDetail, fromPosition: Int): Int? {
    for (i in (fromPosition - 1) downTo 0) {
        if (completedDownload(detail.id, detail.episodes[i].id) != null) return i
    }
    return null
}

internal fun HongguoViewModel.isCurrentVideo(episodeId: String, requestId: Long): Boolean =
    state.value.video?.let { it.episodeId == episodeId && it.requestId == requestId } == true

@JvmOverloads
internal fun HongguoViewModel.onPlaybackBuffered(episodeId: String, requestId: Long, bufferedAheadMs: Long, remainingMs: Long = 0L) {
    if (!isCurrentVideo(episodeId, requestId)) return
    // The player sends this observation only while it is actually playing.
    accountPlaybacks[requestId]?.let { it.watchState = it.watchState.onPlaying() }
    if (!hasBufferForNextEpisode(bufferedAheadMs, remainingMs)) return
    bufferReadyForPrefetch = true
    prefetchNext()
}

internal fun HongguoViewModel.onPlaybackStatus(episodeId: String, requestId: Long, status: String) {
    if (isCurrentVideo(episodeId, requestId)) mutableState.update { it.copy(
            playback = it.playback.copy(playbackStatus = status)
        ) }
}

internal fun HongguoViewModel.onFirstFrame(episodeId: String, requestId: Long) {
    if (!isCurrentVideo(episodeId, requestId)) return
    val playback = accountPlaybacks[requestId] ?: return
    if (playback.historyOwner != accounts.state.value.profile?.id) return
    if (!playback.rendered) {
        playback.rendered = true
        val now = System.currentTimeMillis()
        playback.lastCheckpointAt = now
        playback.lastCloudReportAt = now
        lastRenderedRequest = requestId
        val entry = playback.entry
        val startPos = if (playback.hasObservedPosition) playback.lastPositionMs else state.value.resumePositionMs
        libraryPersistence.launch {
            playback.store.recordPlayback(entry.card, episodeId, entry.episodeIndex, startPos)
        }
    }
    mutableState.update { it.copy(
            playback = it.playback.copy(firstFrameRendered = true)
        ) }
    prefetchNext()
}

internal fun HongguoViewModel.onPlaybackError(episodeId: String, requestId: Long, unsupported: Boolean) {
    if (isCurrentVideo(episodeId, requestId)) mutableState.update {
        it.copy(
            playback = it.playback.copy(playbackError = if (unsupported) "当前设备无法解码这集视频，可重试或选择其他集。" else "视频播放失败，可重试或选择其他集。", playbackStatus = "播放失败")
        )
    }
}

internal fun HongguoViewModel.onPlaybackEnded(episodeId: String, requestId: Long, durationMs: Long = 0) {
    val current = state.value
    if (!isCurrentVideo(episodeId, requestId) || detailHistoryOwner != accounts.state.value.profile?.id) return
    savePosition(episodeId, durationMs, requestId, durationMs, force = true, completed = true)
    if (current.settings.sleepTimer.blocksAutoAdvance) {
        triggerSleepTimerPause("本集已播完，定时关闭已暂停")
        return
    }
    val detail = current.series.detail ?: return
    if (current.offlinePlayback) {
        val target = nextDownloadedPosition(detail, current.episodePosition)
        when {
            target == null -> showPlayerNotice("已播完所有已下载剧集")
            current.settings.autoPlayNext -> {
                if (target > current.episodePosition + 1) {
                    showPlayerNotice("已跳过未下载剧集，继续播放第 ${detail.episodes[target].index} 集")
                }
                playEpisode(target, automatic = true)
            }
            else -> onPlaybackStatus(episodeId, requestId, "本集已播完，上滑观看下一集")
        }
        return
    }
    val nextEpisode = detail.episodes.getOrNull(current.episodePosition + 1)
    if (nextEpisode != null) {
        if (current.settings.autoPlayNext) playEpisode(current.episodePosition + 1, automatic = true)
        else onPlaybackStatus(episodeId, requestId, "本集已播完，上滑观看下一集")
    } else {
        val next = RelatedWorks.nextSeason(current.series.related)
        when {
            detail.serializing == true -> onPlaybackStatus(episodeId, requestId, "已追平，等待更新")
            next == null -> {
                // 整部剧播完：接着播首页推荐流里的下一部，让自动连播不断档。
                val followed = if (current.settings.autoPlayNext) nextRecommendedDrama(current) else null
                if (followed != null) {
                    showPlayerNotice("已播完本剧，接着播放推荐：${followed.title}")
                    playFollowingDrama(followed)
                } else {
                    onPlaybackStatus(episodeId, requestId, "已播完最后一集")
                }
            }
            next.upcoming -> onPlaybackStatus(episodeId, requestId, "已播完最后一集，${next.season}" +
                next.releaseText.ifEmpty { "待上线" } + "，可在详情页预约")
            current.settings.autoPlayNext -> playFollowingDrama(next.toCard())
            else -> onPlaybackStatus(episodeId, requestId, "已播完最后一集，${next.season}可在详情页观看")
        }
    }
}

/**
 * 一部剧全部播完后接档的下一部：取首页推荐流里“当前剧的下一个”；
 * 当前剧不在推荐流里时取第一部别的剧，保证刷剧不断档。
 */
internal fun HongguoViewModel.nextRecommendedDrama(current: HongguoUiState): DramaCard? {
    val items = current.home.items
    if (items.isEmpty()) return null
    val currentId = current.series.detail?.id
    val startIndex = items.indexOfFirst { it.id == currentId }
    val ordered = if (startIndex >= 0) items.drop(startIndex + 1) else items
    return ordered.firstOrNull { it.id != currentId }
}

internal fun HongguoViewModel.currentResumePositionMs(current: HongguoUiState): Long {
    val playback = current.video?.let { accountPlaybacks[it.requestId] }
    return if (playback != null && playback.hasObservedPosition) playback.lastPositionMs else current.resumePositionMs
}

internal fun HongguoViewModel.flushPendingPlaybackPosition() {
    val video = state.value.video ?: return
    val playback = accountPlaybacks[video.requestId] ?: return
    if (!playback.hasPendingPersist) return
    savePosition(playback.entry.episodeId, playback.lastPositionMs, video.requestId, playback.durationMs, force = true)
}

/**
 * Resume progress is stored only in LibraryStore now (LibraryEntry.positionMs / episodeId / episodeIndex).
 * Earlier versions mirrored it into SharedPreferences with one long per watched episode, so the file kept
 * growing and could disagree with the library. Drop those leftovers once instead of leaving them forever.
 */
internal fun HongguoViewModel.pruneLegacyResumePrefs() {
    if (preferences.getBoolean("resume_prefs_pruned", false)) return
    libraryPersistence.launch {
        runCatching {
            val stale = preferences.all.keys.filter { it.endsWith(".position") }
            preferences.edit {
                stale.forEach { remove(it) }
                putBoolean("resume_prefs_pruned", true)
            }
        }
    }
}

internal fun HongguoViewModel.savePosition(episodeId: String, positionMs: Long, requestId: Long? = null,
                 durationMs: Long = 0, force: Boolean = false, completed: Boolean = false,
                 periodic: Boolean = false) {
    val current = state.value
    val id = requestId ?: current.video?.requestId ?: return
    val playback = accountPlaybacks[id] ?: return
    val entry = playback.entry
    if (id != lastRenderedRequest || !playback.rendered || entry.episodeId != episodeId ||
        playback.historyOwner != accounts.state.value.profile?.id) return
    val playing = current.video
    if (playing != null && playing.episodeId == episodeId && playing.requestId != id) return
    if (durationMs > 0) playback.durationMs = durationMs
    val position = if (completed && playback.durationMs > 0) playback.durationMs else positionMs.coerceAtLeast(0)
    // Pausing or releasing a completed player can report a position a little short of its duration.
    if (playback.watchState != EpisodeWatchState.WATCHING) {
        if (completed) {
            playback.watchState = EpisodeWatchState.COMPLETED
            return
        }
        if (!isCurrentVideo(episodeId, id) || !playback.watchState.canResumeAt(position, playback.durationMs)) return
        libraryPersistence.launch {
            playback.store.recordPlayback(entry.card, episodeId, entry.episodeIndex, position)
        }
    }
    playback.watchState = if (completed) EpisodeWatchState.COMPLETED else EpisodeWatchState.WATCHING
    val resumePos = if (completed) 0 else position
    playback.lastPositionMs = resumePos
    playback.hasObservedPosition = true
    if (periodic && !force && !completed) {
        // Avoid blocking the UI thread with full LibraryStore JSON serialization or triggering
        // root-level Compose recompositions every 2s during active playback.
        playback.hasPendingPersist = true
        val now = System.currentTimeMillis()
        if (isPeriodicSaveDue(playback.lastCheckpointAt, now, PERIODIC_CHECKPOINT_INTERVAL_MS)) {
            playback.lastCheckpointAt = now
        }
        if (!playback.offline && isPeriodicSaveDue(playback.lastCloudReportAt, now, PERIODIC_CLOUD_REPORT_INTERVAL_MS)) {
            playback.lastCloudReportAt = now
            accounts.reportProgress(
                entry.copy(positionMs = position, completed = false, updatedAt = now),
                playback.durationMs, false, playback.owner)
        }
        return
    }

    playback.hasPendingPersist = false
    val now = System.currentTimeMillis()
    playback.lastCheckpointAt = now
    libraryPersistence.launch {
        playback.store.updatePosition(entry.card, episodeId, entry.episodeIndex, position, completed)
    }
    if (!playback.offline && (!completed || playback.durationMs > 0)) {
        playback.lastCloudReportAt = now
        accounts.reportProgress(
            entry.copy(positionMs = position, completed = completed, updatedAt = now),
            playback.durationMs, force, playback.owner)
    }
    if (isCurrentVideo(episodeId, id)) mutableState.update { it.copy(
            playback = it.playback.copy(resumePositionMs = resumePos)
        ) }
}

internal fun HongguoViewModel.cancelDetailAndMedia() {
    immersivePlaybackCardId = null
    immersivePlayback.clear()
    ++detailVersion
    ++mediaVersion
    detailJob?.cancel()
    relatedJob?.cancel()
    mediaJob?.cancel()
    discardPrefetch()
    resumePreparationOnForeground = false
    releaseVideo(state.value.video)
    releaseDownload()
}

internal fun HongguoViewModel.cardFor(detail: DramaDetail) = DramaCard(detail.id, detail.title, detail.cover,
    detail.episodes.size, detail.summary)
