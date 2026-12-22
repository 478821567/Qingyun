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

/** 最近观看预览、睡眠定时与下载播放相关的 ViewModel 行为。 */
internal fun HongguoViewModel.rememberRecentFeedPreview(
    card: DramaCard, ownerId: String?, quality: String, detail: DramaDetail?, video: PreparedVideo,
    positionMs: Long, resumeAtStart: LibraryEntry?, feedKey: String, switchedCard: Boolean,
) {
    val current = state.value
    if (current.playerOpen ||
        current.historyOwnerId != ownerId || accounts.state.value.profile?.id != ownerId ||
        current.settings.playbackQuality != quality || current.home.items.firstOrNull()?.id != feedKey ||
        current.home.items.none { it.id == card.id }) return
    // The full player owns its own handoff. Only a swipe within recommendations keeps a media source.
    val keepMedia = when {
        current.tab != AppTab.HOME -> false
        current.series.selectedCard != null && current.playerReturnsToDetail -> false
        current.series.selectedCard == null && switchedCard && current.homeFeed == HomeFeed.GUESS -> true
        else -> return
    }
    recentFeedPreviews.remember(card, ownerId, quality, detail, video, positionMs, resumeAtStart, keepMedia)
}

internal fun HongguoViewModel.setAutoPictureInPicture(enabled: Boolean) {
    // 与「后台播放」互斥：两者同时开着时锁屏后前台服务、通知栏播控和画中画会抢同一路音频，
    // 因此任何一个开启就把另一个关掉；关闭本身不会反向打开另一个。
    val closesBackgroundPlayback = enabled && state.value.settings.backgroundPlayback
    preferences.edit {
        putBoolean("auto_picture_in_picture", enabled)
        if (enabled) putBoolean("background_playback", false)
    }
    mutableState.update {
        it.copy(settings = it.settings.copy(autoPictureInPicture = enabled, backgroundPlayback = if (enabled) false else it.settings.backgroundPlayback))
    }
    if (closesBackgroundPlayback) showPlayerNotice("已开启返回桌面自动小窗，已同时关闭后台播放")
}

internal fun HongguoViewModel.setBackgroundPlayback(enabled: Boolean) {
    // 只有开启时才需要通知（锁屏/通知栏播控），在这里按需请求，冷启动不再弹系统框。
    if (enabled) NotificationPermission.request()
    val closesAutoPictureInPicture = enabled && state.value.settings.autoPictureInPicture
    preferences.edit {
        putBoolean("background_playback", enabled)
        if (enabled) putBoolean("auto_picture_in_picture", false)
    }
    mutableState.update {
        it.copy(settings = it.settings.copy(backgroundPlayback = enabled, autoPictureInPicture = if (enabled) false else it.settings.autoPictureInPicture))
    }
    showPlayerNotice(
        when {
            closesAutoPictureInPicture -> "已开启后台播放（息屏/切后台继续听剧），已同时关闭自动画中画"
            enabled -> "已开启后台播放（息屏/切后台继续听剧）"
            else -> "已关闭后台播放"
        }
    )
}

/** 竖屏沉浸自动进入时长；0 表示不开启。 */

internal fun HongguoViewModel.reportPlayerPlaying(playing: Boolean) {
    playerCurrentlyPlaying = playing
}

internal fun HongguoViewModel.showPlayerNotice(text: String) {
    playerNoticeJob?.cancel()
    mutableState.update { it.copy(settings = it.settings.copy(playerNotice = text)) }
    playerNoticeJob = viewModelScope.launch {
        delay(2_600L)
        mutableState.update { if (it.settings.playerNotice == text) it.copy(settings = it.settings.copy(playerNotice = null)) else it }
    }
}

