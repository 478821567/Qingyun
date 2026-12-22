package com.myhongguo.android

import com.hongguo.account.loadEpisodeComments
import com.hongguo.account.sendEpisodeComment
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentPage
import com.myhongguo.android.comments.SeriesReviewApi
import com.myhongguo.android.comments.SeriesReviewPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

internal suspend fun HongguoViewModel.preloadReviewSummary(seriesId: String) {
    if (state.value.series.detail?.id != seriesId || state.value.series.reviewFirstPage != null) return
    try {
        loadSeriesReviews(seriesId, 0)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        // The entry remains available. Opening it can retry and show any error in the panel.
    }
}

internal suspend fun HongguoViewModel.loadSeriesReviews(seriesId: String, offset: Int): SeriesReviewPage {
    val version = detailVersion
    val current = state.value
    if (offset == 0 && current.series.detail?.id == seriesId) current.series.reviewFirstPage?.let { return it }
    val page = SeriesReviewApi.repository.page(seriesId, offset)
    if (offset == 0) mutableState.update {
        if (version == detailVersion && it.series.detail?.id == seriesId) it.copy(
                                                                                series = it.series.copy(reviewFirstPage = page),
                                                                            ) else it
    }
    return page
}

internal suspend fun HongguoViewModel.loadEpisodeComments(seriesId: String, episodeId: String, cursor: String? = null,
                                         expectedOwner: String? = episodeCommentOwner): EpisodeCommentPage =
    accounts.loadEpisodeComments(seriesId, episodeId, cursor, expectedOwner)

internal suspend fun HongguoViewModel.sendEpisodeComment(seriesId: String, episodeId: String, text: String,
                                         expectedOwner: String? = episodeCommentOwner): EpisodeComment? =
    accounts.sendEpisodeComment(seriesId, episodeId, text, expectedOwner)

internal fun HongguoViewModel.visibleHistoryFor(id: String, owner: String?): LibraryEntry? =
    state.value.takeIf { it.historyOwnerId == owner }?.history?.firstOrNull { it.card.id == id }

// The unprefixed keys belong to guest playback saved by earlier versions.

internal fun HongguoViewModel.resumeKey(owner: String?, seriesId: String): String =
    if (owner == null) seriesId else "account.${owner.length}.$owner.$seriesId"
