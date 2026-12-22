package com.myhongguo.android

import androidx.core.content.edit
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun HongguoViewModel.setPlaybackQuality(quality: String, positionMs: Long, playWhenReady: Boolean) {
    val current = state.value
    val canSwitch = !current.offlinePlayback &&
        quality in PlaybackQualities &&
        quality != current.settings.playbackQuality &&
        current.playerOpen
    if (!canSwitch) return
    discardPrefetch()
    clearRecommendationPreloads(includeSelected = true)
    preferences.edit { putString("playback_quality", quality) }
    mutableState.update { it.copy(settings = it.settings.copy(playbackQuality = quality)) }
    playEpisode(current.episodePosition, resumeOverrideMs = positionMs.takeIf { it >= 0 } ?: currentResumePositionMs(current),
        playWhenReady = playWhenReady)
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

@Suppress("CyclomaticComplexMethod", "ReturnCount", "ComplexCondition") // TODO(P0): split save position guards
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
