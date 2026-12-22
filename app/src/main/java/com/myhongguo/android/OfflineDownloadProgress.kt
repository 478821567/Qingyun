// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class TransferMetric(
    var lastSampleMs: Long = 0L,
    var lastSampleBytes: Long = 0L,
    var speedBytesPerSec: Long = 0L,
    var lastEmitMs: Long = 0L,
    var lastStage: String = "",
)
    internal fun OfflineDownloadManager.updateProgress(id: String, stage: String, done: Long, total: Long) {
        val now = SystemClock.elapsedRealtime()
        val metric = transferMetrics.computeIfAbsent(id) { TransferMetric(lastSampleMs = now) }
        val progress = when {
            stage == "processing" || stage == "ready" || stage == "cached" -> 0.94f
            total > 0 -> (done.toDouble() / total).coerceIn(0.0, 1.0).toFloat() * 0.92f
            else -> null
        }
        val stageText = when (stage) {
            "resolving", "waiting" -> "解析片源"
            "processing" -> "正在解密处理"
            "cached" -> "读取本地缓存"
            "ready" -> "准备保存"
            else -> "下载中"
        }
        val isByteTransfer = stage !in setOf("processing", "resolving", "waiting")
        val nextDownloaded = if (isByteTransfer && done > 0L) done else null
        val nextTotal = if (isByteTransfer && total > 0L) total else null
        val shouldEmit: Boolean
        val speed: Long
        synchronized(metric) {
            if (isByteTransfer && done > 0L) {
                val dt = now - metric.lastSampleMs
                if (dt >= OfflineDownloadManager.SPEED_WINDOW_MS) {
                    val deltaBytes = (done - metric.lastSampleBytes).coerceAtLeast(0L)
                    val instant = (deltaBytes * 1000L) / dt.coerceAtLeast(1L)
                    metric.speedBytesPerSec = if (metric.speedBytesPerSec == 0L) instant
                    else ((metric.speedBytesPerSec * 3L + instant * 2L) / 5L)
                    metric.lastSampleMs = now
                    metric.lastSampleBytes = done
                }
            }
            speed = if (!isByteTransfer || stage == "ready") 0L else metric.speedBytesPerSec
            val stageChanged = metric.lastStage != stageText
            val elapsed = now - metric.lastEmitMs
            shouldEmit = stageChanged || elapsed >= OfflineDownloadManager.PROGRESS_THROTTLE_MS || (progress != null && progress >= 0.94f)
            if (shouldEmit) {
                metric.lastEmitMs = now
                metric.lastStage = stageText
            }
        }
        if (!shouldEmit) return
        scope.launch {
            val record = find(id)?.takeIf { it.state == DownloadState.DOWNLOADING && activeJobs.containsKey(id) } ?: return@launch
            val finalDownloaded = nextDownloaded ?: record.downloadedBytes
            val finalTotal = nextTotal ?: record.totalBytes
            val changed = record.progress != progress || record.downloadedBytes != finalDownloaded ||
                record.totalBytes != finalTotal || record.speedBytesPerSec != speed || record.stage != stageText
            if (changed) {
                mutableDownloads.value = downloads.value.map {
                    if (it.id == id) it.copy(
                        progress = progress,
                        downloadedBytes = finalDownloaded,
                        totalBytes = finalTotal,
                        speedBytesPerSec = speed,
                        stage = stageText,
                    ) else it
                }
                refreshSummaryAndService()
            }
        }
    }
    internal fun OfflineDownloadManager.reportStageProgress(id: String, stageText: String, progress: Float?, done: Long = 0L, total: Long = 0L) {
        scope.launch {
            val record = find(id)?.takeIf { it.state == DownloadState.DOWNLOADING && activeJobs.containsKey(id) } ?: return@launch
            mutableDownloads.value = downloads.value.map {
                if (it.id == id) it.copy(
                    progress = progress,
                    downloadedBytes = if (done > 0L) done else it.downloadedBytes,
                    totalBytes = if (total > 0L) total else it.totalBytes,
                    speedBytesPerSec = 0L,
                    stage = stageText,
                ) else it
            }
            refreshSummaryAndService()
        }
    }
    internal fun OfflineDownloadManager.refreshSummaryAndService() {
        val rows = downloads.value
        val active = rows.filter { it.state == DownloadState.DOWNLOADING }
        val queued = rows.count { it.state == DownloadState.QUEUED }
        val paused = rows.count { it.state == DownloadState.PAUSED }
        val failed = rows.count { it.state == DownloadState.FAILED }
        val completed = rows.filter { it.state == DownloadState.COMPLETED }
        val speed = active.sumOf { it.speedBytesPerSec }
        val totalCompletedBytes = completed.sumOf { it.bytes }
        val waitingWifi = queued > 0 && active.isEmpty() && isBlockedByWifiGate()
        val nextSummary = DownloadSummary(
            activeCount = active.size,
            queuedCount = queued,
            pausedCount = paused,
            failedCount = failed,
            completedCount = completed.size,
            totalSpeedBytesPerSec = speed,
            totalCompletedBytes = totalCompletedBytes,
            waitingForWifi = waitingWifi,
        )
        mutableSummary.value = nextSummary
        if (!enableForegroundService) return
        if (active.isNotEmpty()) {
            OfflineDownloadService.sync(appContext, OfflineDownloadService.buildState(active, queued, speed))
        } else {
            OfflineDownloadService.stop()
        }
    }
