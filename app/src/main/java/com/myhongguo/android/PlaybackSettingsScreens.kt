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
internal fun (source: UpdateSource, active: UpdateSource?): String {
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
