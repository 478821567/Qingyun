package com.myhongguo.android.source

import com.hongguo.api.playback.AndroidPlaybackProfile
import com.hongguo.api.service.AppSource
import com.hongguo.api.service.Stream
import java.util.concurrent.TimeUnit

/**
 * hongguoTV 线路：只走由 N3urda/hongguoTV 派生、本体已内置的单集取源实现
 * （MobilePlayerV5 / video_model v5，见 MobilePlayerV5.kt 头部注释 6672b55），
 * 与主张路（OOIUA 的全量路线回退链）互为备份。
 *
 * 实现方式：通过 AppSource 的路线枚举（ModelRoute）直接调用指定 reader，
 * 不改动 com.hongguo.api 这些会被上游同步覆盖的文件；因此上游同步覆盖之后
 * 本线路依然可用，只在 AppSource 内部结构变化时自动回落到主张路。
 */
object TvRoute {
    private const val DEADLINE_SECONDS = 20L

    /** 优先尝试的路线名，按 hongguoTV 派生实现的可靠性排序。 */
    private val ROUTE_ORDER = listOf("SINGLE_V5", "MOBILE_V5", "TAB_V5", "LEGACY_SINGLE", "LEGACY_MULTI")

    fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack {
        val identity = identity()
        val identityClass = identity.javaClass
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(DEADLINE_SECONDS)

        var last: Exception? = null
        for (route in routes(ROUTE_ORDER)) {
            val reader = route.reader ?: continue
            val get = reader.javaClass.methods.firstOrNull {
                it.name == "get" && it.parameterTypes.size == 4 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == String::class.java &&
                    it.parameterTypes[2].isAssignableFrom(identityClass) &&
                    it.parameterTypes[3] == java.lang.Long.TYPE
            } ?: continue
            try {
                val track = get.invoke(reader, vid, quality, identity, deadline) as? Stream.VideoTrack
                if (track != null && !track.url.isNullOrBlank()) return track
            } catch (failure: java.lang.reflect.InvocationTargetException) {
                last = (failure.targetException as? Exception) ?: failure
            } catch (failure: Exception) {
                last = failure
            }
        }
        throw last ?: IllegalStateException("hongguoTV 线路未取到片源")
    }

    /** 反射读取 AppSource 内部的路线枚举实例。 */
    private fun routes(order: List<String>): List<RouteHandle> {
        val enumClass = Class.forName("com.hongguo.api.service.AppSource\$ModelRoute")
        val constants = enumClass.enumConstants?.filterNotNull()?.filterIsInstance<Enum<*>>() ?: return emptyList()
        val readerField = enumClass.getDeclaredField("reader").apply { isAccessible = true }
        return order.mapNotNull { name ->
            val constant = constants.firstOrNull { it.name == name } ?: return@mapNotNull null
            RouteHandle(readerField.get(constant))
        }
    }

    /** 取播放设备身份；缓存为空时现注册一个，注册失败则本线路不可用。 */
    private fun identity(): Any {
        val sourceClass = AppSource::class.java
        val field = sourceClass.getDeclaredField("playbackIdentities").apply { isAccessible = true }
        val cache = field.get(null)
        if (cache != null) {
            val snapshot = cache.javaClass.getMethod("snapshot").invoke(cache)
            if (snapshot != null) {
                val identity = snapshot.javaClass.getField("identity").get(snapshot)
                if (identity != null) return identity
            }
        }
        val deviceClass = Class.forName("com.hongguo.api.service.PlaybackDevice")
        val hardware = AndroidPlaybackProfile::class.java.getField("DEFAULT_HARDWARE").get(null)
        val fresh = deviceClass.getDeclaredMethod("freshWithHardware", AndroidPlaybackProfile.Hardware::class.java)
            .apply { isAccessible = true }
        return fresh.invoke(null, hardware) ?: throw IllegalStateException("hongguoTV 线路缺少播放设备身份")
    }

    private class RouteHandle(val reader: Any?)
}

/** hongguoTV 线路：与 OOIUA 线路互补，任一线路故障仍可播放。 */
object TvProvider : PlaybackProvider {
    override val id = "hongguotv"
    override val label = "N3urda"

    override fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        TvRoute.fetch(vid, quality, seriesId)
}
