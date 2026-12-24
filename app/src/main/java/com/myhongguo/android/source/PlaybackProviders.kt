package com.myhongguo.android.source

import com.hongguo.api.service.AppSource
import com.hongguo.api.service.Stream
import com.myhongguo.android.CrashLogger
import com.myhongguo.android.PlaybackDiag
import com.myhongguo.android.source.myline.MylineSource
import java.util.concurrent.ConcurrentHashMap

/**
 * 取源线路抽象：把「如何拿到某一集的播放轨道」与播放壳解耦。
 *
 * 播放壳只依赖本接口，不再直接引用 AppSource，因此新增上游线路时
 * 只需要实现本接口并登记到 [PlaybackProviders]，播放器、弹幕、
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

    /**
     * 主线路依赖 Config 初始化（assets/upstream.json）。初始化失败时 AppSource 内部状态不完整，
     * 再让它参与取源只会把空指针一类异常抛进播放链路，所以这里跟随初始化结果置灰。
     */
    override val available: Boolean get() = MainlineState.available

    override fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        AppSource.fetch(vid, quality, seriesId)
}

/** 主线路初始化状态，由 HongguoApplication 在 Config 初始化后写入。 */
object MainlineState {
    @Volatile
    var available: Boolean = true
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

    /**
     * 自动模式的健康度记录：线路 id → 最近一次成功取源的时间戳。
     *
     * 取源成功立即刷新时间戳，失败则删除该条记录。效果是：成功过的线路优先复用，
     * 刚失败过的线路退回登记顺序后排，下一次请求不会在坏线路上白等一轮超时。
     * 只存在内存里，进程重启后回到登记顺序，避免一次偶发失败被长期固化。
     */
    private val lastSuccessAt = ConcurrentHashMap<String, Long>()

    /** 健康度持久化后端；未挂载时行为与之前完全一致（只在内存里记）。 */
    @Volatile
    private var healthStore: PlaybackHealthStore? = null

    /** 进程内最近一次成功取源命中的线路，用于设置页提示「自动」实际落在哪条线路上。 */
    @Volatile
    private var lastHitId: String? = null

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

    /**
     * 应用持久化设置。
     *
     * 只有「根本不是一条已登记线路」的脏值才回落到 auto。线路此刻探测为不可用属于瞬时状态，
     * 不构成改写用户选择的理由：用户点了哪条线，设置里就一直是哪条线，绝不被悄悄改回「自动」。
     */
    fun applySelected(id: String?) {
        val next = if (id != null && id in optionIds()) id else AUTO
        if (next == selected) return
        selected = next
        // 线路设置一变，上一轮的成功/失败记录就不再代表用户当前的取源意图。
        resetHealth(clearPersisted = true)
    }

    /** 健康度记录的最长有效期：超过这个时间的成功记录不再参与优先级排序。 */
    private const val HEALTH_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    fun current(): String = selected

    /** 取源入口：按设置组装候选顺序，逐条尝试，全部失败才抛出最后一次异常。 */
    @Throws(Exception::class)
    fun fetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack =
        fetchRouted(vid, quality, seriesId).track

    /**
     * 同 [fetch]，额外返回本次实际命中的线路。
     *
     * 壳层需要「自动到底走了哪条线路」时用这个入口，避免为了拿命中线路而在外部
     * 复刻一遍候选顺序。命中结果同时刷新健康度记录。
     */
    @Throws(Exception::class)
    fun fetchRouted(vid: String, quality: String, seriesId: String?): RoutedTrack {
        val order = candidates()
        // 只有「自动」模式才竞速：两条线路并行探路，谁先出片用谁，整轮封顶
        // PlaybackRace.TOTAL_BUDGET_MS，避免线路都慢时让用户干等近一分钟。
        // 固定线路时用户已经点名了具体某一条，让别的线路并行抢答等于把选择权从用户手里拿走。
        if (selected == AUTO && order.size > 1 && PlaybackRace.isEnabled()) {
            val outcome = PlaybackRace.run(order, vid, quality, seriesId)
            recordProbes(outcome.probes, vid, quality, seriesId)
            val hit = outcome.hit
            if (hit != null && hit.track != null) {
                PlaybackRace.noteRoundSucceeded()
                return RoutedTrack(hit.track, hit.provider.id, hit.provider.label)
            }
            PlaybackRace.noteRoundFailed()
            CrashLogger.updatePlayback(
                stage = "all-providers-failed",
                providerId = outcome.probes.lastOrNull()?.provider?.id,
                quality = quality,
                videoId = vid,
                seriesId = seriesId,
                extra = "tried=" + order.size + " mode=race",
            )
            val lastFailure = outcome.lastError
            if (lastFailure != null) throw lastFailure
            error("没有可用的取源线路")
        }
        return serialRouted(order, vid, quality, seriesId)
    }

