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

internal enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED }

internal data class DownloadSettings(
    val directoryUri: String? = null,
    val directoryName: String = DEFAULT_DOWNLOAD_FOLDER,
    val format: DownloadFormat = DownloadFormat.MP4,
    val wifiOnly: Boolean = true,
    val maxConcurrent: Int = DEFAULT_MAX_CONCURRENT,
    val defaultQuality: String = "",
)

internal data class DownloadSummary(
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val pausedCount: Int = 0,
    val failedCount: Int = 0,
    val completedCount: Int = 0,
    val totalSpeedBytesPerSec: Long = 0,
    val totalCompletedBytes: Long = 0,
    val waitingForWifi: Boolean = false,
) {
    val inProgressCount: Int get() = activeCount + queuedCount
}

internal data class OfflineDownload(
    val id: String,
    val series: DramaDetail,
    val episode: Episode,
    val state: DownloadState,
    val progress: Float? = null,
    val path: String? = null,
    val fileName: String,
    val bytes: Long = 0,
    val error: String? = null,
    val format: DownloadFormat,
    val quality: String = "",
    val directoryUri: String? = null,
    val pendingPaths: List<String> = emptyList(),
    val sharedDownloads: Boolean = false,
    val subDirectory: String = "",
    val createdAt: Long = 0,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val speedBytesPerSec: Long = 0,
    val stage: String = "",
)

internal const val MIN_CONCURRENT_DOWNLOADS = 1
internal const val DEFAULT_MAX_CONCURRENT = 2
internal const val MAX_CONCURRENT_DOWNLOADS = 3

/** Offline download failure surfaced to the UI layer. */
internal class DownloadFailure(message: String, cause: Throwable? = null) : IOException(message, cause)
