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
    internal fun OfflineDownloadManager.pauseSingle(id: String) {
        val record = find(id)?.takeIf { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING } ?: return
        replace(record.copy(state = DownloadState.PAUSED, progress = null, speedBytesPerSec = 0, stage = ""))
        activeJobs[id]?.cancel()
    }

    internal fun OfflineDownloadManager.pauseMatching(predicate: (OfflineDownload) -> Boolean) {
        val targetIds = downloads.value.filter {
            predicate(it) && it.state in setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING)
        }.mapTo(HashSet()) { it.id }
        if (targetIds.isEmpty()) return
        persist(downloads.value.map {
            if (it.id in targetIds) it.copy(state = DownloadState.PAUSED, progress = null, speedBytesPerSec = 0, stage = "")
            else it
        })
        targetIds.forEach { activeJobs[it]?.cancel() }
    }

    internal fun OfflineDownloadManager.cancelTransfer(id: String) {
        val record = find(id)?.takeIf {
            it.state in setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED)
        } ?: return
        replace(record.copy(state = DownloadState.CANCELLED, progress = null, speedBytesPerSec = 0, stage = ""))
        activeJobs[id]?.cancel()
    }

    internal fun OfflineDownloadManager.isBlockedByWifiGate(): Boolean {
        if (!settings.value.wifiOnly || cellularAllowedOnce) return false
        return runCatching { isCellularOnlyNetwork() }.getOrDefault(false)
    }

    internal fun OfflineDownloadManager.startAvailable() {
        if (indexError != null) return
        if (isBlockedByWifiGate()) return
        val limit = DownloadScheduling.concurrencyLimit(settings.value.maxConcurrent)
        while (activeJobs.size < limit) {
            val id = DownloadScheduling.nextQueued(
                rows = downloads.value.map { it.id to it.state },
                activeIds = activeJobs.keys,
                slots = 1,
            ).firstOrNull() ?: break
            val job = scope.launch(transferDispatcher, start = CoroutineStart.LAZY) { transfer(id) }
            activeJobs[id] = job
            job.invokeOnCompletion {
                scope.launch {
                    if (activeJobs[id] === job) {
                        activeJobs.remove(id)
                        transferMetrics.remove(id)
                        if (activeJobs.isEmpty() && downloads.value.none { it.state == DownloadState.QUEUED }) {
                            cellularAllowedOnce = false
                        }
                        startAvailable()
                        refreshSummaryAndService()
                    }
                }
            }
            job.start()
        }
    }

    internal suspend fun OfflineDownloadManager.transfer(id: String) {
        val initial = withContext(stateDispatcher) {
            val row = find(id)?.takeIf { it.state == DownloadState.QUEUED } ?: return@withContext null
            if (row.sharedDownloads) sharedStorage.checkAvailable()
            cleanInterrupted(row)
            replace(row.copy(
                state = DownloadState.DOWNLOADING,
                path = null,
                pendingPaths = emptyList(),
                progress = null,
                downloadedBytes = 0,
                totalBytes = 0,
                speedBytesPerSec = 0,
                stage = "准备中",
            ))
            refreshSummaryAndService()
            row
        } ?: return

        val directory = File(staging, id)
        var failure: String? = null
        try {
            if (!directory.mkdirs() && !directory.isDirectory) throw IOException("无法创建下载目录。")
            val source = File(directory, "source.mp4")
            prepareSourceWithRetry(id, initial, source)

            val output = if (initial.format == DownloadFormat.MP4) source else {
                reportStageProgress(id, "正在转换格式", 0.94f)
                val converted = File(directory, "output.${initial.format.extension}")
                val taskContext = currentCoroutineContext()
                try {
                    runInterruptible(Dispatchers.IO) {
                        remuxForDownload(source, converted, initial.format) { taskContext.ensureActive() }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: IOException) { throw DownloadFailure(error.message ?: "无法生成所选格式。", error) }
                converted
            }
            val bytes = output.length()
            if (!output.isFile || bytes <= 0) throw DownloadFailure("下载文件不完整，请重试。")
            currentCoroutineContext().ensureActive()
            reportStageProgress(id, "正在保存", 0.96f, bytes, bytes)
            val path = publish(initial, output) { copied, total ->
                val frac = if (total > 0) (copied.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else 0.5f
                reportStageProgress(id, "正在保存", 0.96f + frac * 0.03f, bytes, bytes)
            }
            withContext(stateDispatcher) {
                val record = find(id) ?: throw IOException("下载记录已被移除。")
                replace(record.copy(
                    state = DownloadState.COMPLETED,
                    progress = 1f,
                    bytes = bytes,
                    path = path,
                    pendingPaths = emptyList(),
                    error = null,
                    downloadedBytes = bytes,
                    totalBytes = bytes,
                    speedBytesPerSec = 0,
                    stage = "",
                ))
                refreshSummaryAndService()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = when (error) {
                is DownloadStorageException -> error.message
                is DownloadFailure -> error.message
                is SecurityException -> "下载目录权限已失效，请重新授权后重试。"
                else -> readableFailure(error, "下载")
            }
        } finally {
            withContext(NonCancellable + stateDispatcher) {
                transferMetrics.remove(id)
                val record = find(id)
                if (record != null && record.state != DownloadState.COMPLETED) {
                    val cleaned = runCatching { cleanInterrupted(record) }.isSuccess
                    val nextState = when (record.state) {
                        DownloadState.CANCELLED -> DownloadState.CANCELLED
                        DownloadState.PAUSED -> DownloadState.PAUSED
                        else -> DownloadState.FAILED
                    }
                    val nextError = when (nextState) {
                        DownloadState.PAUSED, DownloadState.CANCELLED ->
                            if (cleaned) null else "未能清理临时文件，请检查目录权限。"
                        else -> failure ?: if (cleaned) null else "未能清理临时文件，请检查目录权限。"
                    }
                    val updated = record.copy(
                        state = nextState,
                        progress = null,
                        pendingPaths = if (cleaned) emptyList() else record.pendingPaths,
                        error = nextError,
                        downloadedBytes = 0,
                        totalBytes = 0,
                        speedBytesPerSec = 0,
                        stage = "",
                    )
                    runCatching { replace(updated) }.onFailure { showError(updated, "未能保存下载状态，请检查可用存储空间。") }
                    refreshSummaryAndService()
                }
                directory.deleteRecursively()
            }
        }
    }

    internal suspend fun OfflineDownloadManager.prepareSourceWithRetry(id: String, record: OfflineDownload, source: File) {
        var attempt = 0
        while (true) {
            try {
                if (source.exists()) source.delete()
                prepareSource(record.episode, record.series.id, record.quality, source) { stage, done, total ->
                    updateProgress(id, stage, done, total)
                }
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val transient = error !is DownloadStorageException && error !is DownloadFailure && error !is SecurityException
                if (!transient || attempt >= OfflineDownloadManager.TRANSIENT_RETRY_LIMIT || isBlockedByWifiGate()) throw error
                attempt++
                reportStageProgress(id, "网络波动，正在重试…", null)
                delay(OfflineDownloadManager.TRANSIENT_RETRY_DELAY_MS)
            }
        }
    }

