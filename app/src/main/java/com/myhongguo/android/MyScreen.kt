package com.myhongguo.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hongguo.account.AccountSection

@Composable
internal fun MyScreen(
    state: HongguoUiState,
    model: HongguoViewModel,
    updateState: UpdateUiState,
    updateModel: UpdateViewModel,
    onOpenAccountSection: (AccountSection) -> Unit,
    accountName: String? = null,
    accountStatus: String = "登录后查看收藏、历史与预约",
    accountAvatar: String? = null,
    accountSignedIn: Boolean = false,
) {
    val openSettings = { model.selectTab(AppTab.SETTINGS) }
    val openAbout = { model.selectTab(AppTab.ABOUT) }
    val openLocalFavorites = { model.selectTab(AppTab.LOCAL_FAVORITES) }

    val navClearance = LocalNavClearance.current
    val accountCard: @Composable () -> Unit = {
        RefinedAccountCard(
            accountName = accountName,
            accountStatus = accountStatus,
            accountAvatar = accountAvatar,
            signedIn = accountSignedIn,
            onAccount = { onOpenAccountSection(AccountSection.FAVORITES) },
            onOpenAccountSection = onOpenAccountSection,
        )
    }
    val bento: @Composable () -> Unit = {
        MyBentoSection(
            latest = state.history.firstOrNull(),
            favoriteCount = state.chaseFavorites.size,
            historyCount = state.history.size,
            onContinue = { entry ->
                if (entry != null) model.openLibrary(entry) else model.selectTab(AppTab.HOME)
            },
            onFavorites = openLocalFavorites,
            onHistory = model::openPlayHistory,
        )
    }
    val downloadSummary by model.downloadManager.summary.collectAsStateWithLifecycle()
    val downloadStatus = when {
        downloadSummary.inProgressCount > 0 -> "下载中 ${downloadSummary.inProgressCount}"
        downloadSummary.pausedCount > 0 -> "已暂停 ${downloadSummary.pausedCount}"
        downloadSummary.completedCount > 0 -> "已下 ${downloadSummary.completedCount} 集"
        else -> null
    }
    val menu: @Composable (Modifier) -> Unit = { menuModifier ->
        MyMainMenuCard(
            updateState = updateState,
            downloadStatus = downloadStatus,
            onDownloads = model::openDownloadManager,
            onSettings = openSettings,
            onAbout = openAbout,
            onQuickUpdate = updateModel::checkForUpdates,
            modifier = menuModifier,
        )
    }

    // 横屏：账号卡与快捷数据在左，设置菜单在右；竖屏仍是原来的一整列。
    if (isWideLayout()) {
        val density = LocalDensity.current
        // 右栏只有一张菜单卡，跟左栏的账号卡保持同高。
        var accountCardHeight by remember { mutableStateOf(0.dp) }
        Box(Modifier.fillMaxSize().testTag("my_screen")) {
        WarmTwoPane(
            left = {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.onSizeChanged { accountCardHeight = with(density) { it.height.toDp() } }) {
                        accountCard()
                    }
                    bento()
                }
            },
            rightScroll = true,
            right = {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + navClearance),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    menu(if (accountCardHeight > 0.dp) Modifier.heightIn(min = accountCardHeight) else Modifier)
                }
            },
        )
        }
    } else {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("my_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        accountCard()
        bento()
        menu(Modifier)
    }
    }
}

@Composable
internal fun PageHeader(title: String, backLabel: String, backTag: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag(backTag)) {
            Icon(AppIcons.ArrowBack, backLabel, tint = Ink)
        }
        Text(title, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = title,
                color = if (enabled) Ink else Ink.copy(alpha = 0.55f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 19.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = Muted,
                uncheckedBorderColor = Muted,
                uncheckedTrackColor = Cream,
            ),
        )
    }
}

/** Account avatar over its placeholder; the placeholder stays while loading, without an avatar, or when the image fails. */
@Composable
internal fun AccountAvatarImage(url: String?) {
    if (url.isNullOrBlank()) return
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
        contentDescription = "账号头像",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
}