    /** 竞速被降级或只有单线路时的串行取源：逐条尝试，全部失败才抛出最后一次异常。 */
    @Throws(Exception::class)
    private fun serialRouted(
        order: List<PlaybackProvider>,
        vid: String,
        quality: String,
        seriesId: String?,
    ): RoutedTrack {
        var last: Exception? = null
        // 记录最后一次失败的线路，全部失败时写进黑匣子，闪退后能直接看到是"取不到源"而不是别的。
        var lastFailedId: String? = null
        for (provider in order) {
            val startedAt = System.nanoTime()
            try {
                val track = provider.fetch(vid, quality, seriesId)
                markSucceeded(provider.id)
                PlaybackDiag.record(
                    "取源命中 " + provider.id + " " + track.definition +
                        " 耗时" + ((System.nanoTime() - startedAt) / 1_000_000) + "ms mode=serial"
                )
                // 成功命中也记一笔：闪退后能确认"当时拿到过哪个地址"，用来排除取源失败的猜测。
                CrashLogger.updatePlayback(
                    stage = "provider-hit",
                    providerId = provider.id,
                    quality = quality,
                    videoId = vid,
                    seriesId = seriesId,
                    url = track.url,
                    extra = "definition=" + track.definition,
                )
                return RoutedTrack(track, provider.id, provider.label)
            } catch (cancelled: InterruptedException) {
                Thread.currentThread().interrupt()
                throw cancelled
            } catch (failure: Exception) {
                markFailed(provider.id)
                lastFailedId = provider.id
                last = failure
                // 耗时是判断"秒失败"还是"超时失败"的关键：秒失败多为签名/风控拒绝，超时多为网络或线路不可达。
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
                PlaybackDiag.record(
                    "取源失败 " + provider.id + " 耗时" + elapsedMs + "ms " + failure.javaClass.simpleName
                )
                com.hongguo.api.util.Log.error(
                    "取源失败 线路=" + provider.id + " 耗时ms=" + elapsedMs,
                    failure
                )
                CrashLogger.updatePlayback(
                    stage = "provider-failed",
                    providerId = provider.id,
                    quality = quality,
                    videoId = vid,
                    seriesId = seriesId,
                    extra = "elapsedMs=" + elapsedMs + " err=" + failure.javaClass.name,
                )
            }
        }
        CrashLogger.updatePlayback(
            stage = "all-providers-failed",
            providerId = lastFailedId,
            quality = quality,
            videoId = vid,
            seriesId = seriesId,
            extra = "tried=" + order.size,
        )
        throw last ?: IllegalStateException("没有可用的取源线路")
    }

    private fun markSucceeded(id: String) {
        val now = System.currentTimeMillis()
        lastSuccessAt[id] = now
        lastHitId = id
        // 落盘后冷启动仍记得哪条线路能用，不必按登记顺序把坏线路再等一轮超时。
        healthStore?.put(id, now)
    }

    private fun markFailed(id: String) {
        lastSuccessAt.remove(id)
        healthStore?.remove(id)
    }

