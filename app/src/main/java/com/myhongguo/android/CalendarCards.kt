package com.myhongguo.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel

@Composable
internal fun CalendarFeaturedLeadCard(
    card: DramaCard,
    badge: String,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        color = CardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream),
            ) {
                Cover(card.cover, card.title, Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Orange)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (card.episodeCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SoftOrange)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text("全 ${card.episodeCount} 集", color = AccentText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    text = card.title,
                    color = Ink,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.summary.isNotBlank()) {
                    Text(
                        text = card.summary,
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = onPlay,
                    shape = CircleShape,
                    color = Orange,
                    modifier = Modifier.padding(top = 2.dp).heightIn(min = 34.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(AppIcons.PlayFilled, contentDescription = null, tint = OnOrange, modifier = Modifier.size(14.dp))
                        Text("立即看", color = OnOrange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpcomingScheduleList(
    account: com.hongguo.account.AccountState,
    accountModel: AccountViewModel,
    onOpenDrama: (DramaCard) -> Unit,
    onOpenAccount: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (account.sessionStatus != AccountSessionStatus.LOGGED_IN) {
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIconsMedia.CalendarMonth, null, tint = Muted, modifier = Modifier.size(36.dp))
            Text("登录后查看预约上线排期", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "连接红果账号后，将自动同步你在官方和本机预约的待上线新剧及预计上线日期。",
                color = Muted,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onOpenAccount, shape = RoundedCornerShape(12.dp)) {
                Text("登录红果账号")
            }
        }
        return
    }
    val upcoming = account.reservations
        .filter { it.card.id !in account.reservationOnlineIds }
        .sortedWith(compareBy<LibraryEntry>({ if (it.updatedAt > 0L) 0 else 1 }, { it.updatedAt }))
    val online = account.reservations.filter { it.card.id in account.reservationOnlineIds }
    val grouped = upcoming.groupBy { entry ->
        releaseDateHeading(account.reservationReleaseTexts[entry.card.id].orEmpty(), entry.updatedAt)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("calendar_upcoming_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        account.reservationsError?.let { err ->
            item { AccountNotice(err, "重试", onRefresh, !account.busy, "calendar_upcoming_error") }
        }
        if (upcoming.isEmpty() && online.isEmpty() && account.reservationsError == null) {
            item {
                EmptyPrompt(
                    title = if (account.busy) "正在同步预约排期…" else "暂无预约中的新剧",
                    subtitle = "在剧集详情页的相关待上线作品中预约后，这里会按上线时间自动排期展示。",
                )
            }
        }
        if (online.isNotEmpty()) {
            item(key = "heading_online") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(StatusOk))
                    Text("已上线 · 可立即观看", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier.clip(CircleShape).background(StatusOkSoft).padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("${online.size} 部", color = StatusOk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            items(online, key = { "online_${it.card.id}" }) { entry ->
                OnlineReservationCard(entry, account, accountModel, onOpenDrama)
            }
        }
        grouped.forEach { (heading, entries) ->
            item(key = "heading_$heading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Orange))
                    Text(heading, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${entries.size} 部", color = Muted, fontSize = 12.sp)
                }
            }
            items(entries, key = { "upcoming_${heading}_${it.card.id}" }) { entry ->
                UpcomingReservationCard(
                    entry = entry,
                    label = releaseLabel(account.reservationReleaseTexts[entry.card.id].orEmpty(), entry.updatedAt)
                        .ifEmpty { "待公布上线时间" },
                    account = account,
                    accountModel = accountModel,
                )
            }
        }
    }
}
