// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.config

import android.content.Context
import com.hongguo.api.playback.AndroidPlaybackProfile
import com.hongguo.api.service.AppSource
import com.hongguo.api.service.WebSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 远程配置的加载、缓存、版本比对与应用。
 *
 * 启动顺序：先同步套用本地缓存（断网也能按上次配置跑），再后台拉远端；
 * 远端拿不到就维持缓存或内置默认值，绝不因为配置问题让 App 起不来。
 */
internal object RemoteConfigRepository {
    private const val PREFS_NAME = "remote_config"
    private const val KEY_JSON = "json"
    private const val KEY_FETCHED_AT = "fetched_at"
    private const val KEY_LAST_SOURCE = "last_source"
    private const val KEY_LAST_ERROR = "last_error"

    /** 自动刷新最短间隔，避免每次切进程都打一次 CDN。 */
    private const val MIN_REFRESH_INTERVAL_MS = 30 * 60 * 1000L

    private const val HTTP_TIMEOUT_SECONDS = 8L

    /** 线路测速只给 3 秒，和「检查更新」的线路探测保持一致。 */
    private const val PROBE_TIMEOUT_MS = 3_000L
    private const val PROBE_TTL_MS = 60_000L

    /** 配置文件固定在仓库根目录；换仓库只改这三个常量。 */
    private const val OWNER = "478821567"
    private const val REPO = "Qingyun"
    private const val BRANCH = "main"
    private const val CONFIG_PATH = "remote-config.json"

    /**
     * 配置线路池，和「检查更新」保持一致：加速线路 2、GitHub 直连、加速线路 1。
     * 先并发测速，再按快慢依次尝试，任一成功即停。
     */
    private val configLines = listOf(
        ConfigLine("加速线路 2", "https://gh.monlor.com/"),
        ConfigLine("GitHub 直连", ""),
        ConfigLine("加速线路 1", "https://gh-proxy.com/"),
    )

    private data class ConfigLine(val label: String, val prefix: String) {
        fun url(owner: String, repo: String, branch: String, path: String): String =
            prefix + "https://raw.githubusercontent.com/" + owner + "/" + repo + "/" + branch + "/" + path
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var context: Context? = null

    @Volatile
    private var active: PlaybackRemoteConfig = PlaybackRemoteConfig.BUILT_IN

    @Volatile
    private var lastSource: String = "内置默认值"

    @Volatile
    private var lastError: String? = null

    @Volatile
    private var lastFetchedAt: Long = 0L

    fun current(): PlaybackRemoteConfig = active

    /** 播放失败时是否把接口名、HTTP 状态、业务 code 显示给用户。 */
    fun detailedErrorEnabled(): Boolean = active.showErrorDetail

    /** 设置页展示的配置状态摘要。 */
    fun statusText(): String {
        val version = if (active.configVersion <= 0L) "内置默认值" else "v" + active.configVersion
        val fetched = if (lastFetchedAt <= 0L) {
            "从未拉取"
        } else {
            SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(lastFetchedAt))
        }
        val official = context?.let { OfficialAppVersion.read(it) }
        val builder = StringBuilder()
        builder.append("配置版本：").append(version).append('\n')
        builder.append("来源：").append(lastSource).append('\n')
        builder.append("更新时间：").append(fetched).append('\n')
        builder.append("主源：").append(active.hostList.firstOrNull().orEmpty()).append('\n')
        builder.append("备用源：")
            .append(active.hostList.drop(1).joinToString(separator = "、").ifEmpty { "无" })
            .append('\n')
        builder.append("协议版号：").append(AndroidPlaybackProfile.VERSION_CODE)
            .append(" / ").append(AndroidPlaybackProfile.VERSION_NAME).append('\n')
        builder.append("跟随官方版号：").append(if (active.autoFollowOfficial) "开" else "关").append('\n')
        builder.append("官方 App：")
            .append(if (official == null) "未安装" else official.versionCode + " / " + official.versionName)
        lastError?.takeIf { it.isNotEmpty() }?.let { builder.append('\n').append("上次失败：").append(it) }
        return builder.toString()
    }

    /** Application 启动时调用：先吃缓存，再后台刷新。 */
    fun install(application: Context) {
        context = application.applicationContext
        loadCached()
        refreshAsync()
    }

    /** 不等待结果的后台刷新。 */
    fun refreshAsync() {
        scope.launch { runCatching { fetchAndApply(force = true) } }
    }

    /** 设置页「立即刷新配置」按钮用，返回可读结果。 */
    suspend fun refreshNow(): String = withContext(Dispatchers.IO) { fetchAndApply(force = true) }

    private fun loadCached() {
        val ctx = context ?: return
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        lastFetchedAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        lastSource = prefs.getString(KEY_LAST_SOURCE, null) ?: "内置默认值"
        lastError = prefs.getString(KEY_LAST_ERROR, null)
        val cached = prefs.getString(KEY_JSON, null)
        val parsed = cached?.let { PlaybackRemoteConfig.parse(it) }
        if (parsed != null) active = parsed
        // 首装没有缓存时也要套用一次：跟随官方版号的逻辑挂在 applyToEngine 上，
        // 否则开关显示为开、协议版号却仍停在内置默认值。
        applyToEngine(active)
    }