internal fun HongguoViewModel.setSleepTimerOff(silent: Boolean = false) {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    val wasBlocking = state.value.settings.sleepTimer.blocksAutoAdvance
    mutableState.update {
        it.copy(settings = it.settings.copy(sleepTimer = it.settings.sleepTimer.copy(mode = SleepTimerMode.Off, waitingForEpisodeEnd = false, remainingSeconds = 0)))
    }
    if (wasBlocking && state.value.settings.autoPlayNext) {
        prefetchAttemptedFor = -1
        prefetchNext()
    }
    if (!silent) showPlayerNotice("已关闭定时暂停")
}

internal fun HongguoViewModel.setSleepTimerEndOfEpisode() {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    mutableState.update {
        it.copy(settings = it.settings.copy(sleepTimer = it.settings.sleepTimer.copy(mode = SleepTimerMode.EndOfEpisode, waitingForEpisodeEnd = false, remainingSeconds = 0)))
    }
    discardPrefetch()
    showPlayerNotice("已设为播完本集后自动暂停")
}

internal fun HongguoViewModel.setSleepTimerPresetMinutes(minutes: Int) {
    val now = android.os.SystemClock.elapsedRealtime()
    val deadline = now + minutes.coerceAtLeast(1) * 60_000L
    startSleepCountdown(deadline, "${minutes}分钟", minutes, now)
    val tail = if (state.value.settings.sleepTimer.finishCurrentEpisodeAfterCountdown) "播完当前集暂停" else "自动暂停"
    showPlayerNotice("已开启：${minutes} 分钟后$tail")
}

internal fun HongguoViewModel.setSleepTimerCustomDuration(hours: Int, minutes: Int) {
    val now = android.os.SystemClock.elapsedRealtime()
    val spec = SleepTimerRules.durationDeadline(now, hours, minutes)
    startSleepCountdown(spec.deadlineElapsedMs, spec.label, null, now)
    val tail = if (state.value.settings.sleepTimer.finishCurrentEpisodeAfterCountdown) "播完当前集暂停" else "自动暂停"
    showPlayerNotice("已设为 ${spec.label}后$tail")
}

internal fun HongguoViewModel.setSleepTimerCustomClock(hour: Int, minute: Int) {
    val nowWall = System.currentTimeMillis()
    val nowElapsed = android.os.SystemClock.elapsedRealtime()
    val spec = SleepTimerRules.clockDeadline(nowWall, nowElapsed, hour, minute)
    startSleepCountdown(spec.deadlineElapsedMs, spec.label, null, nowElapsed)
    val tail = if (state.value.settings.sleepTimer.finishCurrentEpisodeAfterCountdown) "播完当前集暂停" else "自动暂停"
    showPlayerNotice("已设为 ${spec.label} $tail")
}

internal fun HongguoViewModel.setSleepTimerFinishCurrentEpisode(enabled: Boolean) {
    preferences.edit { putBoolean("sleep_timer_finish_episode", enabled) }
    val wasWaiting = state.value.settings.sleepTimer.waitingForEpisodeEnd
    mutableState.update {
        it.copy(settings = it.settings.copy(sleepTimer = it.settings.sleepTimer.copy(finishCurrentEpisodeAfterCountdown = enabled)))
    }
    if (!enabled && wasWaiting) {
        triggerSleepTimerPause("定时关闭已生效，已自动暂停")
    }
}

