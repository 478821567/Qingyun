package com.myhongguo.android

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel

/**
 * 播放器页面用到的剧集卡片与收藏派生状态。
 *
 * @property downloadedEpisodeIds 本地已下载完成的剧集 id。
 * @property latestDownloadedEpisodeIds 供异步回调读取的最新已下载剧集 id。
 */
internal class EpisodePagerCards(
    val downloadedEpisodeIds: Set<String>,
    val latestDownloadedEpisodeIds: State<Set<String>>,
    val visibleIndex: Int,
    val visibleEpisode: Episode,
    val favorite: Boolean,
    val following: FollowingEntry?,
    val toggleFollowing: (() -> Unit)?,
    val favoriteBusy: Boolean,
    val anyFavorite: Boolean,
    val card: DramaCard,
)

/**
 * 汇总下载进度、当前可见剧集与收藏状态，并消费账号侧的提示消息。
 */
@Composable
internal fun rememberEpisodePagerCards(
    state: HongguoUiState,
    model: HongguoViewModel,
    detail: DramaDetail,
    pager: PagerState,
    selected: Int,
    active: Boolean,
    accountModel: AccountViewModel?,
): EpisodePagerCards {
    val allDownloads by model.downloadManager.downloads.collectAsStateWithLifecycle()
    val downloadedEpisodeIds = remember(detail.id, allDownloads) {
        allDownloads.filter { it.series.id == detail.id && it.state == DownloadState.COMPLETED }
            .mapTo(HashSet()) { it.episode.id }
    }
    val latestDownloadedEpisodeIds = rememberUpdatedState(downloadedEpisodeIds)
    val visibleIndex = (if (state.lastTransitionAutomatic && !pager.isScrollInProgress) selected else pager.currentPage)
        .coerceIn(detail.episodes.indices)
    val visibleEpisode = detail.episodes[visibleIndex]
    val favorite = state.chaseFavorites.any { it.entry.card.id == detail.id }
    val following = state.following.firstOrNull { it.card.id == detail.id }
    val toggleFollowing: (() -> Unit)? = if (active && state.followingReady) {
        { model.toggleFollowing(detail) }
    } else null
    val cloudState = accountModel?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(active, cloudState?.message) {
        val msg = cloudState?.message ?: return@LaunchedEffect
        if (active) {
            accountModel.consumeMessage()
            model.showPlayerNotice(msg)
        }
    }
    val favoriteBusy = cloudState?.favoriteBusyIds?.contains(detail.id) == true
    val anyFavorite = favorite || (cloudState?.let { account ->
        account.sessionStatus == AccountSessionStatus.LOGGED_IN && account.favorites.any { it.card.id == detail.id }
    } == true)
    val card = state.series.selectedCard
        ?: DramaCard(detail.id, detail.title, detail.cover, detail.episodes.size, detail.summary)
    return EpisodePagerCards(
        downloadedEpisodeIds = downloadedEpisodeIds,
        latestDownloadedEpisodeIds = latestDownloadedEpisodeIds,
        visibleIndex = visibleIndex,
        visibleEpisode = visibleEpisode,
        favorite = favorite,
        following = following,
        toggleFollowing = toggleFollowing,
        favoriteBusy = favoriteBusy,
        anyFavorite = anyFavorite,
        card = card,
    )
}
