// SPDX-License-Identifier: GPL-3.0-only
// Ported from hongguoTV (HGPlayer) core/src/main/kotlin/com/hongguotv/core/DanmakuLoader.kt.
package com.myhongguo.android.danmaku

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Buffers official comments for one episode ahead of the playback position. Call [loadUpTo]
 * from a background thread as playback advances (it is cheap and re-entrant); read visible
 * comments with [between] from the UI thread. Failures back off silently — comments are a
 * decoration and must never interrupt playback.
 */
internal class DanmakuLoader(
    private val repository: DanmakuRepository,
    private val seriesId: String,
    private val vid: String,
    @Volatile var durationMs: Long,
    private val leadMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Reports failed windows; the host logs them, tests stay silent. */
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val comments = ArrayList<Danmaku>()
    private val seen = HashSet<String>()
    private val loading = AtomicBoolean(false)
    private var frontier = 0L
    private var exhausted = false
    private var failures = 0
    private var retryAfter = 0L
    /** [between] 的扫描游标：第一个尚未交付的弹幕下标；只在列表被重排时才需要归零。 */
    private var cursor = 0

    /** Fetch windows until buffered past [positionMs] + lead. No-op while another load runs. */
    fun loadUpTo(positionMs: Long) {
        if (durationMs <= 0 || !loading.compareAndSet(false, true)) return
        try {
            while (true) {
                val start = synchronized(this) {
                    when {
                        exhausted || clock() < retryAfter -> return
                        frontier >= durationMs -> { exhausted = true; return }
                        positionMs > frontier -> {
                            // A forward seek skips windows that will never be watched.
                            frontier = positionMs / DanmakuRepository.WINDOW_MS * DanmakuRepository.WINDOW_MS
                            if (frontier > positionMs + leadMs) return
                            frontier
                        }
                        frontier > positionMs + leadMs -> return
                        else -> frontier
                    }
                }
                val window = try {
                    repository.window(seriesId, vid, durationMs, start)
                } catch (failed: Exception) {
                    synchronized(this) {
                        failures++
                        // Back off instead of retrying in a tight loop: the first request can trip
                        // risk control and a retry a second later usually goes through. Ten consecutive
                        // failures mean something is really wrong, so stop instead of hammering the API.
                        retryAfter = clock() + backoffMs(failures)
                        if (failures >= MAX_FAILURES) exhausted = true
                    }
                    onFailure(failed)
                    return
                }
                synchronized(this) {
                    failures = 0
                    for (comment in window.comments) {
                        val key = if (comment.id.isNotEmpty()) "id:${comment.id}" else "anonymous:${comment.offsetMs}:${comment.text}"
                        if (seen.add(key)) comments.add(comment)
                    }
                    // Windows normally arrive in order; a forward seek can interleave offsets.
                    if (comments.size > 1 && comments[comments.size - 2].offsetMs > comments[comments.size - 1].offsetMs) {
                        comments.sortBy { it.offsetMs }
                        // 重排后旧游标指向的元素已经变了，下一次 between 从表头重新定位。
                        cursor = 0
                    }
                    frontier = if (window.nextStartMs > start) window.nextStartMs else start + DanmakuRepository.WINDOW_MS
                    if (frontier >= durationMs) exhausted = true
                }
            }
        } finally {
            loading.set(false)
        }
    }

    /**
     * Comments anchored in [fromMs, [toMs]); the list is sorted by offset. UI-thread safe.
     *
     * 每帧都会被调用一次。正常播放时 [fromMs] 单调递增，所以用一个单调游标代替整表过滤：
     * 每帧只扫过本帧真正新进的那几行，开销与已缓冲的弹幕总量无关（一集动辄上千条，
     * 原来的写法每帧都要把整张表过一遍并新建一个 List）。seek 会让区间回退，此时游标
     * 失效，改用二分把起点找回来。返回内容与原实现完全一致。
     */
    fun between(fromMs: Long, toMs: Long): List<Danmaku> = synchronized(this) {
        if (fromMs >= toMs || comments.isEmpty()) return@synchronized emptyList()
        var start = cursor
        if (start > comments.size) start = 0
        // 游标之前的元素本该全部早于 fromMs；一旦不成立说明区间回退了（seek），二分重定位。
        if (start > 0 && comments[start - 1].offsetMs >= fromMs) start = lowerBound(fromMs)
        while (start < comments.size && comments[start].offsetMs < fromMs) start++
        if (start >= comments.size) {
            cursor = comments.size
            return@synchronized emptyList()
        }
        var end = start
        while (end < comments.size && comments[end].offsetMs < toMs) end++
        cursor = end
        if (end == start) return@synchronized emptyList()
        ArrayList(comments.subList(start, end))
    }

    /** [comments] 始终按 offset 升序：第一个 offset 不小于 [fromMs] 的下标。 */
    private fun lowerBound(fromMs: Long): Int {
        var low = 0
        var high = comments.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (comments[mid].offsetMs < fromMs) low = mid + 1 else high = mid
        }
        return low
    }

    /** Total distinct comments buffered so far; mainly for diagnostics and tests. */
    val buffered: Int get() = synchronized(this) { comments.size }

    companion object {
        /** Ten consecutive failures before the loader gives up on this episode. */
        private const val MAX_FAILURES = 10
        /** 1 s, 4 s, then 15 s for every further consecutive failure. */
        internal fun backoffMs(failures: Int): Long = when {
            failures <= 1 -> 1_000L
            failures == 2 -> 4_000L
            else -> 15_000L
        }
    }
}
