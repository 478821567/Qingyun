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
                        Icon(AppIconsMedia.SystemUpdate, null, Modifier.size(19.dp), tint = AccentInk)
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

/** 更新线路右侧展示值：自动命中时显示「自动 · 加速线路 1」，否则照常显示所选线路。 */
private fun updateSourceValue(source: UpdateSource, active: UpdateSource?): String {
    if (source != UpdateSource.AUTO || active == null || active == UpdateSource.AUTO) return source.label
    return "${source.label} · ${active.label}"
}
