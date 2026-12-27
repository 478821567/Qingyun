package com.hongguo.account.protocol

import com.hongguo.api.service.PlaybackDevice
import com.hongguo.api.util.Crypto
import java.security.MessageDigest

/** 官方推荐卡片的曝光统计元数据，仅在内存用于向推荐服务回报曝光过滤信号，不落盘。 */
data class GuessImpression(
    val groupId: String,
    val recommendInfo: String,
    val contentType: Int = 1,
    val showType: Int = 407,
)

data class GuessCard(
    val series: Series,
    val episodeCount: Int,
    val impression: GuessImpression? = null,
    val firstEpisodeVid: String = "",
)

/** 官方单列推荐首屏声明的续刷单元；只含协议分页标识，不含凭据。 */
data class GuessFlow(val cellId: String, val planId: String, val versionTag: String)

internal data class GuessCheckpoint(
    val session: String,
    val offset: Int,
    val flow: GuessFlow,
    val unsigned: Boolean,
    val deviceKey: String,
    val pendingRecFilterInfo: List<String>,
)

internal fun deviceKey(identity: PlaybackDevice.Identity?): String {
    if (identity == null) return ""
    val ids = listOf(identity.deviceId, identity.iid, identity.cdid).joinToString("\u0000")
    return Crypto.hex(MessageDigest.getInstance("SHA-256").digest(ids.toByteArray()))
}

/**
 * One server batch. [restarted] means the server pagination was dropped (rejected, host rotated or identity
 * changed), so this batch is a new offset-0 round. [served] counts the rows the server sent before filtering.
 */
data class GuessBatch(val items: List<GuessCard>, val session: String, val restarted: Boolean = false, val served: Int = 0)
