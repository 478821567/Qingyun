package com.myhongguo.android

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

internal suspend fun <T> updateCheckResult(check: suspend () -> T): Result<T> = try {
    Result.success(check())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

internal fun updateFailure(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(6).toList()
    return when {
        causes.any { it.message == "UPDATE_CHECK_TIMEOUT" } -> "当前线路连接超时，可切换加速线路后重试。"
        causes.any { it.message.orEmpty().startsWith("UPDATE_MANIFEST_") || it.message.orEmpty().startsWith("UPDATE_APK_") } ->
            "更新信息校验失败，请切换线路或稍后重试。"
        causes.any { it.message.orEmpty().startsWith("UPDATE_CHECK_") } -> "更新线路暂不可用，请切换其他线路或稍后重试。"
        causes.any { it is SocketTimeoutException } -> "连接超时，请检查网络后重试。"
        causes.any { it is UnknownHostException || it is SSLException } -> "无法连接更新服务，请检查网络或稍后重试。"
        else -> {
            val message = error.message.orEmpty()
            if (message.isNotBlank() && message.length <= 120 && !message.contains(Regex("https?://|[?&](token|sig|key)=", RegexOption.IGNORE_CASE))) message
            else "操作未完成，请稍后重试。"
        }
    }
}
