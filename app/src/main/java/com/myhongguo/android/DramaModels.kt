package com.myhongguo.android

import com.hongguo.api.service.ProgressiveMedia

data class DramaCard(
    val id: String,
    val title: String,
    val cover: String,
    val episodeCount: Int,
    val summary: String,
    val firstEpisodeVid: String = "",
    val commentCount: Long = 0,
)

data class Episode(val id: String, val index: Int, val title: String, val commentCount: Long = 0)

/** One entry of the detail payload's celebrities list; upstream may omit any field. */
data class CastMember(
    val id: String,
    val name: String,
    val role: String,
    val avatar: String,
    val intro: String,
)

data class DramaDetail(
    val id: String,
    val title: String,
    val cover: String,
    val summary: String,
    val episodes: List<Episode>,
    /** Empty when the platform returns no cast data; the detail page hides the section then. */
    val cast: List<CastMember> = emptyList(),
    /** Official heat text from the detail payload, e.g. "红果热度值8480万". */
    val heatText: String = "",
    /** Numeric heat, shown when the text is absent. */
    val hotScore: Long = 0,
    /** Followers/favorites count from the detail payload. */
    val favorites: Long = 0,
    /** True for a running series, false for a completed series, null when unspecified. */
    val serializing: Boolean? = null,
    val updateFrequency: String = "",
)

data class DramaPage(
    val items: List<DramaCard>,
    val hasMore: Boolean,
    val nextOffset: Int,
    val retryNeeded: Boolean = false,
)

data class PreparedVideo(
    val episodeId: String,
    val path: String,
    val requestId: Long = 0,
    val session: ProgressiveMedia.Session? = null,
    val qualityLabel: String = "",
    /** 本次实际命中的取源线路展示名，例如 OOIUA；来自线路缓存或历史路径时为空。 */
    val providerLabel: String = "",
)
