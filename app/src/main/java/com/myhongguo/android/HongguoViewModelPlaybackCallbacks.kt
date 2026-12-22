package com.myhongguo.android

import com.hongguo.account.protocol.RelatedWorks
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
