package com.myhongguo.android

/** 下载调度的纯规则：并发上限收敛与下一批待启动任务的挑选，便于单测覆盖。 */
internal object DownloadScheduling {

    /** 把用户设置的并发数收敛到 [MIN_CONCURRENT_DOWNLOADS, MAX_CONCURRENT_DOWNLOADS]。 */
    fun concurrencyLimit(requested: Int): Int =
        requested.coerceIn(MIN_CONCURRENT_DOWNLOADS, MAX_CONCURRENT_DOWNLOADS)

    /**
     * 按队列顺序挑出本次可启动的任务。
     * 只挑选 QUEUED 且当前不在运行的条目，最多 [slots] 个。
     */
    fun nextQueued(
        rows: List<Pair<String, DownloadState>>,
        activeIds: Set<String>,
        slots: Int,
    ): List<String> {
        if (slots <= 0) return emptyList()
        return rows.asSequence()
            .filter { (id, state) -> state == DownloadState.QUEUED && id !in activeIds }
            .map { it.first }
            .take(slots)
            .toList()
    }
}