internal fun HongguoViewModel.startSleepCountdown(deadlineElapsedMs: Long, label: String, presetMinutes: Int?, nowElapsedMs: Long) {
    sleepTimerJob?.cancel()
    val wasBlocking = state.value.settings.sleepTimer.blocksAutoAdvance
    val initialRemaining = SleepTimerRules.remainingSeconds(deadlineElapsedMs, nowElapsedMs)
    mutableState.update {
        it.copy(settings = it.settings.copy(sleepTimer = it.settings.sleepTimer.copy(
                mode = SleepTimerMode.Countdown(deadlineElapsedMs, label, presetMinutes),
                waitingForEpisodeEnd = false,
                remainingSeconds = initialRemaining,
            )))
    }
    if (wasBlocking && state.value.settings.autoPlayNext) {
        prefetchAttemptedFor = -1
        prefetchNext()
    }
    sleepTimerJob = viewModelScope.launch {
        while (isActive) {
            delay(1_000L)
            val current = state.value.settings.sleepTimer
            val countdown = current.mode as? SleepTimerMode.Countdown ?: break
            if (countdown.deadlineElapsedMs != deadlineElapsedMs || current.waitingForEpisodeEnd) break
            val left = SleepTimerRules.remainingSeconds(deadlineElapsedMs, android.os.SystemClock.elapsedRealtime())
            if (left > 0) {
                mutableState.update { st ->
                    if ((st.settings.sleepTimer.mode as? SleepTimerMode.Countdown)?.deadlineElapsedMs == deadlineElapsedMs) {
                        st.copy(settings = st.settings.copy(sleepTimer = st.settings.sleepTimer.copy(remainingSeconds = left)))
                    } else st
                }
            } else {
                val action = SleepTimerRules.expiryAction(
                    finishCurrentEpisode = current.finishCurrentEpisodeAfterCountdown,
                    isActivelyPlaying = playerCurrentlyPlaying,
                )
                if (action == SleepTimerExpiryAction.WAIT_FOR_EPISODE_END) {
                    mutableState.update { st ->
                        st.copy(settings = st.settings.copy(sleepTimer = st.settings.sleepTimer.copy(waitingForEpisodeEnd = true, remainingSeconds = 0)))
                    }
                    discardPrefetch()
                    showPlayerNotice("定时已到，将在本集播完后自动暂停")
                } else {
                    triggerSleepTimerPause("定时关闭已到时，已自动暂停")
                }
                break
            }
        }
    }
}

internal fun HongguoViewModel.triggerSleepTimerPause(notice: String) {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    mutableState.update {
        it.copy(
            settings = it.settings.copy(sleepTimer = it.settings.sleepTimer.copy(mode = SleepTimerMode.Off, waitingForEpisodeEnd = false, remainingSeconds = 0), sleepTimerPauseToken = it.settings.sleepTimerPauseToken + 1),
            playback = it.playback.copy(resumePlayWhenReady = false, playbackStatus = notice)
        )
    }
    showPlayerNotice(notice)
}

/** Keep the lock across episodes, but ignore late callbacks from a previous player. */
internal fun HongguoViewModel.togglePlaybackSpeedLock(requestId: Long) {
    mutableState.update { current ->
        if (!current.playerOpen || current.video?.requestId != requestId) current
        else current.copy(settings = current.settings.copy(sessionPlaybackSpeed = if (current.settings.sessionPlaybackSpeed == null) current.holdPlaybackSpeed else null))
    }
}

/** Updates the persisted default quality from settings without starting or reopening playback. */

/** 取源线路切换：只影响后续取源，不打断正在播放的会话。 */

/** 弹幕开关; the panel's own switch and the player's chip both land here. */

/** Stores every danmaku preference at once; values are clamped before they reach disk. */

internal suspend fun HongguoViewModel.preparePreviewSource(episode: Episode, seriesId: String, quality: String): PreparedVideo =
    completedDownload(seriesId, episode.id)?.let { downloadManager.verifiedVideo(it) }
        ?: repository.prepare(episode, seriesId, allowFallback = false, quality = quality) { _, _, _ -> }

internal suspend fun HongguoViewModel.takePreloadedPreview(
    card: DramaCard, resume: LibraryEntry?, quality: String,
): Pair<DramaDetail, PreparedVideo>? {
    val owner = accounts.state.value.profile?.id
    if (state.value.historyOwnerId != owner) return null
    return recommendationPreloads.takePreview(card, owner, quality, resume)
}

/** Opens the saved episode or the first episode for the active feed card. Only full-screen playback writes history. */
internal suspend fun HongguoViewModel.preparePreviewEpisode(
    card: DramaCard,
    resume: LibraryEntry?,
    quality: String = state.value.settings.playbackQuality,
): Pair<DramaDetail, PreparedVideo> {
    val detail = repository.details(card)
    return detail to preparePreviewSource(previewEpisode(detail, resume), detail.id, quality)
}

