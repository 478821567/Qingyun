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
internal fun () {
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
internal fun (selected: NavBarStyle, onSelect: (NavBarStyle) -> Unit) {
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
