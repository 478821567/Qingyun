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

internal fun HongguoViewModel.setNavBarStyle(style: NavBarStyle) {
        preferences.edit { putString(ThemePreferences.NAV_BAR_STYLE, style.key) }
        mutableState.update { it.copy(settings = it.settings.copy(navBarStyle = style)) }
    }

internal fun HongguoViewModel.setLibraryTabOrder(order: LibraryTabOrder) {
        preferences.edit { putString(ThemePreferences.LIBRARY_TAB_ORDER, order.key) }
        mutableState.update { it.copy(tab = if (it.tab.isLibrary) order.defaultTab else it.tab, settings = it.settings.copy(libraryTabOrder = order)) }
    }

internal fun HongguoViewModel.setThemeMode(mode: ThemeMode) {
        preferences.edit { putString(ThemePreferences.MODE, mode.key) }
        mutableState.update { it.copy(settings = it.settings.copy(themeMode = mode)) }
    }

internal fun HongguoViewModel.setPlayerAspectMode(mode: PlayerAspectMode) {
        if (state.value.settings.playerAspectMode == mode) return
        preferences.edit { putString("player_aspect_mode", mode.key) }
        mutableState.update { it.copy(settings = it.settings.copy(playerAspectMode = mode)) }
    }

internal fun HongguoViewModel.setPlaybackSpeed(speed: Float) {
        if (speed !in PlaybackSpeeds) return
        preferences.edit { putFloat("playback_speed", speed) }
        // 手动选速会覆盖手势锁定的值。
        mutableState.update { it.copy(settings = it.settings.copy(playbackSpeed = speed, sessionPlaybackSpeed = null)) }
    }

internal fun HongguoViewModel.setDefaultPlaybackQuality(quality: String) {
        if (quality !in PlaybackQualities || quality == state.value.settings.playbackQuality) return
        discardPrefetch()
        clearRecommendationPreloads(includeSelected = true)
        preferences.edit { putString("playback_quality", quality) }
        mutableState.update { it.copy(settings = it.settings.copy(playbackQuality = quality)) }
    }

internal fun HongguoViewModel.setPlaybackSource(source: String) {
        val target = com.myhongguo.android.source.PlaybackProviders
        if (source !in target.optionIds() || source == state.value.settings.playbackSource) return
        discardPrefetch()
        clearRecommendationPreloads(includeSelected = true)
        preferences.edit { putString("playback_source", source) }
        target.applySelected(source)
        mutableState.update { it.copy(settings = it.settings.copy(playbackSource = source)) }
    }

internal fun HongguoViewModel.setDanmakuEnabled(enabled: Boolean) = setDanmaku(state.value.settings.danmaku.copy(enabled = enabled))

internal fun HongguoViewModel.setDanmaku(settings: DanmakuSettings) {
        val next = settings.normalized()
        preferences.edit {
            putBoolean("danmaku_enabled", next.enabled)
            putInt("danmaku_coverage_permille", DanmakuPrefs.coveragePermille(next.coverage))
            putInt("danmaku_font", next.font)
            putInt("danmaku_opacity", next.opacity)
            putInt("danmaku_effect", next.effect)
            putInt("danmaku_speed", next.speed)
            putInt("danmaku_density_v2", next.density)
            putString("danmaku_blocked_words", DanmakuPrefs.encodeBlockedWords(next.blockedWords))
        }
        mutableState.update { it.copy(settings = it.settings.copy(danmaku = next)) }
    }

internal fun HongguoViewModel.loadPlayerGestures(): PlayerGestureSettings {
        val middle = preferences.getString(PlayerGestureSettings.PREF_MIDDLE_VERTICAL, null)
        return PlayerGestureSettings.fromStored(
            left = preferences.getString(PlayerGestureSettings.PREF_LEFT_VERTICAL, null),
            right = preferences.getString(PlayerGestureSettings.PREF_RIGHT_VERTICAL, null),
            horizontal = preferences.getString(PlayerGestureSettings.PREF_HORIZONTAL, null),
            middle = middle,
        ).also { settings ->
            if (middle == null && settings.middleVertical == LandscapeVerticalGesture.NONE) {
                // Retain the migrated setting if the user later changes an outer region.
                preferences.edit { putString(PlayerGestureSettings.PREF_MIDDLE_VERTICAL, settings.middleVertical.key) }
            }
        }
    }

internal fun HongguoViewModel.setLandscapeLeftGesture(gesture: LandscapeVerticalGesture) {
        preferences.edit { putString(PlayerGestureSettings.PREF_LEFT_VERTICAL, gesture.key) }
        mutableState.update { it.copy(settings = it.settings.copy(playerGestures = it.settings.playerGestures.copy(leftVertical = gesture))) }
    }

internal fun HongguoViewModel.setLandscapeMiddleGesture(gesture: LandscapeVerticalGesture) {
        preferences.edit { putString(PlayerGestureSettings.PREF_MIDDLE_VERTICAL, gesture.key) }
        mutableState.update { it.copy(settings = it.settings.copy(playerGestures = it.settings.playerGestures.copy(middleVertical = gesture))) }
    }

internal fun HongguoViewModel.setLandscapeRightGesture(gesture: LandscapeVerticalGesture) {
        preferences.edit { putString(PlayerGestureSettings.PREF_RIGHT_VERTICAL, gesture.key) }
        mutableState.update { it.copy(settings = it.settings.copy(playerGestures = it.settings.playerGestures.copy(rightVertical = gesture))) }
    }

internal fun HongguoViewModel.setLandscapeHorizontalGesture(gesture: LandscapeHorizontalGesture) {
        preferences.edit { putString(PlayerGestureSettings.PREF_HORIZONTAL, gesture.key) }
        mutableState.update { it.copy(settings = it.settings.copy(playerGestures = it.settings.playerGestures.copy(horizontal = gesture))) }
    }

internal fun HongguoViewModel.setPortraitImmersiveIdleSeconds(seconds: Int) {
        val value = PortraitImmersiveRules.clamp(seconds)
        preferences.edit { putInt("portrait_immersive_idle_seconds", value) }
        mutableState.update { it.copy(settings = it.settings.copy(portraitImmersiveIdleSeconds = value)) }
        showPlayerNotice(
            if (value == 0) "竖屏沉浸：未开启自动进入"
            else "竖屏沉浸：${PortraitImmersiveRules.badge(value)}无操作自动进入"
        )
    }

internal fun HongguoViewModel.setAutoPlayNext(enabled: Boolean) {
        preferences.edit().putBoolean("auto_play_next", enabled).apply()
        mutableState.update { it.copy(settings = it.settings.copy(autoPlayNext = enabled)) }
        if (!enabled) {
            val queued = state.value.queuedNextVideo
            if (queued != null) {
                mutableState.update { it.copy(
                playback = it.playback.copy(queuedNextVideo = null)
            ) }
                releaseVideo(queued)
            }
        } else {
            prefetchAttemptedFor = -1
            prefetchNext()
        }
    }

internal fun HongguoViewModel.setExitPlaybackToHome(enabled: Boolean) {
        preferences.edit().putBoolean("exit_playback_to_home", enabled).apply()
        mutableState.update { it.copy(
                playback = it.playback.copy(exitPlaybackToHome = enabled)
            ) }
    }
