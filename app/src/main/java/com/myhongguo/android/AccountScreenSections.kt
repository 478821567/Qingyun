// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountState
import com.hongguo.account.AccountViewModel


@Composable
internal fun AccountSignedInHero(
    state: AccountState,
    onAccountSettings: () -> Unit,
) {
    val profile = state.profile ?: return
    val displayName = profile.nickname.ifBlank { "红果用户" }
    val stats = state.stats?.takeIf { it.follows != null || it.fans != null || it.likes != null }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to AccountHeroStart,
                    0.76f to AccountHeroEnd,
                    1.0f to Canvas,
                ),
            ),
    ) {
        // Warm glow & subtle brand watermark, kept below the top edge so stickyHeader blends seamlessly
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .offset(x = 24.dp, y = (-4).dp)
                    .size(164.dp)
                    .background(Brush.radialGradient(listOf(AccountHeroGlow, Color.Transparent))),
            )
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 16.dp, y = 8.dp)
                    .size(96.dp)
                    .alpha(0.08f),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Canvas))),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFF06C49), Color(0xFFD94126))))
                        .border(2.5.dp, Color.White.copy(alpha = 0.52f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayName.trim().firstOrNull()?.toString() ?: "果",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    AccountAvatarImage(profile.avatarUrl)
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = displayName,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("account_profile"),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.22f),
                        ) {
                            Text(
                                text = "红果号 ${profile.id}",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (state.syncEnabled) Color(0x5730D158) else Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(
                                    1.dp,
                                    if (state.syncEnabled) Color(0x7382F5A0) else Color.White.copy(alpha = 0.26f),
                                    CircleShape,
                                )
                                .clickable(role = Role.Button, onClick = onAccountSettings),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (state.syncEnabled) Color(0xFF6BF096) else Color.White.copy(alpha = 0.65f)),
                                )
                                Text(
                                    text = if (state.syncEnabled) "同步已开启" else "同步已关闭",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (stats != null) {
                val statsShape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(statsShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), statsShape)
                        .padding(vertical = 11.dp)
                        .testTag("account_stats"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val items = listOf("关注" to stats.follows, "粉丝" to stats.fans, "获赞" to stats.likes)
                    items.forEachIndexed { index, (label, value) ->
                        if (index > 0) {
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(Color.White.copy(alpha = 0.22f)),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = value?.toString() ?: "–",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(label, color = Color.White.copy(alpha = 0.84f), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccountBrandHero(title: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to AccountHeroStart,
                    0.78f to AccountHeroEnd,
                    1.0f to Canvas,
                ),
            ),
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .offset(x = 24.dp, y = (-4).dp)
                    .size(164.dp)
                    .background(Brush.radialGradient(listOf(AccountHeroGlow, Color.Transparent))),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Canvas))),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val badgeShape = RoundedCornerShape(20.dp)
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .shadow(12.dp, badgeShape, ambientColor = Color.Black.copy(alpha = 0.25f))
                    .clip(badgeShape)
                    .background(Color.White.copy(alpha = 0.96f)),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(44.dp))
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Cinema-styled watch history card replacing the plain TextButton, echoing LibraryScreen's TheaterResumeCard. */
@Composable
internal fun AccountHistorySpotlightCard(
    latest: LibraryEntry?,
    historyCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF2B1814))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .testTag("account_open_history")
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (latest != null) {
            val ep = latest.episodeIndex.coerceAtLeast(1)
            val pct = if (latest.card.episodeCount > 0) {
                ((ep.toFloat() / latest.card.episodeCount).coerceIn(0.01f, 1f) * 100).toInt()
            } else null
            Cover(
                url = latest.card.cover,
                title = latest.card.title,
                modifier = Modifier
                    .width(48.dp)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.13f),
                ) {
                    Text(
                        text = if (historyCount > 0) "观看历史 · 共 $historyCount 部" else "观看历史",
                        color = Color(0xFFFFCEB6),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = latest.card.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = latest.completedCaption ?: "第 $ep 集 · ${libraryPositionLabel(latest.positionMs)}",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatchProgress(
                        entry = latest,
                        modifier = Modifier.weight(1f),
                        track = Color.White.copy(alpha = 0.24f),
                        fill = Color(0xFFFF896D),
                    )
                    if (pct != null) {
                        Text(
                            text = "$pct%",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Orange),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIconsMedia.History, null, Modifier.size(18.dp), tint = OnOrange)
                }
                Text("全部", color = Color.White.copy(alpha = 0.76f), fontSize = 10.sp)
            }
        } else {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIconsMedia.History, null, Modifier.size(20.dp), tint = Color(0xFFFFCEB6))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("观看历史", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("观看过的短剧会统一记录在这里", color = Color.White.copy(alpha = 0.74f), fontSize = 12.sp)
            }
            Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
internal fun AccountPendingProgressCard(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(StatusWarnSoft)
            .border(1.dp, StatusWarn.copy(alpha = 0.3f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("account_pending_progress"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(AppIconsMedia.CloudSync, null, Modifier.size(17.dp), tint = StatusWarn)
        Text(
            text = "还有 $count 条观看进度待确认 · 前往账号设置查看",
            color = Ink,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
        Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = StatusWarn)
    }
}

@Composable
internal fun AccountTopNoticeCard(
    message: String?,
    diagnostic: String?,
    diagnosticCopied: Boolean,
    onCopyDiagnostic: (String) -> Unit,
    onConsume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = Cream,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Line, shape),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            message?.let { text ->
                Text(text, color = Ink, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.testTag("account_message"))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                diagnostic?.let { info ->
                    TextButton(
                        onClick = { onCopyDiagnostic(info) },
                        modifier = Modifier.testTag("account_copy_diagnostic"),
                    ) { Text("复制诊断信息", fontSize = 12.sp) }
                    if (diagnosticCopied) {
                        Text(
                            "诊断信息已复制",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("account_diagnostic_copied"),
                        )
                    }
                }
                if (message != null) {
                    TextButton(onClick = onConsume) { Text("知道了", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
internal fun AccountAvatar(url: String?, size: Dp, initial: String? = null) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (initial != null) SoftOrange else Cream)
            .border(1.dp, if (initial != null) AccentBorder else Line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!initial.isNullOrBlank()) {
            Text(initial, color = AccentInk, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
        } else {
            Icon(AppIcons.Person, null, Modifier.size(size * 0.56f), tint = Muted)
        }
        AccountAvatarImage(url)
    }
}

internal fun decodeAccountQr(bytes: ByteArray?): androidx.compose.ui.graphics.ImageBitmap? {
    if (bytes == null || bytes.size > 1024 * 1024) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) return null
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
}
