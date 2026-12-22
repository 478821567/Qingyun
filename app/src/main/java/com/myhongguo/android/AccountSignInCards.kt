package com.myhongguo.android

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongguo.account.AccountSessionStatus

/** 官网会话可用但云端手机账号尚未连接时的说明卡片。 */
@Composable
internal fun WebsiteOnlyAccountCard(
    state: com.hongguo.account.AccountState,
    onRetry: () -> Unit,
    onRequestLogout: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Surface(
        shape = shape,
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
            .border(1.dp, Line, shape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .testTag("account_website_only"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.websiteProfile?.takeIf { it.nickname != null || it.avatarUrl != null }?.let { website ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccountAvatar(
                        url = website.avatarUrl,
                        size = 46.dp,
                        initial = website.nickname?.trim()?.firstOrNull()?.toString(),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = website.nickname ?: "红果用户",
                            color = Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("account_website_name"),
                        )
                        Text("官网会话有效 · 手机云账号待连接", color = StatusWarn, fontSize = 12.sp)
                    }
                }
            }
            Text(
                text = "官网登录已加密保存在本机。可直接重试，无需重新获取验证码。连接后即可查看收藏、点赞与预约，也可以开启进度同步。",
                color = Muted,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
            Button(
                onClick = onRetry,
                enabled = !state.busy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("account_retry_website"),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = OnOrange)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (state.busy) "正在连接账号…" else "重试连接账号", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRequestLogout,
                enabled = !state.busy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("account_website_logout"),
            ) {
                Text("退出已保存的官网登录", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** 已保存账号需要重新验证或本机资料不可读时的恢复卡片。 */
@Composable
internal fun AccountRecoveryCard(
    state: com.hongguo.account.AccountState,
    sessionStatus: com.hongguo.account.AccountSessionStatus,
    localResetRequired: Boolean,
    onRefresh: () -> Unit,
    onRequestLogout: () -> Unit,
) {
        val shape = RoundedCornerShape(20.dp)
        Surface(
            shape = shape,
            color = CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp)
                .border(1.dp, AccentBorder, shape),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccountAvatar(
                        url = state.profile?.avatarUrl,
                        size = 44.dp,
                        initial = state.profile?.nickname?.trim()?.firstOrNull()?.toString(),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (localResetRequired) "恢复本机账号登录" else "已保存的账号等待验证",
                            color = Ink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        state.profile?.let { profile ->
                            Text(
                                text = "${profile.nickname.ifBlank { "红果用户" }} · 账号 ${profile.id}",
                                color = StatusWarn,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Text(
                    text = if (sessionStatus == AccountSessionStatus.NEEDS_VERIFICATION) {
                        "恢复网络后可重新验证；也可以退出已保存的账号后重新登录。"
                    } else {
                        "本机登录资料未能读取。清除已保存的登录态后可重新登录，未登录时的记录会继续保留。"
                    },
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (sessionStatus == AccountSessionStatus.NEEDS_VERIFICATION) {
                        Button(
                            onClick = onRefresh,
                            enabled = !state.busy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("account_verify_saved"),
                        ) {
                            Text("重新验证已保存账号", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = onRequestLogout,
                        enabled = !state.busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .then(if (sessionStatus != AccountSessionStatus.NEEDS_VERIFICATION) Modifier.fillMaxWidth() else Modifier)
                            .heightIn(min = 42.dp)
                            .testTag("account_clear_saved"),
                    ) {
                        Text(
                            text = if (localResetRequired) "清除本机保存的登录态" else "退出已保存账号",
                            color = AccentInk,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
}

/** 登录状态提示项；登录前后三个分支原本各写一份，现统一走这里。 */
internal fun LazyListScope.accountNoticeItem(
    state: com.hongguo.account.AccountState,
    diagnosticCopied: Boolean,
    topPadding: androidx.compose.ui.unit.Dp,
    onCopyDiagnostic: (String) -> Unit,
    onConsume: () -> Unit,
) {
    item(key = "account_notice") {
        AccountTopNoticeCard(
            message = state.message,
            diagnostic = state.loginDiagnostic,
            diagnosticCopied = diagnosticCopied,
            onCopyDiagnostic = onCopyDiagnostic,
            onConsume = onConsume,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = topPadding),
        )
    }
}
