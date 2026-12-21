package com.myhongguo.android

import com.myhongguo.android.source.PlaybackProviders
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myhongguo.android.danmaku.DanmakuEmojiPack
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountState
import com.hongguo.tv.DisplayMode
import com.hongguo.tv.TvMode
import com.hongguo.tv.findActivity
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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
private fun RefinedAccountCard(
    accountName: String?,
    accountStatus: String,
    accountAvatar: String?,
    signedIn: Boolean,
    onAccount: () -> Unit,
    onOpenAccountSection: (AccountSection) -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(AccountCardStart, AccountCardEnd)))
            .border(1.dp, AccountCardBorder, shape),
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.TopEnd) {
            Box(
                Modifier.offset(x = 28.dp, y = (-32).dp).size(136.dp)
                    .background(Brush.radialGradient(listOf(AccountCardGlow, Color.Transparent))),
            )
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.offset(x = 12.dp, y = (-12).dp).size(84.dp).alpha(0.05f),
            )
        }

        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("my_account_card")
                    .clickable(onClick = onAccount)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (signedIn) SoftOrange else Cream)
                        .border(if (signedIn) 1.5.dp else 1.dp, if (signedIn) AccentBorder else Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (signedIn) {
                        val initial = accountName?.trim()?.firstOrNull()?.toString() ?: "果"
                        Text(initial, color = AccentInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(AppIcons.Person, null, Modifier.size(24.dp), tint = Muted)
                    }
                    AccountAvatarImage(accountAvatar)
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = accountName ?: "登录红果账号",
                        color = Ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (signedIn) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(StatusOk))
                        }
                        Text(
                            text = accountStatus,
                            color = Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (signedIn) Cream else SoftOrange,
                ) {
                    Text(
                        text = if (signedIn) "我的账号" else "去登录",
                        color = if (signedIn) Ink else AccentInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (signedIn) {
                HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 16.dp))
                AccountShortcut("我的预约", Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("my_reservations")) {
                    onOpenAccountSection(AccountSection.RESERVATIONS)
                }
            }
        }
    }
}

@Composable
private fun AccountShortcut(label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Icon(AppIcons.ChevronRight, null, modifier = Modifier.size(16.dp), tint = Muted)
    }
}

