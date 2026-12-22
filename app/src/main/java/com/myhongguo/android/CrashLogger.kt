package com.myhongguo.android

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * 崩溃黑匣子：接管全局未捕获异常，先把堆栈和当时的播放上下文写入 App 私有目录，再交回系统原有处理，
 * 不吞崩溃、不改崩溃行为。报告只保留最近 [MAX_REPORTS] 份，用户可在「存储设置 - 崩溃诊断日志」导出。
 */
internal object CrashLogger {
    private const val MAX_REPORTS = 3
    private const val DIR_NAME = "crash"

    @Volatile private var stage: String? = null

    @Volatile private var providerId: String? = null

    @Volatile private var quality: String? = null

    @Volatile private var videoId: String? = null

    @Volatile private var seriesId: String? = null

    @Volatile private var url: String? = null

    @Volatile private var extra: String? = null

    @Volatile private var updatedAt: Long = 0L

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(app, thread, throwable) }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    /** 更新播放面包屑；只覆盖传入的字段，便于分阶段补信息。 */
    fun updatePlayback(
        stage: String?,
        providerId: String? = null,
        quality: String? = null,
        videoId: String? = null,
        seriesId: String? = null,
        url: String? = null,
        extra: String? = null,
    ) {
        if (stage != null) this.stage = stage
        if (providerId != null) this.providerId = providerId
        if (quality != null) this.quality = quality
        if (videoId != null) this.videoId = videoId
        if (seriesId != null) this.seriesId = seriesId
        if (url != null) this.url = url
        if (extra != null) this.extra = extra
        this.updatedAt = System.currentTimeMillis()
    }

    fun clearPlayback() {
        stage = null
        providerId = null
        quality = null
        videoId = null
        seriesId = null
        url = null
        extra = null
        updatedAt = 0L
    }

    fun reports(context: Context): List<File> =
        crashDir(context).listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun exportText(context: Context, limit: Int = MAX_REPORTS): String {
        val files = reports(context)
        if (files.isEmpty()) return ""
        return files.take(limit).joinToString("\n\n") { f ->
            runCatching { f.readText() }.getOrDefault("(无法读取 ${f.name})")
        }
    }

    private fun crashDir(context: Context): File = File(context.filesDir, DIR_NAME)

    private fun record(context: Context, thread: Thread, throwable: Throwable) {
        val dir = crashDir(context)
        if (!dir.exists() && !dir.mkdirs()) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(Date())
        val target = File(dir, "crash-$stamp-t${thread.id}.txt")
        target.writeText(buildReport(context, thread, throwable), Charsets.UTF_8)
        prune(dir)
    }

    private fun buildReport(context: Context, thread: Thread, throwable: Throwable): String {
        val buffer = StringWriter()
        PrintWriter(buffer).use { throwable.printStackTrace(it) }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        return buildString {
            appendLine("==== Qingyun crash report ====")
            appendLine("time: $time")
            appendLine("thread: ${thread.name} (id=${thread.id})")
            appendLine("app: ${versionName(context)} (${versionCode(context)})")
            appendLine(
                "device: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} " +
                    "(API ${Build.VERSION.SDK_INT})"
            )
            appendLine()
            appendLine("---- playback context ----")
            appendLine("stage: ${stage ?: "-"}")
            appendLine("provider: ${providerId ?: "-"}")
            appendLine("quality: ${quality ?: "-"}")
            appendLine("videoId: ${videoId ?: "-"}")
            appendLine("seriesId: ${seriesId ?: "-"}")
            appendLine("url: ${url ?: "-"}")
            appendLine("extra: ${extra ?: "-"}")
            if (updatedAt > 0L) {
                appendLine("contextAt: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date(updatedAt)))
            }
            appendLine()
            appendLine("---- stack trace ----")
            append(buffer.toString())
        }
    }

    private fun prune(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_REPORTS).forEach { old -> runCatching { old.delete() } }
    }

    private fun versionName(context: Context): String {
        val info = packageInfo(context) ?: return "-"
        return info.versionName ?: "-"
    }

    private fun versionCode(context: Context): Long {
        val info = packageInfo(context) ?: return 0L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun packageInfo(context: Context): android.content.pm.PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()
}
