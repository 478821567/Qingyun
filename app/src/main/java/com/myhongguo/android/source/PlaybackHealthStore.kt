package com.myhongguo.android.source

import android.content.Context

/**
 * 取源线路健康度的持久化后端。
 *
 * 调度层在内存里维护「哪条线路最近成功过」，进程重启就丢；落盘后跨进程重启仍然有效，
 * 效果是冷启动后的第一次播放不必再按登记顺序把坏线路白等一轮超时。
 */
internal interface PlaybackHealthStore {
    /** 线路 id → 最近一次成功取源的时间戳（毫秒）。 */
    fun readAll(): Map<String, Long>

    fun put(id: String, at: Long)

    fun remove(id: String)
}

/** SharedPreferences 实现；只有三条线路，读写量极小，无需单独数据库。 */
internal class PrefsPlaybackHealthStore(context: Context) : PlaybackHealthStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readAll(): Map<String, Long> = prefs.all.mapNotNull { (id, value) ->
        val at = when (value) {
            is Long -> value
            is Int -> value.toLong()
            else -> null
        }
        at?.let { id to it }
    }.toMap()

    override fun put(id: String, at: Long) {
        prefs.edit().putLong(id, at).apply()
    }

    override fun remove(id: String) {
        prefs.edit().remove(id).apply()
    }

    private companion object {
        const val FILE = "playback-provider-health"
    }
}
