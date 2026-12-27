package com.myhongguo.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.hongguo.account.protocol.RankEntry

@Composable
internal fun DramaTopThreePodium(topThree: List<RankEntry>, onOpen: (RankEntry) -> Unit) {
    // Visual podium order: 2nd (left) · 1st (center, elevated) · 3rd (right)
    val podium = listOf(topThree[1] to 2, topThree[0] to 1, topThree[2] to 3)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        podium.forEach { (entry, rank) ->
            val isFirst = rank == 1
            val medal = editorialRankMedalColor(rank)
            Column(
                modifier = Modifier
                    .weight(if (isFirst) 1.14f else 1f)
                    .padding(bottom = if (isFirst) 8.dp else 0.dp)
                    .clickable(role = Role.Button) { onOpen(entry) }
                    .testTag("rank_${entry.series.id}"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(DramaPosterRatio)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Cream)
                        .then(if (isFirst) Modifier.border(2.dp, medal, RoundedCornerShape(14.dp)) else Modifier),
                ) {
                    Cover(entry.series.cover, entry.series.title, Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(medal)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("TOP $rank", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    if (entry.heat.isNotBlank()) {
                        Text(
                            text = entry.heat,
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 7.dp, vertical = 5.dp),
                        )
                    }
                }
                Text(
                    text = entry.series.title,
                    color = Ink,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (entry.episodeCount > 0) "全 ${entry.episodeCount} 集" else "查看剧集",
                    color = Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun ActorTopThreePodium(topThree: List<ActorRankEntry>, onSearch: (ActorRankEntry) -> Unit) {
    val podium = listOf(topThree[1] to 2, topThree[0] to 1, topThree[2] to 3)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        podium.forEach { (entry, rank) ->
            val isFirst = rank == 1
            val medal = editorialRankMedalColor(rank)
            Surface(
                onClick = { onSearch(entry) },
                color = CardSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (isFirst) AccentBorder else Line),
                modifier = Modifier
                    .weight(if (isFirst) 1.12f else 1f)
                    .testTag("rank_actor_${entry.id}"),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (isFirst) 14.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(medal)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("TOP $rank", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isFirst) 56.dp else 46.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .then(if (isFirst) Modifier.border(2.dp, medal, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            entry.name.take(1),
                            color = Ink,
                            fontSize = if (isFirst) 20.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                        if (entry.avatar.isNotBlank()) {
                            AsyncImage(
                                model = entry.avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Text(
                        text = entry.name,
                        color = Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (entry.heat.isNotBlank()) {
                        Text(
                            text = entry.heat,
                            color = AccentInk,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActorRankRow(entry: ActorRankEntry, onSearch: () -> Unit) {
    Surface(
        onClick = onSearch,
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rank_actor_${entry.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (entry.rank > 0) entry.rank.toString() else "–",
                modifier = Modifier.widthIn(min = 24.dp),
                color = if (entry.rank in 1..3) editorialRankMedalColor(entry.rank) else Muted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Box(Modifier.size(46.dp).clip(CircleShape).background(Cream), contentAlignment = Alignment.Center) {
                Text(
                    entry.name.take(1),
                    color = Ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                if (entry.avatar.isNotBlank()) {
                    AsyncImage(
                        model = entry.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    entry.name,
                    color = Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.heat.isNotBlank()) {
                    Text(
                        entry.heat,
                        color = AccentInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.description.isNotBlank()) {
                    Text(
                        entry.description,
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(AppIcons.Search, contentDescription = "搜索${entry.name}的作品", tint = Muted, modifier = Modifier.size(18.dp))
        }
    }
}
