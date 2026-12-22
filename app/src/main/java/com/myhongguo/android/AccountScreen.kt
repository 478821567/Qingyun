package com.myhongguo.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel

/** Tells the window whether the account cinema hero is still behind the transparent status bar. */
internal val LocalAccountHeroUnderBar = compositionLocalOf<(Boolean) -> Unit> { {} }

@Composable
internal fun AccountScreen(
    accountModel: AccountViewModel,
    onBack: () -> Unit,
    onOpenLibrary: (LibraryEntry) -> Unit,
    onOpenHistory: () -> Unit,
    onRemoveFavorite: ((DramaCard) -> Unit)? = null,
    onAccountSettings: () -> Unit = {},
    accountPageVisit: Long = 0,
    latestHistory: LibraryEntry? = null,
    historyCount: Int = 0,
) {
    val state by accountModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ownerKey = accountModel.ownerKey
    val sessionKey = accountModel.sessionKey
    val sessionStatus = state.sessionStatus
    val signedIn = sessionStatus == AccountSessionStatus.LOGGED_IN && state.profile != null
    var logoutRequested by remember(sessionKey, ownerKey, state.profile?.id, sessionStatus) { mutableStateOf(false) }
    var removeTarget by remember(ownerKey, state.profile?.id, sessionStatus) { mutableStateOf<LibraryEntry?>(null) }
    var diagnosticCopied by remember(state.loginDiagnostic) { mutableStateOf(false) }
    var localResetRequired by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(ownerKey, sessionStatus) {
        if (ownerKey != null && sessionStatus == AccountSessionStatus.LOGGED_IN && !state.busy) accountModel.refresh()
    }
    BackHandler(enabled = LocalPageActive.current) { accountModel.cancelLogin(); onBack() }
    DisposableEffect(accountModel) { onDispose { accountModel.cancelLogin() } }
    LaunchedEffect(state.message, state.sessionStatus, state.localClearFailed) {
        if (state.localClearFailed) {
            localResetRequired = true
        } else if (state.sessionStatus == AccountSessionStatus.LOGGED_IN ||
            state.sessionStatus == AccountSessionStatus.WEBSITE_ONLY || state.message?.startsWith("已退出账号") == true) {
            localResetRequired = false
        } else if (state.sessionStatus == AccountSessionStatus.SIGNED_OUT &&
            state.message?.let { "本机账号资料无法读取" in it || "本机清除保存失败" in it || "账号资料保存失败" in it } == true) {
            localResetRequired = true
        }
    }

    val hasNotice = state.message != null || state.loginDiagnostic != null
    val hasPendingNotice = signedIn && state.pendingProgressCount > 0
    // A reservation shortcut starts at the shelf. Returning from a detail or settings restores the list position.
    val atReservations = accountPageVisit > 0 && signedIn && state.selectedSection == AccountSection.RESERVATIONS
    val wide = isWideLayout()
    val portraitList = key(accountPageVisit, state.profile?.id) {
        val shelfStart = 2 + (if (hasNotice) 1 else 0) + (if (hasPendingNotice) 1 else 0)
        rememberLazyListState(initialFirstVisibleItemIndex = if (atReservations) shelfStart else 0)
    }

    val rightList = key(accountPageVisit, state.profile?.id) {
        // The history card and optional notices precede the shelf in the right column.
        val shelfStart = 1 + (if (hasNotice) 1 else 0) + (if (hasPendingNotice) 1 else 0)
        rememberLazyListState(initialFirstVisibleItemIndex = if (atReservations) shelfStart else 0)
    }
    val identityList = key(accountPageVisit, state.profile?.id) { rememberLazyListState() }
    val listState = if (wide) identityList else portraitList
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val heroCollapsePx = with(LocalDensity.current) { 116.dp.roundToPx() }
    val heroUnderBar by remember(listState, heroCollapsePx) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 ||
                (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset < heroCollapsePx)
        }
    }
    val reportHeroUnderBar = LocalAccountHeroUnderBar.current
    val pageActive = LocalPageActive.current
    LaunchedEffect(heroUnderBar, pageActive, wide) {
        if (pageActive) reportHeroUnderBar(!wide && heroUnderBar)
    }

    val identityItems: LazyListScope.() -> Unit = {
        stickyHeader(key = "account_title") {
            AccountCinemaTopBar(
                statusTop = statusTop,
                overHero = heroUnderBar,
                signedIn = signedIn,
                busy = state.busy,
                onBack = { accountModel.cancelLogin(); onBack() },
                onRefresh = accountModel::refresh,
                onAccountSettings = onAccountSettings,
                onLogout = { logoutRequested = true },
            )
        }

        item(key = "account_hero") {
            when {
                signedIn -> AccountSignedInHero(state = state, onAccountSettings = onAccountSettings)
                sessionStatus == AccountSessionStatus.WEBSITE_ONLY -> AccountBrandHero(title = "官网已登录，账号待连接")
                else -> AccountBrandHero(
                    title = when (sessionStatus) {
                        AccountSessionStatus.NEEDS_VERIFICATION -> "账号需要重新验证"
                        AccountSessionStatus.RESTORING -> "正在确认已保存账号"
                        else -> "登录红果账号"
                    },
                )
            }
        }
    }
        val copyDiagnostic: (String) -> Unit = { diagnostic ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("红果登录诊断", diagnostic))
                diagnosticCopied = true
            }
        }
    val contentItems: LazyListScope.() -> Unit = {
        if (signedIn) {
            if (hasNotice) {
                accountNoticeItem(
                    state = state,
                    diagnosticCopied = diagnosticCopied,
                    topPadding = 10.dp,
                    onCopyDiagnostic = copyDiagnostic,
                    onConsume = accountModel::consumeMessage,
                )
            }
            if (hasPendingNotice) {
                item(key = "account_pending_progress_card") {
                    AccountPendingProgressCard(
                        count = state.pendingProgressCount,
                        onClick = onAccountSettings,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    )
                }
            }
            item(key = "account_history_spotlight") {
                AccountHistorySpotlightCard(
                    latest = latestHistory,
                    historyCount = historyCount,
                    onClick = onOpenHistory,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                )
            }
            cloudLibraryItems(
                state = state,
                accountModel = accountModel,
                onOpenLibrary = onOpenLibrary,
                onRemove = { removeTarget = it },
                showHeaderRefresh = false,
                horizontalPadding = 16.dp,
            )
        } else if (sessionStatus == AccountSessionStatus.WEBSITE_ONLY) {
            if (hasNotice) {
                accountNoticeItem(
                    state = state,
                    diagnosticCopied = diagnosticCopied,
                    topPadding = 8.dp,
                    onCopyDiagnostic = copyDiagnostic,
                    onConsume = accountModel::consumeMessage,
                )
            }
            item(key = "account_website_only_card") {
                WebsiteOnlyAccountCard(
                    state = state,
                    onRetry = accountModel::retryWebsiteAccount,
                    onRequestLogout = { logoutRequested = true },
                )
            }
        } else {
            if (hasNotice) {
                accountNoticeItem(
                    state = state,
                    diagnosticCopied = diagnosticCopied,
                    topPadding = 8.dp,
                    onCopyDiagnostic = copyDiagnostic,
                    onConsume = accountModel::consumeMessage,
                )
            }
            if (sessionStatus == AccountSessionStatus.NEEDS_VERIFICATION || localResetRequired) {
                item(key = "account_recovery") {
                    AccountRecoveryCard(
                        state = state,
                        sessionStatus = sessionStatus,
                        localResetRequired = localResetRequired,
                        onRefresh = accountModel::refresh,
                        onRequestLogout = { logoutRequested = true },
                    )
                }
            }
            if (sessionStatus == AccountSessionStatus.RESTORING) {
                item(key = "account_restoring") {
                    val shape = RoundedCornerShape(20.dp)
                    Surface(
                        shape = shape,
                        color = CardSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                            .border(1.dp, Line, shape),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = AccentInk)
                            Text("正在确认账号…", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
            } else {
                item(key = "login_methods") {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                        AccountLoginMethods(state, accountModel)
                    }
                }
            }
        }
    }

    Row(Modifier.fillMaxSize().background(Canvas)) {
        if (wide) {
            LazyColumn(
                state = identityList,
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("account_wide_identity"),
            ) {
                identityItems()
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
        }
        LazyColumn(
            state = if (wide) rightList else portraitList,
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("account_screen"),
            contentPadding = PaddingValues(top = if (wide) statusTop else 0.dp, bottom = 28.dp),
        ) {
            if (!wide) identityItems()
            contentItems()
        }
    }

    AccountConfirmationDialogs(
        logoutRequested, { logoutRequested = false },
        {
            logoutRequested = false
            if (accountModel.sessionKey == sessionKey && accountModel.state.value.sessionStatus == sessionStatus) accountModel.logout()
        },
        removeTarget, { removeTarget = null },
        { entry ->
            removeTarget = null
            if (onRemoveFavorite != null) onRemoveFavorite(entry.card)
            else accountModel.setFavorite(entry.card, false, ownerKey)
        },
        accountLabel = if (state.sessionStatus == AccountSessionStatus.WEBSITE_ONLY)
            state.websiteProfile?.nickname?.let { "官网账号「$it」的本机登录会话" } ?: "本机保存的官网登录会话"
        else state.profile?.let { "${it.nickname.ifBlank { "红果用户" }}（账号 ${it.id}）" },
        localReset = localResetRequired,
    )
}

@Composable
internal fun AccountCinemaTopBar(
    statusTop: Dp,
    overHero: Boolean,
    signedIn: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAccountSettings: () -> Unit,
    onLogout: () -> Unit,
) {
    val barBg by animateColorAsState(if (overHero) AccountHeroStart else Canvas, tween(200), label = "account_bar_bg")
    val titleColor by animateColorAsState(if (overHero) Color.White else Ink, tween(200), label = "account_bar_fg")
    val buttonBg by animateColorAsState(
        if (overHero) Color.White.copy(alpha = 0.16f) else Cream,
        tween(200),
        label = "account_bar_btn_bg",
    )
    val buttonBorder by animateColorAsState(
        if (overHero) Color.White.copy(alpha = 0.22f) else Line,
        tween(200),
        label = "account_bar_btn_border",
    )
    var menuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().background(barBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusTop + 6.dp, bottom = 8.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(buttonBg)
                    .border(1.dp, buttonBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "返回" }
                    .testTag("account_back"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.ArrowBack, null, modifier = Modifier.size(20.dp), tint = titleColor)
            }
            Text(
                text = "我的账号",
                color = titleColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (signedIn) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(buttonBg)
                        .border(1.dp, buttonBorder, CircleShape)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onRefresh)
                        .semantics { contentDescription = "刷新账号数据" }
                        .testTag("account_refresh"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = titleColor)
                    } else {
                        Icon(AppIcons.Refresh, null, modifier = Modifier.size(18.dp), tint = titleColor)
                    }
                }
                Box {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(buttonBg)
                            .border(1.dp, buttonBorder, CircleShape)
                            .clickable(role = Role.Button) { menuOpen = true }
                            .semantics { contentDescription = "账号操作" }
                            .testTag("account_menu"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIcons.MoreVert, null, modifier = Modifier.size(18.dp), tint = titleColor)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("账号设置") },
                            leadingIcon = { Icon(AppIconsMedia.Settings, null, Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("account_open_settings"),
                            onClick = { menuOpen = false; onAccountSettings() },
                        )
                        DropdownMenuItem(
                            text = { Text("退出账号") },
                            leadingIcon = { Icon(AppIconsMedia.Logout, null, Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("account_logout"),
                            onClick = { menuOpen = false; onLogout() },
                        )
                    }
                }
            }
        }
        if (!overHero) {
            HorizontalDivider(color = Line.copy(alpha = 0.7f))
        }
    }
}