    /**
     * 把本轮竞速/串行探路的结果统一写进健康度与黑匣子。
     *
     * 竞速是并行执行的，健康度更新不能在探路子线程里做（会有并发写与顺序混乱），
     * 因此统一回到调度线程按本轮结论落地。
     */
    private fun recordProbes(probes: List<RaceProbe>, vid: String, quality: String, seriesId: String?) {
        probes.forEach { probe ->
            val track = probe.track
            if (track != null) {
                markSucceeded(probe.provider.id)
                PlaybackDiag.record(
                    "取源命中 " + probe.provider.id + " " + track.definition +
                        " 耗时" + probe.elapsedMs + "ms mode=race"
                )
                CrashLogger.updatePlayback(
                    stage = "provider-hit",
                    providerId = probe.provider.id,
                    quality = quality,
                    videoId = vid,
                    seriesId = seriesId,
                    url = track.url,
                    extra = "definition=" + track.definition + " elapsedMs=" + probe.elapsedMs + " mode=race",
                )
            } else {
                markFailed(probe.provider.id)
                PlaybackDiag.record(
                    "取源失败 " + probe.provider.id + " 耗时" + probe.elapsedMs + "ms " +
                        (probe.error?.javaClass?.simpleName ?: "unknown") + " mode=race"
                )
                com.hongguo.api.util.Log.error(
                    "取源失败 线路=" + probe.provider.id + " 耗时ms=" + probe.elapsedMs,
                    probe.error
                )
                CrashLogger.updatePlayback(
                    stage = "provider-failed",
                    providerId = probe.provider.id,
                    quality = quality,
                    videoId = vid,
                    seriesId = seriesId,
                    extra = "elapsedMs=" + probe.elapsedMs + " err=" +
                        (probe.error?.javaClass?.name ?: "unknown") + " mode=race",
                )
            }
        }
    }

    /**
     * 挂上健康度持久化后端（由 Application 启动时调用一次）。
     *
     * 只采纳 [HEALTH_MAX_AGE_MS] 内的记录：太久以前的成功记录代表不了当前的线路状态，
     * 拿它排优先级反而会把用户引到一条已经坏掉的线路上。
     */
    internal fun attachHealthStore(store: PlaybackHealthStore?) {
        healthStore = store
        val stored = store?.readAll().orEmpty()
        val now = System.currentTimeMillis()
        val fresh = stored.filterValues { now - it <= HEALTH_MAX_AGE_MS }
        lastSuccessAt.clear()
        lastSuccessAt.putAll(fresh)
        lastHitId = null
    }

    /** 进程内最近一次成功命中的线路 id；本次进程还没有成功取源过时为 null。 */
    fun recentHitId(): String? = lastHitId

    /** 最近一次成功命中的线路展示名，例如 OOIUA；用于设置页「自动」的实际命中提示。 */
    fun recentHitLabel(): String? =
        lastHitId?.let { id -> registry.firstOrNull { it.id == id }?.label }

    /** 清空健康度与命中记录，测试和用户手动重置时使用。 */
    fun resetHealth(clearPersisted: Boolean = false) {
        lastSuccessAt.clear()
        lastHitId = null
        if (clearPersisted) {
            val store = healthStore ?: return
            store.readAll().keys.forEach { store.remove(it) }
        }
    }

    private fun candidates(): List<PlaybackProvider> {
        val current = selected
        if (current != AUTO) {
            // 固定线路：候选只有用户点名的那一条。
            // 失败就如实失败（上层抛错并写诊断），绝不追加其它线路凑数、也绝不回落到 auto，
            // 否则用户在设置里选了什么就失去了意义。
            // 注意这里刻意不做 available 过滤：可用性只是探测结果，不能反过来剥夺用户已做的选择；
            // 真正连不通时由该线路自己抛错，比偷偷换线更诚实。
            return listOf(
                registry.firstOrNull { it.id == current }
                    ?: throw IllegalStateException("线路未登记：" + current)
            )
        }
        val usable = registry.filter { it.available }
        if (usable.isEmpty()) throw IllegalStateException("没有可用的取源线路")
        // 自动：最近成功过的线路优先；从未成功或刚刚失败过的保持登记顺序排在后面。
        // sortedByDescending 是稳定排序，未命中过的线路因此仍按 OOIUA → MYLINE → OFFICIAL 排列。
        return usable.sortedByDescending { lastSuccessAt[it.id] ?: Long.MIN_VALUE }
    }
}

/** 一次取源的结果：播放轨道与本次实际命中的线路。 */
data class RoutedTrack(
    val track: Stream.VideoTrack,
    val providerId: String,
    val providerLabel: String,
)
