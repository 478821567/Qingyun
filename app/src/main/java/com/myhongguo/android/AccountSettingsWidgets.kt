// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSection
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountState
import com.hongguo.account.AccountViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal fun accountSettingsStatusPill(state: AccountState): String = when (state.sessionStatus) {
    AccountSessionStatus.LOGGED_IN -> if (state.syncEnabled) "同步已开" else "已登录"
    AccountSessionStatus.WEBSITE_ONLY -> "待连接"
    AccountSessionStatus.NEEDS_VERIFICATION -> "待验证"
    AccountSessionStatus.RESTORING -> "确认中"
    AccountSessionStatus.SIGNED_OUT -> if (state.localClearFailed) "需清理" else "未登录"
}

internal fun formatAccountSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
}

/**
 * 软件设置 › 账号设置:
 * 账号状态概览、同步此后观看进度开关、待上报进度与手动刷新、账号主页入口及退出账号管理。
 */

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod") // TODO(P0): split身份卡信息行组装
internal fun AccountSettingsIdentityCard(
    state: AccountState,
    historyCount: Int,
    favoriteCount: Int,
    onOpenHistory: () -> Unit,
    signedIn: Boolean,
    onOpenAccount: () -> Unit,
    onOpenSection: (AccountSection) -> Unit,
    onRetryWebsite: () -> Unit,
    onVerifySaved: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val status = state.sessionStatus
    val avatarUrl = if (status == AccountSessionStatus.WEBSITE_ONLY) state.websiteProfile?.avatarUrl else state.profile?.avatarUrl
    val displayTitle = when (status) {
        AccountSessionStatus.LOGGED_IN -> state.profile?.nickname?.ifBlank { "红果用户" } ?: "红果用户"
        AccountSessionStatus.WEBSITE_ONLY -> state.websiteProfile?.nickname ?: "官网登录已保存"
        AccountSessionStatus.NEEDS_VERIFICATION -> state.profile?.nickname?.ifBlank { "已保存账号" } ?: "已保存账号"
        AccountSessionStatus.RESTORING -> "正在确认已保存账号"
        AccountSessionStatus.SIGNED_OUT -> "未登录红果账号"
    }
    val statusSubtitle = when (status) {
        AccountSessionStatus.LOGGED_IN -> "红果号 ${state.profile?.id.orEmpty()} · 账号已连接"
        AccountSessionStatus.WEBSITE_ONLY -> "官网已登录，手机云账号待连接"
        AccountSessionStatus.NEEDS_VERIFICATION -> "登录态需要重新验证后继续同步"
        AccountSessionStatus.RESTORING -> "正在读取本机加密登录态…"
        AccountSessionStatus.SIGNED_OUT -> "登录后可同步收藏并开启进度同步"
    }
    val dotColor = when (status) {
        AccountSessionStatus.LOGGED_IN -> StatusOk
        AccountSessionStatus.WEBSITE_ONLY, AccountSessionStatus.NEEDS_VERIFICATION -> StatusWarn
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(AccountCardStart, AccountCardEnd)))
            .border(1.dp, AccountCardBorder, shape)
            .testTag("account_settings_identity"),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAccount)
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
                        val initial = displayTitle.trim().firstOrNull()?.toString() ?: "果"
                        Text(initial, color = AccentInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(AppIcons.Person, null, Modifier.size(24.dp), tint = Muted)
                    }
                    AccountAvatarImage(avatarUrl)
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = displayTitle,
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
                        dotColor?.let { color ->
                            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                        }
                        Text(
                            text = statusSubtitle,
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
                        text = when (status) {
                            AccountSessionStatus.LOGGED_IN -> "我的账号"
                            AccountSessionStatus.SIGNED_OUT -> "去登录"
                            else -> "管理"
                        },
                        color = if (signedIn) Ink else AccentInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (signedIn) {
                HorizontalDivider(
                    color = Line,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 11.dp),
                ) {
                    AccountQuickStat(
                        value = historyCount.toString(),
                        label = "观看历史",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenHistory,
                    )
                    AccountQuickStat(
                        value = favoriteCount.toString(),
                        label = "收藏",
                        valueColor = AccentInk,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSection(AccountSection.FAVORITES) },
                    )
                    AccountQuickStat(
                        value = state.likes.size.toString(),
                        label = "点赞",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSection(AccountSection.LIKES) },
                    )
                    AccountQuickStat(
                        value = state.reservations.size.toString(),
                        label = "预约",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSection(AccountSection.RESERVATIONS) },
                    )
                }
            } else if (status == AccountSessionStatus.WEBSITE_ONLY || status == AccountSessionStatus.NEEDS_VERIFICATION) {
                HorizontalDivider(
                    color = Line,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                val isWebsiteOnly = status == AccountSessionStatus.WEBSITE_ONLY
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (!state.busy) Orange else Cream,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .testTag(if (isWebsiteOnly) "account_settings_retry_website" else "account_settings_verify")
                            .clickable(enabled = !state.busy) {
                                if (isWebsiteOnly) onRetryWebsite() else onVerifySaved()
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            if (state.busy) {
                                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = Muted)
                            }
                            Text(
                                text = when {
                                    state.busy && isWebsiteOnly -> "正在连接云账号…"
                                    state.busy -> "正在验证账号…"
                                    isWebsiteOnly -> "重试连接云账号"
                                    else -> "重新验证已保存账号"
                                },
                                color = if (!state.busy) OnOrange else Muted,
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
