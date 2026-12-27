package com.myhongguo.android.source

import android.os.SystemClock
import com.hongguo.api.service.Stream
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 取源阶梯竞速。
 *
 * ## 为什么不是纯串行
 * 串行时一次播放的取源耗时是两段之和：OOIUA 最坏 20 秒、OFFICIAL 8 秒，
 * 线路都慢时用户要盯着转圈二十多秒。两条线路彼此独立，完全可以并行探路，
 * 谁先出片用谁。
 *
 * ## 为什么不是一次性全并发
 * 1. OOIUA 会注册匿名设备身份，与官网线路同时并发发起请求更容易被风控判成异常设备，
 *    因此并发上限固定为 2，且同一波只放不同线路。
 * 2. 首波给 6 秒：能出片的线路绝大多数在这段时间内返回；剩余预算留给第二波。
 * 3. 整轮总预算 12 秒，超预算直接判失败交给播放层走重连，不再让用户干等。
 *
 * ## 失败降级
 * 连续 [FAILURE_DISABLE_THRESHOLD] 轮竞速全失败说明线路侧或网络侧整体异常，
 * 此时停用竞速 [DISABLE_WINDOW_MS] 走回串行，避免并发请求把风控和电量一起烧掉。
 */
internal object PlaybackRace {
    /** 单波预算：第一波 6 秒。 */
    const val FIRST_PROBE_MS = 6_000L

    /** 整轮预算上限。 */
    const val TOTAL_BUDGET_MS = 12_000L

    /** 同一波并发上限，硬约束为 2（见类注释的风控理由）。 */
    const val CONCURRENCY = 2

    private const val FAILURE_DISABLE_THRESHOLD = 3
    private const val DISABLE_WINDOW_MS = 300_000L

    private val pool: ExecutorService = Executors.newFixedThreadPool(CONCURRENCY + 1) { runnable ->
        Thread(runnable, "playback-race").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }

    @Volatile
    private var consecutiveFailures = 0

    @Volatile
    private var disabledUntilElapsedMs = 0L

    /** 竞速当前是否可用；被降级时返回 false，调度层改走串行。 */
    fun isEnabled(): Boolean = SystemClock.elapsedRealtime() >= disabledUntilElapsedMs

    fun noteRoundSucceeded() {
        consecutiveFailures = 0
    }

    fun noteRoundFailed() {
        consecutiveFailures += 1
        if (consecutiveFailures >= FAILURE_DISABLE_THRESHOLD) {
            disabledUntilElapsedMs = SystemClock.elapsedRealtime() + DISABLE_WINDOW_MS
            consecutiveFailures = 0
        }
    }

    /** 测试与设置页重置时使用。 */
    fun reset() {
        consecutiveFailures = 0
        disabledUntilElapsedMs = 0L
    }

    /**
     * 按阶梯尝试 [order] 里的线路，返回首个成功的探路结果。
     *
     * 返回的 [RaceOutcome.probes] 包含本次所有已得出结论的尝试（成功与失败），
     * 调用方据此刷新健康度与埋点；超时未返回的线路不在其中，按「未得出结论」处理。
     */
    fun run(
        order: List<PlaybackProvider>,
        vid: String,
        quality: String,
        seriesId: String?,
    ): RaceOutcome {
        val deadline = SystemClock.elapsedRealtime() + TOTAL_BUDGET_MS
        val probes = mutableListOf<RaceProbe>()
        var cursor = 0
        while (cursor < order.size) {
            val wave = order.subList(cursor, minOf(order.size, cursor + CONCURRENCY))
            cursor += wave.size
            val waveDeadline = minOf(deadline, SystemClock.elapsedRealtime() + FIRST_PROBE_MS)
            val hit = raceWave(wave, vid, quality, seriesId, waveDeadline, probes)
            if (hit != null) return RaceOutcome(hit, probes)
            if (SystemClock.elapsedRealtime() >= deadline) break
        }
        val lastError = probes.lastOrNull { it.error != null }?.error
        return RaceOutcome(null, probes, lastError)
    }

    @Suppress("LongParameterList")
    private fun raceWave(
        wave: List<PlaybackProvider>,
        vid: String,
        quality: String,
        seriesId: String?,
        waveDeadline: Long,
        probes: MutableList<RaceProbe>,
    ): RaceProbe? {
        // 每波独立的完成队列：上一波超时未返回的任务不会污染本波的结果顺序。
        val completion = ExecutorCompletionService<RaceProbe>(pool)
        val futures = wave.map { provider ->
            completion.submit(Callable { probe(provider, vid, quality, seriesId) })
        }
        try {
            repeat(wave.size) {
                val remaining = waveDeadline - SystemClock.elapsedRealtime()
                if (remaining <= 0) return null
                val finished = completion.poll(remaining, TimeUnit.MILLISECONDS) ?: return null
                val probe = finished.get()
                probes += probe
                if (probe.track != null) return probe
            }
            return null
        } finally {
            // 提前命中或超时离开时，本波还没得出结果的探路必须取消：线程池只有 CONCURRENCY+1
            // 个线程，孤儿任务会一直占着线程和连接，把下一波探路挤到排队，最终表现为取源卡住。
            // 取消对排队中的任务直接生效；正在执行的会被中断，OkHttp 侧随即抛出并释放连接。
            futures.forEach { future -> if (!future.isDone) future.cancel(true) }
        }
    }

    private fun probe(
        provider: PlaybackProvider,
        vid: String,
        quality: String,
        seriesId: String?,
    ): RaceProbe {
        val startedAt = SystemClock.elapsedRealtime()
        // 用 runCatching 收敛：线路失败的原因千奇百怪，这里只需要留证，不需要按类型分流。
        val attempt = runCatching { provider.fetch(vid, quality, seriesId) }
        val elapsedMs = SystemClock.elapsedRealtime() - startedAt
        val failure = attempt.exceptionOrNull()
        if (failure is InterruptedException) Thread.currentThread().interrupt()
        val track = attempt.getOrNull()
        if (track != null) return RaceProbe(provider, track, null, elapsedMs)
        val reason = failure as? Exception ?: IllegalStateException("取源失败", failure)
        return RaceProbe(provider, null, reason, elapsedMs)
    }
}

/** 单条线路的一次探路结论。 */
internal data class RaceProbe(
    val provider: PlaybackProvider,
    val track: Stream.VideoTrack?,
    val error: Exception?,
    val elapsedMs: Long,
)

/**
 * 一轮竞速的结果：[hit] 为命中的探路（全部失败时为 null），
 * [probes] 是本次已得出结论的全部尝试，[lastError] 供全失败时向上抛。
 */
internal data class RaceOutcome(
    val hit: RaceProbe?,
    val probes: List<RaceProbe>,
    val lastError: Exception? = null,
)