internal suspend fun HongguoViewModel.previewFirstEpisode(card: DramaCard): Pair<DramaDetail, PreparedVideo> =
    preparePreviewEpisode(card, resume = null, quality = "")

/** Fast preview path when the feed card already includes episode 1's vid (skips serial details() RTT). */
internal suspend fun HongguoViewModel.prepareFastPreviewEpisode(card: DramaCard, quality: String = state.value.settings.playbackQuality): PreparedVideo? {
    val vid = card.firstEpisodeVid.takeIf { it.isNotBlank() } ?: return null
    return preparePreviewSource(Episode(vid, 1, ""), card.id, quality)
}

internal suspend fun HongguoViewModel.previewCommentsDetail(card: DramaCard): DramaDetail = repository.details(card)

internal fun HongguoViewModel.immersiveHistoryFor(cardId: String): LibraryEntry? {
    val current = state.value
    if (current.historyOwnerId != accounts.state.value.profile?.id) return null
    val history = current.history.firstOrNull { it.card.id == cardId }
    val closing = current.immersiveResume?.takeIf { it.card.id == cardId }
    return closing?.takeIf { history == null || it.updatedAt >= history.updatedAt } ?: history
}

/** Continue the active feed card, transferring the already-buffered player when its media matches. */
internal fun HongguoViewModel.playFromPreview(
    card: DramaCard,
    resume: LibraryEntry?,
    preloadedDetail: DramaDetail? = null,
    media: ImmersivePlaybackMedia? = null,
) {
    val current = state.value
    if (current.historyOwnerId != accounts.state.value.profile?.id || current.tab != AppTab.HOME ||
        current.series.selectedCard != null || current.playerOpen) {
        media?.let(immersivePlayback::releaseMedia)
        return
    }
    val entry = resume?.takeIf { it.card.id == card.id } ?: immersiveHistoryFor(card.id)
    openFromPreview(card, entry, preloadedDetail, fromImmersiveFeed = true, media = media)
}

internal fun HongguoViewModel.playFromPreview(card: DramaCard, episode: Episode, positionMs: Long, preloadedDetail: DramaDetail? = null) {
    val entry = LibraryEntry(card, episode.id, episode.index.coerceAtLeast(1), positionMs)
    openFromPreview(card, entry, preloadedDetail, fromImmersiveFeed = false, media = null)
}

internal fun HongguoViewModel.openFromPreview(
    card: DramaCard,
    entry: LibraryEntry?,
    preloadedDetail: DramaDetail?,
    fromImmersiveFeed: Boolean,
    media: ImmersivePlaybackMedia?,
) {
    if (preloadedDetail != null && preloadedDetail.id == card.id && preloadedDetail.episodes.isNotEmpty()) {
        val target = entry?.let { historyResume(preloadedDetail.episodes, it) }
        val position = target?.positionMs ?: entry?.positionMs?.takeUnless { fromImmersiveFeed }
        openPreparedDrama(card, preloadedDetail, target?.episodePosition ?: 0, resume = entry,
            positionOverrideMs = position, fromImmersiveFeed = fromImmersiveFeed, immersiveMedia = media)
        return
    }
    openDramaInternal(card, entry, autoPlay = true, returnsToDetail = false, fromImmersiveFeed = fromImmersiveFeed,
        immersiveMedia = media)
}

internal fun HongguoViewModel.playDownload(download: OfflineDownload) {
    if (download.state != DownloadState.COMPLETED) return
    val detail = downloadManager.downloads.value.lastOrNull { record ->
        record.series.id == download.series.id && record.series.episodes.any { it.id == download.episode.id }
    }?.series ?: download.series
    val selected = detail.episodes.indexOfFirst { it.id == download.episode.id }
    if (selected >= 0) openPreparedDrama(cardFor(detail), detail, selected, downloadId = download.id)
}

