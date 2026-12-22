package com.myhongguo.android

import java.io.IOException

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
