package com.myhongguo.android

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量播放诊断记录。
 *
 * 定位「播放为什么慢、为什么失败」时，黑匣子（CrashLogger）只覆盖崩溃与少量阶段，
 * 用户反馈卡顿时又无法复现。这里把所有取源与重连的关键节点写成一行行带时间戳的短文本，
 * 环形保留最近 [MAX_ENTRIES] 条，设置页可直接看到，也能整段复制给开发者。
 *
 * 刻意做得很轻：只在事件发生时写一次 SharedPreferences，不做任何轮询、不打点上报。
 */
internal object PlaybackDiag {
    private const val FILE = "playback-diag"
    private const val KEY = "events"
    private const val MAX_ENTRIES = 60
    private const val TIME_PATTERN = "MM-dd HH:mm:ss"

    @Volatile
    private var preferences: SharedPreferences? = null

    private val lock = Any()

    fun attach(context: Context) {
        preferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /** 记录一条事件；未挂载时静默丢弃（单元测试环境）。 */
    fun record(event: String) {
        val store = preferences ?: return
        val line = SimpleDateFormat(TIME_PATTERN, Locale.US).format(Date()) + " " + event
        synchronized(lock) {
            val lines = readLines(store).toMutableList()
            lines.add(0, line)
            while (lines.size > MAX_ENTRIES) lines.removeAt(lines.size - 1)
            store.edit().putString(KEY, lines.joinToString("\n")).apply()
        }
    }

    /** 最近 [limit] 条事件，新的在前。 */
    fun recent(limit: Int = 12): List<String> {
        val store = preferences ?: return emptyList()
        return readLines(store).take(limit)
    }

    fun clear() {
        preferences?.edit()?.remove(KEY)?.apply()
    }

    private fun readLines(store: SharedPreferences): List<String> =
        store.getString(KEY, null)?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
}
