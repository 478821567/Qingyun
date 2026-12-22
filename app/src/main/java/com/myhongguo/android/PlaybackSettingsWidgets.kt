// SPDX-License-Identifier: GPL-3.0-only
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
internal fun LandscapeGestureDiagram(settings: PlayerGestureSettings, modifier: Modifier = Modifier) {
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
internal fun <T> PlaybackGestureOptionGroup(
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
internal fun DisplayModeSetting() {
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
internal fun NavBarStyleSetting(selected: NavBarStyle, onSelect: (NavBarStyle) -> Unit) {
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
