package com.myhongguo.android

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
