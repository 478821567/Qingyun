package com.myhongguo.android

import com.hongguo.api.service.AppSource
import com.hongguo.api.service.PlaybackDevice
import com.hongguo.api.service.PublicEpisodeSource
import com.myhongguo.android.config.RemoteConfigRepository
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Never expose provider response bodies, signed URLs or device identifiers in UI. */
fun readableFailure(error: Throwable, action: String): String =
    readableFailureBase(error, action) + detailSuffix(error)

/** 远程配置 log.show_error_detail 打开后，失败文案末尾附上接口名、HTTP 状态与业务 code。 */
private fun detailSuffix(error: Throwable): String {
    if (!RemoteConfigRepository.detailedErrorEnabled()) return ""
    val parts = generateSequence(error) { it.cause }.take(8).mapNotNull { item ->
        val name = item.javaClass.simpleName
        val message = item.message?.trim()?.takeIf { it.isNotEmpty() }?.let { sanitizeDetail(it) }
        if (message == null) name else name + "(" + message + ")"
    }.distinct().toList()
    if (parts.isEmpty()) return ""
    return "\n\n技术详情：" + parts.joinToString(" → ")
}

/** 链接和长数字串必须抹掉，免得把签名 URL 与设备标识带到界面上。 */
private fun sanitizeDetail(text: String): String {
    val stripped = text
        .replace(Regex("https?://\\S+"), "[链接]")
        .replace(Regex("\\d{6,}"), "[数字]")
    return if (stripped.length > 80) stripped.take(80) + "…" else stripped
}

@Suppress("CyclomaticComplexMethod", "ComplexCondition", "LongMethod") // TODO(P0): split complex conditions
private fun readableFailureBase(error: Throwable, action: String): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val hint = chain.joinToString(" ") { it.message.orEmpty() }.lowercase()
    // 上游自带文案只有“短且纯中文”才可以直接给用户看，其它一律换成固定人话，
    // 免得把接口名、状态码、英文键名这些技术原文推到播放页上。
    fun readableHint(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 40) return null
        if (text.any { ch -> ch.code < 128 && !ch.isWhitespace() && !ch.isDigit() }) return null
        return text
    }
    chain.firstNotNullOfOrNull { it as? NoNewRecommendationsException }?.let {
        return "推荐接口暂未返回新作品（最近已去重 ${it.remembered} 部），可稍后刷新，或切换其他分类继续发现。"
    }
    if (chain.any { it is PublicEpisodeSource.GuestUnavailableException }) {
        return "这集暂时取不到片源，可以稍后重试，或先看别的集。"
    }
    chain.filterIsInstance<PublicEpisodeSource.GuestPlaybackException>().firstOrNull()
        ?.let { readableHint(it.message) }?.let { return it }
    chain.firstNotNullOfOrNull { it as? AppSource.PlaybackRejectedException }?.let {
        return readableHint(it.message) ?: "播放服务暂时没响应，稍后重试即可。"
    }
    if (chain.any { it is AppSource.EmptyPlaybackResponseException }) {
        return "播放服务连续返回空响应，请稍后重试或选择其他集。"
    }
    val registration = chain.filterIsInstance<PlaybackDevice.RegistrationException>().firstOrNull()?.message
    return when {
        chain.any { it is UnknownHostException } -> "网络已切换，正在重连，请稍候。"
        chain.any { it is SocketTimeoutException } -> "网络已切换，正在重连，请稍候。"
        chain.any { it is SSLException } -> "安全连接失败，请检查网络和设备时间。"
        registration != null -> registration
        hint.contains("no space") || hint.contains("enospc") -> "设备存储空间不足，请清理空间后重试。"
        hint.contains("上游未返回数据") -> "内容服务暂未返回数据，请稍后重试。"
        hint.contains("empty_episodes") -> "暂时没有获取到可播放剧集，请稍后重试。"
        hint.contains("风控") || hint.contains("risk") || hint.contains("429") -> "片源服务暂时限制访问，请稍后重试。"
        hint.contains("bytevc2") -> "该集目前只有本机无法解码的 ByteVC2 片源，重试也无法播放，请选择其他集或稍后再试。"
        hint.contains("官网片源时长与完整分集不符") -> "官网返回的视频时长与本集不符，请选择其他集或稍后重试。"
        hint.contains("无直链") || hint.contains("video_model") || hint.contains("片源") -> "该集片源暂时不可用，可重试或选择其他集。"
        hint.contains("解密") || hint.contains("cenc") || hint.contains("decrypt") ||
            hint.contains("封装") || hint.contains("媒体校验") || hint.contains("密钥格式") ||
            hint.contains("媒体索引") || hint.contains("媒体样本") -> "该集媒体格式暂不支持，可重试或选择其他集。"
        else -> "${action}失败，正在重连，请稍候。"
    }
}