    /**
     * 按顺序探测配置源：先校验格式与版本，再整体切换。
     * 版本号不回退，避免有人误提交旧配置把已经修好的问题带回来。
     */
    private fun fetchAndApply(force: Boolean): String {
        val ctx = context ?: return "远程配置未初始化"
        if (!force && System.currentTimeMillis() - lastFetchedAt < MIN_REFRESH_INTERVAL_MS) {
            return "距上次刷新不足 30 分钟"
        }
        val problems = ArrayList<String>()
        val hit = orderedLines().firstNotNullOfOrNull { line ->
            val name = line.label
            val url = line.url(OWNER, REPO, BRANCH, CONFIG_PATH)
            val raw = runCatching {
                val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP " + response.code)
                    response.body?.string() ?: error("空响应")
                }
            }.onFailure { problems.add(name + " " + (it.message ?: it.javaClass.simpleName)) }.getOrNull()
            val parsed = raw?.let { PlaybackRemoteConfig.parse(it) }
            when {
                raw == null -> null
                parsed == null -> {
                    problems.add(name + " 配置格式不合法")
                    null
                }
                parsed.configVersion < active.configVersion -> {
                    problems.add(name + " 版本 " + parsed.configVersion + " 低于当前 " + active.configVersion)
                    null
                }
                else -> Triple(name, raw, parsed)
            }
        }
        if (hit != null) {
            val (name, raw, parsed) = hit
            active = parsed
            lastSource = name
            lastFetchedAt = System.currentTimeMillis()
            lastError = null
            applyToEngine(parsed)
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_JSON, raw)
                .putLong(KEY_FETCHED_AT, lastFetchedAt)
                .putString(KEY_LAST_SOURCE, lastSource)
                .putString(KEY_LAST_ERROR, null)
                .apply()
            val label = if (parsed.configVersion <= 0L) "内置默认值" else "v" + parsed.configVersion
            return "已更新到配置 " + label
        }
        val message = problems.joinToString(separator = "；").ifEmpty { "所有配置源均不可用" }
        lastError = message
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_ERROR, message)
            .apply()
        return "拉取失败：" + message
    }

    /** 把一份配置真正落到播放链路上：版号、主机、接口路径。 */
    private fun applyToEngine(config: PlaybackRemoteConfig) {
        resolveVersion(config)?.let { AndroidPlaybackProfile.applyVersionOverride(it.first, it.second) }
        AppSource.refreshIdentityConstants()
        AppSource.applyRemoteHosts(config.hostList)
        AppSource.applyRemoteEndpoints(config.multiVideoModelPath, config.videoModelPath)
        WebSource.applyRemoteOrigin(config.webHost)
    }

    /**
     * 版号取值：本机官方 App 版本更高时用官方的，否则用配置里的。
     * 官方提高最低版本门槛时，两条路任意一条通就不必重新打包。
     */
    private fun resolveVersion(config: PlaybackRemoteConfig): Pair<String, String>? {
        var code = config.uaVersionCode
        var name = config.uaVersionName
        val ctx = context
        if (config.autoFollowOfficial && ctx != null) {
            val official = OfficialAppVersion.read(ctx)
            val officialCode = official?.versionCode?.toLongOrNull()
            if (official != null && officialCode != null) {
                val configCode = code?.toLongOrNull()
                if (configCode == null || officialCode > configCode) {
                    code = official.versionCode
                    name = official.versionName
                }
            }
        }
        val resolved = code ?: return null
        return resolved to (name ?: resolved)
    }

    /**
     * 线路排序：三条线路并发测首字节，按快慢排序，60 秒内复用探测结果。
     * 探测失败或超时的线路排到最后，但仍保留为后备，不会因此少一条可用线路。
     */
    private fun orderedLines(): List<ConfigLine> {
        val now = System.currentTimeMillis()
        lastProbe?.let { if (now - it.at <= PROBE_TTL_MS) return it.order }
        val latency = ConcurrentHashMap<ConfigLine, Long>()
        val workers = configLines.map { line ->
            Thread({
                latency[line] = probe(line.url(OWNER, REPO, BRANCH, CONFIG_PATH))
            }, "config-probe").apply {
                isDaemon = true
                start()
            }
        }
        val deadline = System.currentTimeMillis() + PROBE_TIMEOUT_MS + 1_000L
        for (worker in workers) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining > 0) worker.join(remaining)
        }
        val order = configLines.sortedBy { latency[it] ?: Long.MAX_VALUE }
        lastProbe = Probed(order, now)
        return order
    }

    /** 只取 1 个字节测速，避免为了排序把整份配置拉两遍。 */
    private fun probe(url: String): Long {
        val started = System.nanoTime()
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .header("Cache-Control", "no-cache")
                .build()
            probeClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return Long.MAX_VALUE
                response.body?.byteStream()?.read()
                (System.nanoTime() - started) / 1_000_000L
            }
        }.getOrDefault(Long.MAX_VALUE)
    }

    private data class Probed(val order: List<ConfigLine>, val at: Long)

    @Volatile
    private var lastProbe: Probed? = null

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()
}
