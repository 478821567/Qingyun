package com.myhongguo.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hongguo.account.AccountViewModel

@Composable
internal fun DetailActions(
    card: DramaCard,
    detail: DramaDetail?,
    favorite: Boolean,
    episodeLabel: Int?,
    loading: Boolean,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = model::openPlayer,
            enabled = detail != null && detail.episodes.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_player"),
        ) {
            Icon(AppIcons.PlayFilled, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    episodeLabel != null -> "立即播放 第 $episodeLabel 集"
                    detail != null -> "暂无可播放剧集"
                    loading -> "正在读取选集…"
                    else -> "暂时无法播放"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val accountState by accountModel.state.collectAsStateWithLifecycle()
        val busy = card.id in accountState.favoriteBusyIds
        val uncertain = card.id in accountState.favoriteUncertainIds
        val favoriteLabel = when {
            busy -> "正在同步收藏"
            uncertain -> "核对收藏状态"
            favorite -> "取消收藏"
            else -> "加入收藏"
        }
        // Single Unified Favorite Button
        Surface(
            onClick = { model.toggleFavorite(card) },
            enabled = !busy,
            shape = RoundedCornerShape(14.dp),
            color = if (favorite) SoftOrange else CardSurface,
            border = BorderStroke(1.dp, if (favorite) AccentBorder else Line),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("favorite_toggle")
                .semantics { contentDescription = favoriteLabel },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentInk)
                } else {
                    Icon(
                        imageVector = if (favorite) AppIcons.StarFilled else AppIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (favorite) AccentInk else Ink,
                    )
                }
                Text(
                    text = if (uncertain) "核对" else if (favorite) "已收藏" else "收藏",
                    color = if (favorite) AccentInk else Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 简介：三行折叠，超过 68 字给「展开 / 收起」。 */
@Composable
internal fun DetailSummary(
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("简介", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (summary.length > 68) {
                Text(
                    text = if (expanded) "收起" else "展开",
                    color = AccentInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggle)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("detail_summary_toggle"),
                )
            }
        }
        Text(
            text = summary,
            color = Muted,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun DetailPosterLightbox(url: String, title: String, wide: Boolean, onDismiss: () -> Unit) {
    // 旋转时按横竖屏重建 Dialog，否则 window 的 decorFitsSystemWindows 不会跟着变。
    key(wide) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                // 横屏让遮罩铺到状态栏区域；竖屏保持原来的窗口内边距。
                decorFitsSystemWindows = !wide,
            ),
        ) {
            if (wide) {
                // 横屏：不透明原图铺满、0.36 透黑底和状态栏压图一致，点任意位置关闭。
                val view = LocalView.current
                LaunchedEffect(Unit) {
                    (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f))
                        .clickable(onClick = onDismiss)
                        .testTag("detail_poster_lightbox"),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                        contentDescription = "$title 原图海报",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.92f))
                        .clickable(onClick = onDismiss)
                        .testTag("detail_poster_lightbox"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                            contentDescription = "$title 原图海报",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                        Text(
                            text = "完整海报 · 点击任意位置关闭",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(16.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Icon(AppIcons.Close, contentDescription = "关闭原图", tint = Color.White)
                    }
                }
            }
        }
    }
}

/** 演员表: 横向头像行，点击演员展开简介；上游未返回数据时隐藏。 */
@Composable
internal fun CastSection(cast: List<CastMember>) {
    var expandedId by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("演员表", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(cast, key = { it.id }) { member ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .width(68.dp)
                        .clickable(enabled = member.intro.isNotBlank()) {
                            expandedId = if (expandedId == member.id) null else member.id
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .border(1.dp, Line, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (member.avatar.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(member.avatar).crossfade(true).build(),
                                contentDescription = member.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                            )
                        } else {
                            Text(member.name.take(1), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        text = member.name,
                        color = Ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (member.role.isBlank()) "演员" else "饰 ${member.role}",
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val selected = cast.firstOrNull { it.id == expandedId }
        if (selected != null && selected.intro.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardSurface,
                border = BorderStroke(1.dp, Line),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(selected.name, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(selected.intro, color = Muted, fontSize = 12.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}
