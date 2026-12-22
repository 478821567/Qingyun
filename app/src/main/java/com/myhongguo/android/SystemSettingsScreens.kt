package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongguo.account.AccountState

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
                    icon = AppIconsMedia.Palette,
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
                    pill = playbackSpeedLabel(state.settings.playbackSpeed),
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
                    icon = AppIconsMedia.ManageAccounts,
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
                    icon = AppIconsMedia.Storage,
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
