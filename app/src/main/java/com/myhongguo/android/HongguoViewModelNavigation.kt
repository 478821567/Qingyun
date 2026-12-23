package com.myhongguo.android

import com.hongguo.account.AccountSection
import kotlinx.coroutines.flow.update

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

internal fun HongguoViewModel.closeAbout() = navigate(aboutOrigin, rememberOrigin = false)

internal fun HongguoViewModel.selectLibrarySource(cloud: Boolean) {
    librarySourceChosen = true
    mutableState.update { it.copy(library = it.library.copy(libraryCloud = cloud)) }
}
