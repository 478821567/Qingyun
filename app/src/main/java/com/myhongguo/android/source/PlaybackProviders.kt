package com.myhongguo.android.source

import com.hongguo.api.service.AppSource
import com.hongguo.api.service.Stream
import com.myhongguo.android.source.myline.MylineSource

/**
 * 取源线路抽象：把「如何拿到某一集的播放轨道」与播放壳解耦。
 *
 * 播放壳只依赖本接口，不再直接引用 AppSource，因此新增上游线路时
 * 只需要实现本接口并登记到 [PlaybackProviders]，播放器、弹幕、下载、
 * 续播等壳层逻辑完全不动。
 *
 * 轨道契约见 [Stream.VideoTrack]：url / backupUrls / spadeA / contentKey /
 * encrypt / definition / size / publicDurationSeconds。
 */
interface PlaybackProvider {
    /** 持久化与设置页使用的稳定标识，例如 ooiua / myline / official。 */
    val id: String

    /** 设置页展示名。 */
    val label: String

    /** 该线路是否已接入。未接入的线路只在设置页灰显，不参与取源与回退。 */
    val available: Boolean get() = true

    /** 取某一集的播放轨道。失败时抛异常，由 [PlaybackProviders] 决定是否回落其它线路。 */
    @Throws(Exception::class)
    fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack
}

/** 线路 1 OOIUA：每天跟随上游 OOIUa/hongguo-android 更新的主线路。 */
object OoiuaProvider : PlaybackProvider {
    override val id = "ooiua"
    override val label = "OOIUA"

    override fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        AppSource.fetch(vid, quality, seriesId)
}

/**
 * 线路 2 MYLINE：自维护 API 快照（方案 B）。
 *
 * 冻结在 `com.myhongguo.android.source.myline` 下的一份独立协议实现，与线路 1 不共享
 * 任何代码、配置和匿名设备身份。上游停更或改坏时线路 1 失效，本线路仍可独立取源，
 * 通常只需在上游出现签名/设备字段变更时人工打一次小补丁。
 */
object MylineProvider : PlaybackProvider {
    override val id = "myline"
    override val label = "MYLINE"

    override val available: Boolean get() = MylineSource.available

    override fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        bridge(MylineSource.apiFetch(vid, quality, seriesId))
}

/**
 * 线路 3 OFFICIAL：官网游客链路。
 *
 * 直接走 hongguoduanju.com 的匿名访客播放页，只对官网开放的剧集有效，
 * 且必须知道剧集编号；超出官网开放范围时抛异常，由调度层回落其它线路。
 */
object OfficialProvider : PlaybackProvider {
    override val id = "official"
    override val label = "OFFICIAL"

    override val available: Boolean get() = MylineSource.available

    override fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        bridge(MylineSource.officialFetch(vid, quality, seriesId))
}

/**
 * 线路 2、3 走的是独立副本，返回的是副本包里的 `Stream.VideoTrack`；壳层与播放器只知道
 * `com.hongguo.api.service.Stream.VideoTrack`。两者字段完全对应，这里逐字段搬运，
 * 使副本对壳层完全透明。字段增删时只需改这一处。
 */
private fun bridge(
    track: com.myhongguo.android.source.myline.service.Stream.VideoTrack,
): Stream.VideoTrack = Stream.VideoTrack().also { out ->
    out.url = track.url
    out.backupUrls.addAll(track.backupUrls)
    out.spadeA = track.spadeA
    out.encrypt = track.encrypt
    out.definition = track.definition
    out.size = track.size
    out.publicDurationSeconds = track.publicDurationSeconds
}

/**
 * 取源线路注册表与调度。
 *
 * 设置里选「自动」时按登记顺序尝试；选中某条线路时优先该线路，失败仍会
 * 回落到其它已接入线路，保证任何配置下都不会出现「选错线路就看不了正片」。
 */
object PlaybackProviders {
    const val AUTO = "auto"

    /**
     * 已登记线路；接入新上游时在此追加，顺序即「自动」模式的优先顺序。
     *
     * 顺序含义：主线路上游最新 → 自维护快照最稳定 → 官网游客链路覆盖最窄。
     * 前一条失败才顺延下一条，因此「自动」模式下任何一条可用都能出片。
     */
    private val registry: List<PlaybackProvider> =
        listOf(OoiuaProvider, MylineProvider, OfficialProvider)

    @Volatile
    private var selected: String = AUTO

    fun all(): List<PlaybackProvider> = registry

    /** 设置页可选的全部取值，auto 在最前。 */
    fun optionIds(): List<String> = listOf(AUTO) + registry.map { it.id }

    fun optionLabel(id: String): String = when (id) {
        AUTO -> "自动"
        else -> registry.firstOrNull { it.id == id }?.label ?: "自动"
    }

    /** 该线路当前是否可选（未接入的线路设置页灰显）。 */
    fun isAvailable(id: String): Boolean =
        id == AUTO || registry.firstOrNull { it.id == id }?.available == true

    /** 应用持久化设置；非法值一律回落到 auto。 */
    fun applySelected(id: String?) {
        selected = if (id != null && id in optionIds() && isAvailable(id)) id else AUTO
    }

    fun current(): String = selected

    /** 取源入口：按设置组装候选顺序，逐条尝试，全部失败才抛出最后一次异常。 */
    @Throws(Exception::class)
    fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack {
        val order = candidates()
        var last: Exception? = null
        for (provider in order) {
            try {
                return provider.fetch(vid, quality, seriesId)
            } catch (cancelled: InterruptedException) {
                Thread.currentThread().interrupt()
                throw cancelled
            } catch (failure: Exception) {
                last = failure
            }
        }
        throw last ?: IllegalStateException("没有可用的取源线路")
    }

    private fun candidates(): List<PlaybackProvider> {
        val usable = registry.filter { it.available }
        if (usable.isEmpty()) throw IllegalStateException("没有可用的取源线路")
        val current = selected
        if (current == AUTO) return usable
        val fixed = usable.firstOrNull { it.id == current } ?: return usable
        return listOf(fixed) + usable.filter { it.id != current }
    }
}
