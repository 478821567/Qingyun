package com.myhongguo.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongguo.account.AccountViewModel

/** One reserved drama that has already gone online in the schedule list. */
@Composable
internal fun OnlineReservationCard(
    entry: LibraryEntry,
    account: com.hongguo.account.AccountState,
    accountModel: AccountViewModel,
    onOpenDrama: (DramaCard) -> Unit,
) {
    Surface(
        onClick = { onOpenDrama(entry.card) },
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(56.dp).aspectRatio(DramaPosterRatio).clip(RoundedCornerShape(10.dp)).background(Cream),
            ) {
                Cover(entry.card.cover, entry.card.title, Modifier.fillMaxSize())
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    entry.card.title,
                    color = Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.card.episodeCount > 0) {
                    Text("全 ${entry.card.episodeCount} 集", color = Muted, fontSize = 11.sp)
                }
                Text("已上线 · 点击立即观看", color = StatusOk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                CancelReservationButton(entry.card, account, accountModel)
            }
            Surface(shape = CircleShape, color = Orange) {
                Text(
                    "去观看",
                    color = OnOrange,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** One upcoming reserved drama with its tear-off release badge. */
@Composable
internal fun UpcomingReservationCard(
    entry: LibraryEntry,
    label: String,
    account: com.hongguo.account.AccountState,
    accountModel: AccountViewModel,
) {
    val (topStamp, bottomStamp) = parseScheduleTearOff(label)
    Surface(
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScheduleTearOffBadge(
                topLabel = topStamp,
                bottomLabel = bottomStamp,
                highlighted = bottomStamp == "明日" || bottomStamp == "今日",
            )
            Box(
                Modifier.width(52.dp).aspectRatio(DramaPosterRatio).clip(RoundedCornerShape(10.dp)).background(Cream),
            ) {
                Cover(entry.card.cover, entry.card.title, Modifier.fillMaxSize())
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    entry.card.title,
                    color = Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    label,
                    color = AccentInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CancelReservationButton(entry.card, account, accountModel)
            }
        }
    }
}
