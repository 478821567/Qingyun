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

/** 导航域：各页面/子页的打开与返回入口，主类只保留 navigate 的跳转状态机。 */

internal fun HongguoViewModel.closeSearch() = navigate(searchOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeRank() = navigate(rankOrigin, rememberOrigin = false)

internal fun HongguoViewModel.openNewDramaCalendar() = selectTab(AppTab.NEW_DRAMA_CALENDAR)

internal fun HongguoViewModel.closeNewDramaCalendar() = navigate(calendarOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeAccount() = navigate(accountOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeLibrary() = navigate(libraryOrigin, rememberOrigin = false)

internal fun HongguoViewModel.openAccountSection(section: AccountSection) {
    accounts.selectSection(section)
    mutableState.update { it.copy(accountPageVisit = it.accountPageVisit + 1) }
    selectTab(AppTab.ACCOUNT)
}

internal fun HongguoViewModel.openPlayHistory() = selectTab(AppTab.PLAY_HISTORY)

internal fun HongguoViewModel.closeMyLibrary() = navigate(myLibraryOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeSettings() = navigate(settingsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeThemeStyle() = navigate(themeOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closePlaybackSettings() = navigate(playbackSettingsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeAccountSettings() = navigate(accountSettingsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeStorageSettings() = navigate(storageSettingsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.openDownloadManager() = selectTab(AppTab.DOWNLOADS)

internal fun HongguoViewModel.openDownloadManagerFromNotification() {
    // 通知栏直达下载管理：退出播放后马上跳下载页，别先绕一次首页推荐。
    if (state.value.playerOpen) closePlayer(fallBackToHome = false)
    if (state.value.series.selectedCard != null) closeDetail()
    selectTab(AppTab.DOWNLOADS)
}

internal fun HongguoViewModel.closeDownloadManager() = navigate(downloadsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.openDownloadSettings() = selectTab(AppTab.DOWNLOAD_SETTINGS)

internal fun HongguoViewModel.closeDownloadSettings() = navigate(downloadSettingsOrigin, rememberOrigin = false)

internal fun HongguoViewModel.closeAbout() = navigate(aboutOrigin, rememberOrigin = false)

internal fun HongguoViewModel.selectLibrarySource(cloud: Boolean) {
    librarySourceChosen = true
    mutableState.update { it.copy(library = it.library.copy(libraryCloud = cloud)) }
}