@Composable
internal fun AccountQuickStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Ink,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun MyBentoSection(
    latest: LibraryEntry?,
    favoriteCount: Int,
    historyCount: Int,
    onContinue: (LibraryEntry?) -> Unit,
    onFavorites: () -> Unit,
    onHistory: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val posterWidth = minOf((maxWidth - 10.dp) * 7f / 12f, 168.dp)
        val titleLines = if (posterWidth < 132.dp * LocalDensity.current.fontScale) 3 else 2
        Row(Modifier.fillMaxWidth().height(posterWidth / DramaPosterRatio), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ContinueWatchingCard(latest, titleLines, Modifier.width(posterWidth), onClick = { onContinue(latest) })
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BentoStatTile(
                    label = "我的收藏",
                    count = favoriteCount,
                    icon = AppIcons.Star,
                    iconTint = AccentInk,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("my_favorites"),
                    onClick = onFavorites,
                )
                BentoStatTile(
                    label = "观看历史",
                    count = historyCount,
                    icon = AppIcons.History,
                    iconTint = StatusBlue,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("my_history"),
                    onClick = onHistory,
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(latest: LibraryEntry?, titleLines: Int, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val progress = latest?.completedCaption ?: when {
        latest == null -> "去首页找部好剧"
        latest.episodeIndex > 0 && latest.card.episodeCount > 0 -> {
            val percent = (100L * latest.episodeIndex / latest.card.episodeCount).coerceIn(1L, 100L)
            "第 ${latest.episodeIndex} 集 · 已看 $percent%"
        }
        latest.episodeIndex > 0 -> "第 ${latest.episodeIndex} 集 · ${libraryPositionLabel(latest.positionMs)}"
        latest.positionMs > 0 -> "看到 ${libraryPositionLabel(latest.positionMs)}"
        else -> "查看剧集"
    }
    Box(
        modifier.fillMaxHeight().clip(shape)
            .background(CardSurface)
            .border(1.dp, Line, shape)
            .testTag("my_continue_watching")
            .clickable(role = Role.Button, onClickLabel = if (latest == null) "前往首页" else "打开剧集详情", onClick = onClick),
    ) {
        if (latest != null) {
            Cover(latest.card.cover, latest.card.title, Modifier.matchParentSize().testTag("my_continue_poster"))
        } else {
            Box(Modifier.matchParentSize().background(SoftOrange).padding(bottom = 48.dp), contentAlignment = Alignment.Center) {
                Icon(AppIcons.PlayCircle, null, modifier = Modifier.size(36.dp), tint = AccentInk)
            }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(
                    0f to Color.Transparent,
                    .25f to Color.Black.copy(alpha = .68f),
                    1f to Color.Black.copy(alpha = .91f),
                ))
                .padding(start = 11.dp, end = 11.dp, top = 32.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            PosterCaption("继续观看", 10.sp, 12.sp, Color(0xFFFFCEB6), FontWeight.SemiBold)
            PosterCaption(
                latest?.card?.title ?: "还没有观看记录", 13.sp, 20.sp, Color.White, FontWeight.Bold,
                maxLines = titleLines, modifier = Modifier.weight(1f, fill = false),
            )
            PosterCaption(progress, 10.sp, 12.sp, Color.White.copy(alpha = .9f))
            if (latest != null) WatchProgress(latest, Modifier.padding(top = 3.dp),
                track = Color.White.copy(alpha = .32f), fill = Color(0xFFFF896D))
        }
    }
}

@Composable
private fun PosterCaption(
    text: String, minSize: TextUnit, maxSize: TextUnit, color: Color,
    weight: FontWeight = FontWeight.Normal, maxLines: Int = 1, modifier: Modifier = Modifier,
) {
    BasicText(
        text, modifier,
        style = LocalTextStyle.current.copy(color = color, fontWeight = weight, lineHeight = 1.18.em, letterSpacing = 0.sp),
        autoSize = TextAutoSize.StepBased(minSize, maxSize, 1.sp),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BentoStatTile(
    label: String,
    count: Int,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Line, shape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = CardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp), tint = iconTint)
                Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
            }
            Spacer(Modifier.height(6.dp))
            Text(label, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count 部", color = Muted, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MyMainMenuCard(
    updateState: UpdateUiState,
    downloadStatus: String?,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onQuickUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val update = updateState.update
    Surface(
        shape = shape,
        color = CardSurface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape),
    ) {
        Column {
            MyMainMenuRow(
                title = "软件设置",
                subtitle = "外观 · 播放 · 账号 · 存储",
                icon = AppIcons.Settings,
                tag = "my_settings",
                onClick = onSettings,
            )
            HorizontalDivider(
                color = Line.copy(alpha = 0.55f),
                modifier = Modifier.padding(start = 64.dp, end = 16.dp),
            )
            val pct = updateState.downloadProgress?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
            val ready = !updateState.downloading && updateState.downloadedFile != null && update != null
            MyMainMenuRow(
                title = "关于软件",
                subtitle = when {
                    updateState.downloading -> if (pct != null) "后台下载更新中 $pct%" else "后台下载更新中…"
                    ready -> "v${update.versionName} 已下载就绪 · 点此安装"
                    update != null -> "发现新版本 v${update.versionName} · 版本与许可"
                    else -> "我的红果 v${BuildConfig.VERSION_NAME} · 检查更新"
                },
                icon = AppIcons.Info,
                tag = "my_about",
                onClick = onAbout,
                showDot = update != null,
            ) {
                val badge = when {
                    updateState.downloading -> if (pct != null) "下载 $pct%" else "下载中"
                    ready -> "待安装"
                    update != null -> "新版 ${update.versionName}"
                    else -> null
                }
                if (badge == null) {
                    MyMenuStatus("v${BuildConfig.VERSION_NAME}")
                } else {
                    Surface(
                        shape = CircleShape,
                        color = if (ready) StatusOkSoft else SoftOrange,
                        modifier = Modifier
                            .testTag("my_update_badge")
                            .clickable(onClick = onQuickUpdate),
                    ) {
                        Text(
                            text = badge,
                            color = if (ready) StatusOk else AccentInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyMenuStatus(text: String) {
    Text(text, color = Muted, fontSize = 12.sp, maxLines = 1)
}

@Composable
private fun MyMainMenuRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
    showDot: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(36.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(19.dp), tint = Ink)
            }
            if (showDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Orange)
                        .border(1.5.dp, CardSurface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
        Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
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
internal fun SystemSettingsScreen(
    state: HongguoUiState,
    accountState: AccountState = AccountState(),
    onAppearance: () -> Unit,
    onPlayback: () -> Unit,
    onAccount: () -> Unit,
    onStorage: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { cacheBytes = CacheStorage.measure(context).totalBytes }

    val navClearance = LocalNavClearance.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHeader("软件设置", "返回我的", "settings_back", onBack)
        val shape = RoundedCornerShape(22.dp)
        Surface(
            shape = shape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, shape),
        ) {
            Column {
                SettingsHubRow(
                    title = "外观设置",
                    subtitle = "外观模式、底栏与电视模式",
                    pill = null,
                    icon = AppIcons.Palette,
                    iconBg = SoftOrange,
                    iconTint = AccentInk,
                    tag = "settings_theme",
                    onClick = onAppearance,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                )
                SettingsHubRow(
                    title = "播放设置",
                    subtitle = "连播、画中画、画质、倍速、弹幕与手势",
                    pill = playbackSpeedLabel(state.playbackSpeed),
                    icon = AppIcons.PlayCircle,
                    iconBg = StatusBlueSoft,
                    iconTint = StatusBlue,
                    tag = "settings_playback",
                    onClick = onPlayback,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                )
                SettingsHubRow(
                    title = "账号设置",
                    subtitle = "登录状态、观看进度同步与云端管理",
                    pill = accountSettingsStatusPill(accountState),
                    icon = AppIcons.ManageAccounts,
                    iconBg = StatusWarnSoft,
                    iconTint = StatusWarn,
                    tag = "settings_account",
                    onClick = onAccount,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                )
                SettingsHubRow(
                    title = "存储设置",
                    subtitle = "查看缓存占用与清理缓存",
                    pill = cacheBytes?.let(CacheStorage::formatBytes) ?: "计算中…",
                    icon = AppIcons.Storage,
                    iconBg = StatusOkSoft,
                    iconTint = StatusOk,
                    tag = "settings_storage",
                    onClick = onStorage,
                )
            }
        }
    }
}

@Composable
private fun SettingsHubRow(
    title: String,
    subtitle: String,
    pill: String?,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = iconTint)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (pill != null) {
            Surface(shape = CircleShape, color = Cream) {
                Text(
                    text = pill,
                    color = Ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
        Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
    }
}

/** 外观设置: 主题样式 + 外观模式 + 底栏样式. Preserves theme_screen / theme_option_* / theme_mode_* / settings_navbar_* tags. */
@Composable
internal fun ThemeStyleScreen(state: HongguoUiState, model: HongguoViewModel, onBack: () -> Unit) {
    val cardShape = RoundedCornerShape(22.dp)
    val navClearance = LocalNavClearance.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("theme_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("外观设置", "返回软件设置", "theme_back", onBack)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("外观模式", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val current = state.themeMode.orDefaultFor()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Cream)
                        .padding(4.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = current == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) CardSurface else Color.Transparent)
                                .selectable(selected = selected, role = Role.RadioButton) { model.setThemeMode(mode) }
                                .testTag("theme_mode_${mode.key}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) AccentInk else Muted,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
                Text(
                    text = "三套主题均有浅色与深色；沉浸暗场的刷剧画面始终保持深色。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            NavBarStyleSetting(state.navBarStyle, model::setNavBarStyle)
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            DisplayModeSetting()
        }
    }
}

/** 播放线路右侧展示值：自动命中时显示「自动 · OOIUA」，让用户知道自动落在了哪条线路。 */
private fun playbackSourceValue(sourceId: String): String {
    val label = PlaybackProviders.optionLabel(sourceId)
    if (sourceId != PlaybackProviders.AUTO) return label
    val hit = PlaybackProviders.recentHitLabel() ?: return label
    return "$label · $hit"
}

/** 播放线路副标题：自动模式说明排序依据，并带上本次进程最近一次命中的线路。 */
private fun playbackSourceSubtitle(sourceId: String): String {
    if (sourceId != PlaybackProviders.AUTO) return "固定使用该线路，失败时依次回退其余线路"
    val hit = PlaybackProviders.recentHitLabel()
    return if (hit == null) "自动：按健康度依次尝试可用线路" else "自动：按健康度已命中 · $hit"
}

/** 更新线路右侧展示值：自动命中时显示「自动 · 加速线路 1」，否则照常显示所选线路。 */
private fun updateSourceValue(source: UpdateSource, active: UpdateSource?): String {
    if (source != UpdateSource.AUTO || active == null || active == UpdateSource.AUTO) return source.label
    return "${source.label} · ${active.label}"
}

@Composable
internal fun PlaybackSourceCard(
    state: HongguoUiState,
    model: HongguoViewModel,
    cardShape: RoundedCornerShape,
) {
    // 播放线路：壳层不动，只切换上游取源实现；未接入的线路灰显不可选。
    Surface(
        shape = cardShape,
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Line, cardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("播放线路", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = playbackSourceSubtitle(state.playbackSource),
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
                Text(
                    text = playbackSourceValue(state.playbackSource),
                    color = AccentInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlaybackProviders.optionIds().forEach { sourceId ->
                    val selected = state.playbackSource == sourceId
                    val usable = PlaybackProviders.isAvailable(sourceId)
                    val chipShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(chipShape)
                            .background(if (selected) SoftOrange else Canvas)
                            .border(
                                width = 1.dp,
                                color = if (selected) Orange else Color.Transparent,
                                shape = chipShape,
                            )
                            .selectable(
                                selected = selected,
                                enabled = usable,
                                role = Role.RadioButton,
                            ) { model.setPlaybackSource(sourceId) }
                            .testTag("settings_source_$sourceId"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = PlaybackProviders.optionLabel(sourceId),
                            color = when {
                                !usable -> Muted.copy(alpha = 0.55f)
                                selected -> AccentInk
                                else -> Ink
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackSettingsScreen(state: HongguoUiState, model: HongguoViewModel, onBack: () -> Unit) {
    val cardShape = RoundedCornerShape(22.dp)
    val navClearance = LocalNavClearance.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("playback_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("播放设置", "返回软件设置", "playback_back", onBack)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column {
                SettingSwitch(
                    title = "自动连播下一集",
                    subtitle = "本集结束后自动切集，也可上下滑动切换",
                    checked = state.autoPlayNext,
                    tag = "settings_autoplay",
                    onChange = model::setAutoPlayNext,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                SettingSwitch(
                    title = "播放退出回首页",
                    subtitle = "回看历史播放时退出,回退到首页推荐",
                    checked = state.exitPlaybackToHome,
                    tag = "settings_exit_to_home",
                    onChange = model::setExitPlaybackToHome,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                SettingSwitch(
                    title = "后台播放（息屏听剧）",
                    subtitle = if (state.backgroundPlayback) "切出应用或锁屏时继续播放音频；与「返回桌面自动画中画」互斥，已自动关闭后者"
                    else "切出应用或锁屏时继续播放音频；开启通知权限后锁屏与通知栏才显示播控；与「返回桌面自动画中画」互斥",
                    checked = state.backgroundPlayback,
                    tag = "settings_background_playback",
                    onChange = model::setBackgroundPlayback,
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                SettingSwitch(
                    title = "返回桌面时自动进入画中画",
                    subtitle = if (state.autoPictureInPicture) "播放时按主页键或手势返回桌面，可在小窗中继续观看；与「后台播放」互斥，已自动关闭后者"
                    else "播放时按主页键或用手势返回桌面，可在小窗中继续观看；与「后台播放」互斥",
                    checked = state.autoPictureInPicture,
                    tag = "settings_auto_pip",
                    onChange = model::setAutoPictureInPicture,
                )
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("默认播放清晰度", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "默认自动，本集无所选档位时自动匹配最接近画质",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Text(
                        text = playbackQualityLabel(state.playbackQuality),
                        color = AccentInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlaybackQualities.forEach { quality ->
                        val selected = state.playbackQuality == quality
                        val label = playbackQualityLabel(quality)
                        val tagId = quality.ifEmpty { "auto" }
                        val chipShape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(chipShape)
                                .background(if (selected) SoftOrange else Canvas)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) Orange else Color.Transparent,
                                    shape = chipShape,
                                )
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    model.setDefaultPlaybackQuality(quality)
                                }
                                .testTag("settings_quality_$tagId"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AccentInk else Ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("默认播放倍速", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = playbackSpeedLabel(state.playbackSpeed),
                        color = AccentInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlaybackSpeeds.chunked(4).forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { speed ->
                                val selected = state.playbackSpeed == speed
                                val label = playbackSpeedLabel(speed)
                                val chipShape = RoundedCornerShape(12.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                        .clip(chipShape)
                                        .background(if (selected) SoftOrange else Canvas)
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) Orange else Color.Transparent,
                                            shape = chipShape,
                                        )
                                        .selectable(selected = selected, role = Role.RadioButton) {
                                            model.setPlaybackSpeed(speed)
                                        }
                                        .testTag("settings_speed_$label"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) AccentInk else Ink,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            SettingSwitch(
                title = "默认开启官方弹幕",
                subtitle = "播放页仍可随时微调显示区域、字号与透明度",
                checked = state.danmaku.enabled,
                tag = "settings_danmaku",
                onChange = model::setDanmakuEnabled,
            )
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape)
                .testTag("settings_gestures_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("横屏手势设置", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "设为切换剧集后，上滑播放下一集，下滑播放上一集。",
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
                LandscapeGestureDiagram(state.playerGestures, Modifier.align(Alignment.CenterHorizontally))
                PlaybackGestureOptionGroup(
                    title = "左侧上下滑动",
                    currentLabel = state.playerGestures.leftVertical.label,
                    options = LandscapeVerticalGesture.entries,
                    selected = state.playerGestures.leftVertical,
                    labelOf = { it.label },
                    tagOf = { "settings_gesture_left_${it.key}" },
                    onSelect = model::setLandscapeLeftGesture,
                )
                HorizontalDivider(color = Line.copy(alpha = 0.55f))
                PlaybackGestureOptionGroup(
                    title = "中间上下滑动",
                    currentLabel = state.playerGestures.middleVertical.label,
                    options = LandscapeVerticalGesture.entries,
                    selected = state.playerGestures.middleVertical,
                    labelOf = { it.label },
                    tagOf = { "settings_gesture_middle_${it.key}" },
                    onSelect = model::setLandscapeMiddleGesture,
                    modifier = Modifier.testTag("settings_gesture_middle"),
                )
                HorizontalDivider(color = Line.copy(alpha = 0.55f))
                PlaybackGestureOptionGroup(
                    title = "右侧上下滑动",
                    currentLabel = state.playerGestures.rightVertical.label,
                    options = LandscapeVerticalGesture.entries,
                    selected = state.playerGestures.rightVertical,
                    labelOf = { it.label },
                    tagOf = { "settings_gesture_right_${it.key}" },
                    onSelect = model::setLandscapeRightGesture,
                )
                HorizontalDivider(color = Line.copy(alpha = 0.55f))
                PlaybackGestureOptionGroup(
                    title = "横向左右滑动",
                    currentLabel = state.playerGestures.horizontal.label,
                    options = LandscapeHorizontalGesture.entries,
                    selected = state.playerGestures.horizontal,
                    labelOf = { it.label },
                    tagOf = { "settings_gesture_horizontal_${it.key}" },
                    onSelect = model::setLandscapeHorizontalGesture,
                )
                Text(
                    text = "长按画面可临时加速。长按后下滑锁定倍速，再次长按下滑解除。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun LandscapeGestureDiagram(settings: PlayerGestureSettings, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val regions = listOf(
        Triple("左侧", "left", settings.leftVertical),
        Triple("中间", "middle", settings.middleVertical),
        Triple("右侧", "right", settings.rightVertical),
    )
    Row(
        modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(min = 112.dp).aspectRatio(2.2f)
            .clip(shape).background(Canvas).border(1.dp, Line, shape).testTag("settings_gesture_diagram"),
    ) {
        regions.forEachIndexed { index, (position, tag, action) ->
            if (index > 0) VerticalDivider(modifier = Modifier.fillMaxHeight(), color = Line)
            val center = index == 1
            val icon = when (action) {
                LandscapeVerticalGesture.BRIGHTNESS -> AppIcons.Brightness
                LandscapeVerticalGesture.SWITCH_EPISODE -> AppIcons.SwapVert
                LandscapeVerticalGesture.VOLUME -> AppIcons.VolumeUp
                LandscapeVerticalGesture.NONE -> AppIcons.Remove
            }
            Column(
                Modifier.weight(1f).fillMaxHeight().background(if (center) SoftOrange else Canvas)
                    .padding(horizontal = 4.dp).testTag("settings_gesture_diagram_$tag")
                    .semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Text(position, color = Muted, fontSize = 11.sp)
                Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = if (center) AccentInk else Ink)
                Text(action.label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun <T> PlaybackGestureOptionGroup(
    title: String,
    currentLabel: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    tagOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(currentLabel, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                val chipShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(chipShape)
                        .background(if (isSelected) SoftOrange else Canvas)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) Orange else Color.Transparent,
                            shape = chipShape,
                        )
                        .selectable(selected = isSelected, role = Role.RadioButton) {
                            onSelect(option)
                        }
                        .testTag(tagOf(option)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelOf(option),
                        color = if (isSelected) AccentInk else Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 存储设置: 实时展示视频/封面/更新包缓存占用并支持单项与一键清理. */
@Composable
internal fun StorageSettingsScreen(
    updateState: UpdateUiState,
    updateModel: UpdateViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(CacheSnapshot()) }
    var loading by remember { mutableStateOf(true) }
    var clearing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var measureTick by remember { mutableStateOf(0) }

    // 进入页面、回到前台、更新包下载状态变化时都重新测量，避免停留期间一直显示旧数值。
    LaunchedEffect(measureTick, updateState.downloading) {
        snapshot = CacheStorage.measure(context)
        loading = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        measureTick++
    }

    fun clearSingle(category: CacheCategory, label: String) {
        if (clearing) return
        if (category == CacheCategory.UPDATES && updateState.downloading) {
            feedback = "更新包正在下载中，暂不可清理"
            return
        }
        val before = when (category) {
            CacheCategory.MEDIA -> snapshot.mediaBytes
            CacheCategory.IMAGE -> snapshot.imageBytes
            CacheCategory.UPDATES -> snapshot.updatesBytes
        }
        if (before <= 0L) {
            feedback = "$label 暂无可清理内容"
            return
        }
        clearing = true
        scope.launch {
            snapshot = CacheStorage.clear(context, category, allowUpdatesCleanup = !updateState.downloading)
            if (category == CacheCategory.UPDATES && !updateState.downloading) {
                updateModel.clearDownloadedFile()
            }
            if (category == CacheCategory.IMAGE) DanmakuEmojiPack.invalidate()
            val remaining = when (category) {
                CacheCategory.MEDIA -> snapshot.mediaBytes
                CacheCategory.IMAGE -> snapshot.imageBytes
                CacheCategory.UPDATES -> snapshot.updatesBytes
            }
            feedback = if (remaining > 0L) {
                "$label 已清理，仍有 ${CacheStorage.formatBytes(remaining)} 在使用中"
            } else {
                "已清理$label（释放 ${CacheStorage.formatBytes(before)}）"
            }
            clearing = false
        }
    }

    fun clearAll() {
        if (clearing) return
        if (snapshot.totalBytes <= 0L) {
            feedback = "暂无可清理的缓存"
            return
        }
        val before = snapshot.totalBytes
        clearing = true
        scope.launch {
            val allowUpdates = !updateState.downloading
            snapshot = CacheStorage.clearAll(context, allowUpdatesCleanup = allowUpdates)
            if (allowUpdates) updateModel.clearDownloadedFile()
            DanmakuEmojiPack.invalidate()
            val freed = (before - snapshot.totalBytes).coerceAtLeast(0L)
            feedback = if (allowUpdates) "已清理全部缓存（释放 ${CacheStorage.formatBytes(freed)}）"
            else "已清理视频与图片缓存，正在下载的更新包已跳过"
            clearing = false
        }
    }

    val cardShape = RoundedCornerShape(22.dp)
    val navClearance = LocalNavClearance.current
    var exportingCrash by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("storage_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("存储设置", "返回软件设置", "storage_back", onBack)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("当前缓存占用", color = Muted, fontSize = 12.sp)
                        Text(
                            text = if (loading) "计算中…" else CacheStorage.formatBytes(snapshot.totalBytes),
                            color = Ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Surface(shape = CircleShape, color = Cream) {
                        Text(
                            text = if (snapshot.totalBytes > 0L) "均可安全清理" else "空间整洁",
                            color = Muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // 3-segment proportional bar
                val total = snapshot.totalBytes.coerceAtLeast(1L).toFloat()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Cream),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (snapshot.mediaBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.mediaBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(Orange),
                        )
                    }
                    if (snapshot.imageBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.imageBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(StatusBlue),
                        )
                    }
                    if (snapshot.updatesBytes > 0L) {
                        Box(
                            Modifier
                                .weight((snapshot.updatesBytes / total).coerceAtLeast(0.03f))
                                .fillMaxHeight()
                                .background(StatusOk),
                        )
                    }
                }

                // Legend
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CacheLegendDot("视频", CacheStorage.formatBytes(snapshot.mediaBytes), Orange)
                    CacheLegendDot("图片", CacheStorage.formatBytes(snapshot.imageBytes), StatusBlue)
                    CacheLegendDot("安装包", CacheStorage.formatBytes(snapshot.updatesBytes), StatusOk)
                }

                val canClearAll = !loading && !clearing
                val hasCache = snapshot.totalBytes > 0L
                Surface(
                    shape = CircleShape,
                    color = if (hasCache) Orange else Cream,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .testTag("storage_clear_all")
                        .clickable(enabled = canClearAll, onClick = ::clearAll),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        if (clearing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Muted)
                        } else {
                            Icon(
                                AppIcons.Delete,
                                null,
                                Modifier.size(17.dp),
                                tint = if (hasCache) OnOrange else Muted,
                            )
                        }
                        Text(
                            text = when {
                                clearing -> "正在清理缓存…"
                                hasCache -> "一键清理全部缓存（${CacheStorage.formatBytes(snapshot.totalBytes)}）"
                                else -> "暂无缓存可清理"
                            },
                            color = if (hasCache) OnOrange else Muted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                feedback?.let { message ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StatusOkSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(AppIcons.VerifiedUser, null, Modifier.size(16.dp), tint = StatusOk)
                            Text(message, color = StatusOk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column {
                CacheItemRow(
                    title = "视频播放缓存",
                    subtitle = "剧集分段缓冲与预加载文件（当前未启用磁盘缓存）",
                    bytes = snapshot.mediaBytes,
                    dotColor = Orange,
                    enabled = !loading && !clearing,
                    tag = "storage_clear_media",
                    onClear = { clearSingle(CacheCategory.MEDIA, "视频播放缓存") },
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CacheItemRow(
                    title = "封面图片缓存",
                    subtitle = "封面图、推荐回帧图与弹幕表情包",
                    bytes = snapshot.imageBytes,
                    dotColor = StatusBlue,
                    enabled = !loading && !clearing,
                    tag = "storage_clear_image",
                    onClear = { clearSingle(CacheCategory.IMAGE, "封面图片缓存") },
                )
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CacheItemRow(
                    title = "更新安装包",
                    subtitle = if (updateState.downloading) "正在下载更新包，暂不可清理" else "已下载待安装或残留的 APK",
                    bytes = snapshot.updatesBytes,
                    dotColor = StatusOk,
                    enabled = !loading && !clearing && !updateState.downloading,
                    tag = "storage_clear_updates",
                    onClear = { clearSingle(CacheCategory.UPDATES, "更新安装包") },
                )
            }
        }
        // 崩溃黑匣子导出口：闪退记录只存在 App 私有目录，用户遇到闪退后可以从这里导出一份发给开发者。
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("崩溃诊断日志", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "应用闪退时自动记录的堆栈和当时的播放上下文，仅保存在本机，导出后可发给开发者排查。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                Surface(
                    shape = CircleShape,
                    color = if (exportingCrash) Cream else SoftOrange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .testTag("storage_export_crash")
                        .clickable(enabled = !exportingCrash) {
                            exportingCrash = true
                            scope.launch {
                                val text = CrashLogger.exportText(context)
                                if (text.isBlank()) {
                                    feedback = "暂无崩溃记录，说明最近没有闪退过"
                                } else {
                                    val stamp = java.text.SimpleDateFormat(
                                        "yyyyMMdd-HHmmss",
                                        java.util.Locale.ROOT,
                                    ).format(java.util.Date())
                                    val dir = context.getExternalFilesDir("crash-export")
                                        ?: java.io.File(context.filesDir, "crash-export")
                                    dir.mkdirs()
                                    val target = java.io.File(dir, "qy-crash-$stamp.txt")
                                    val ok = runCatching {
                                        target.writeText(text)
                                        true
                                    }.getOrDefault(false)
                                    feedback = if (ok) "已导出到 ${target.absolutePath}" else "导出失败，请重试"
                                }
                                exportingCrash = false
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = if (exportingCrash) "正在导出…" else "导出崩溃诊断日志",
                            color = if (exportingCrash) Muted else AccentInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, RoundedCornerShape(18.dp)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    AppIcons.VerifiedUser,
                    null,
                    Modifier.padding(top = 1.dp).size(16.dp),
                    tint = StatusOk,
                )
                Text(
                    text = "清理缓存仅删除临时播放与图片文件，不会移除登录状态、收藏与观看记录。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun CacheLegendDot(label: String, size: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text("$label $size", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun CacheItemRow(
    title: String,
    subtitle: String,
    bytes: Long,
    dotColor: Color,
    enabled: Boolean,
    tag: String,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(CacheStorage.formatBytes(bytes), color = Muted, fontSize = 12.sp)
            }
            Text(subtitle, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Surface(
            shape = CircleShape,
            color = if (enabled) Cream else Color.Transparent,
            modifier = Modifier
                .clip(CircleShape)
                .testTag(tag)
                .clickable(enabled = enabled, onClick = onClear),
        ) {
            Text(
                text = if (bytes > 0L) "清理" else "暂无",
                color = if (enabled) Ink else Muted.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** 关于软件：应用版本、更新设置和开源许可。 */
@Composable
internal fun AboutSoftwareScreen(
    state: HongguoUiState,
    model: HongguoViewModel,
    updateState: UpdateUiState,
    updateModel: UpdateViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(22.dp)
    val navClearance = LocalNavClearance.current
    val update = updateState.update
    var upstream by remember { mutableStateOf(emptyList<UpstreamWatch.Line>()) }
    LaunchedEffect(Unit) { upstream = UpstreamWatch.refresh(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("about_screen")
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp + navClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("关于软件", "返回我的", "about_back", onBack)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Canvas)
                        .border(1.dp, Line, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(34.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("我的红果", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Android ${BuildConfig.VERSION_NAME}",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_check")
                        .clickable(onClick = updateModel::checkForUpdates)
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SoftOrange),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(AppIcons.SystemUpdate, null, Modifier.size(19.dp), tint = AccentInk)
                    }
                    val pct = updateState.downloadProgress?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("检查更新", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = when {
                                updateState.downloading -> if (pct != null) "正在后台下载更新 $pct%，完成后自动安装" else "正在后台下载更新，完成后自动安装"
                                updateState.downloadedFile != null && update != null -> "v${update.versionName} 已校验就绪，点此安装"
                                updateState.checking -> "正在检查新版本…"
                                update != null -> "发现新版 v${update.versionName}，点此下载"
                                else -> "当前已是最新版本"
                            },
                            color = Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (updateState.checking) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentInk)
                    } else if (updateState.downloading) {
                        Surface(shape = CircleShape, color = SoftOrange) {
                            Text(
                                text = if (pct != null) "$pct%" else "下载中",
                                color = AccentInk,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    } else if (updateState.downloadedFile != null && update != null) {
                        Surface(shape = CircleShape, color = StatusOk) {
                            Text(
                                text = "安装",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    } else if (update != null) {
                        Surface(shape = CircleShape, color = Orange) {
                            Text(
                                text = "NEW",
                                color = OnOrange,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
                }

                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )

                SettingSwitch(
                    title = "启动时检查更新",
                    subtitle = "后台静默检查，下载与安装仍需确认",
                    checked = updateState.automaticChecksEnabled,
                    tag = "settings_auto_update",
                    onChange = updateModel::setAutomaticChecksEnabled,
                )

                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_update_source")
                        .clickable(enabled = !updateState.downloading) {
                            val entries = UpdateSource.entries
                            val next = entries[(entries.indexOf(updateState.source) + 1) % entries.size]
                            updateModel.selectSource(next)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("更新线路", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(updateSourceValue(updateState.source, updateState.activeSource), color = AccentInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
                    }
                }
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_upstream_actions")
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(UpstreamWatch.ACTIONS_URL)),
                                )
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("上游构建", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (upstream.isEmpty()) {
                            Text("正在查询上游版本", color = Muted, fontSize = 12.sp)
                        } else {
                            upstream.forEach { line ->
                                Text(
                                    text = line.text,
                                    color = if (line.fresh) AccentInk else Muted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
                }
                // 播放线路单独成卡，和上游构建之间留出间隙，不再连在一起。
            }
        }
        PlaybackSourceCard(state, model, cardShape)
        Surface(
            shape = cardShape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Line, cardShape),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.UPDATE_REPOSITORY}")),
                                )
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("开源项目与发布页", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(BuildConfig.UPDATE_REPOSITORY, color = Muted, fontSize = 12.sp)
                }
                HorizontalDivider(
                    color = Line.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("开源许可", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("GPL-3.0-only", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PreviewNav(p: HongguoPalette) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(p.card),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(4) { i ->
            Box(
                Modifier
                    .size(width = 6.dp, height = 3.dp)
                    .clip(CircleShape)
                    .background(if (i == 0) p.accent else p.line),
            )
        }
    }
}

@Composable
private fun DisplayModeSetting() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(TvMode.read(context)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("界面模式", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Cream)
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DisplayMode.entries.forEach { option ->
                val selected = mode == option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) CardSurface else Color.Transparent)
                        .selectable(selected = selected, role = Role.RadioButton) {
                            mode = option
                            val activity = context.findActivity()
                            if (activity != null) TvMode.applySelectionFromPhone(activity, option)
                            else TvMode.write(context, option)
                        }
                        .testTag("settings_display_mode_${option.key}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option.label,
                        color = if (selected) AccentInk else Muted,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
        Text(
            text = "自动识别电视与机顶盒；选择「电视」可立即切换至遥控器大屏界面，在电视版「我的」中可随时切回。",
            color = Muted,
            fontSize = 12.sp,
            lineHeight = 19.sp,
        )
    }
}

/** 底栏样式: two-way choice, applied immediately so the bar below changes while the user watches. */
@Composable
private fun NavBarStyleSetting(selected: NavBarStyle, onSelect: (NavBarStyle) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("底栏样式", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("液态玻璃：页面在半透明胶囊下滚动，Android 12 及以上有模糊与折射效果", color = Muted, fontSize = 12.sp, lineHeight = 19.sp)
        }
        val pill = rememberTabIndicator()
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Cream)
                .padding(3.dp)
                .slidingPill(pill, selected, CardSurface, corner = 10.dp)
                .selectableGroup(),
        ) {
            NavBarStyle.entries.forEach { style ->
                val isSelected = style == selected
                Box(
                    Modifier
                        .weight(1f)
                        .tabAnchor(pill, style)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(style) }
                        .testTag("settings_navbar_${style.key}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = style.label,
                        color = if (isSelected) Ink else Muted,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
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
