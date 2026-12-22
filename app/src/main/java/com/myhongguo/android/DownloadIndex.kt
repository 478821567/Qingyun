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

internal object DownloadIndex {
    fun encode(rows: List<OfflineDownload>, settings: DownloadSettings): JSONObject {
        val mergedBySeriesId = linkedMapOf<String, DramaDetail>()
        for (row in rows) {
            val existing = mergedBySeriesId[row.series.id]
            if (existing == null) {
                mergedBySeriesId[row.series.id] = row.series
            } else {
                val mergedEpisodes = LinkedHashMap<String, Episode>()
                existing.episodes.forEach { mergedEpisodes[it.id] = it }
                row.series.episodes.forEach { mergedEpisodes[it.id] = it }
                mergedEpisodes.putIfAbsent(row.episode.id, row.episode)
                mergedBySeriesId[row.series.id] = row.series.copy(
                    cover = row.series.cover.ifBlank { existing.cover },
                    summary = row.series.summary.ifBlank { existing.summary },
                    episodes = mergedEpisodes.values.sortedBy { it.index },
                )
            }
        }
        val snapshots = mergedBySeriesId.values.toList()
        val keys = snapshots.withIndex().associate { it.value.id to it.index }
        return JSONObject().apply {
            put("directoryUri", settings.directoryUri)
            put("directoryName", settings.directoryName)
            put("format", settings.format.name)
            put("wifiOnly", settings.wifiOnly)
            put("maxConcurrent", settings.maxConcurrent)
            put("defaultQuality", settings.defaultQuality)
            put("series", JSONArray(snapshots.map { it.encode() }))
            put("downloads", JSONArray().apply {
                rows.forEach { row -> put(JSONObject().apply {
                    put("id", row.id)
                    put("series", keys.getValue(row.series.id))
                    put("episode", row.episode.id)
                    put("state", row.state.name)
                    put("fileName", row.fileName)
                    put("format", row.format.name)
                    put("path", row.path)
                    put("bytes", row.bytes)
                    put("error", row.error)
                    put("quality", row.quality)
                    put("directoryUri", row.directoryUri)
                    put("pendingPaths", JSONArray(row.pendingPaths))
                    put("sharedDownloads", row.sharedDownloads)
                    put("subDirectory", row.subDirectory)
                    put("createdAt", row.createdAt)
                }) }
            })
        }
    }

    fun settings(index: JSONObject): DownloadSettings {
        val folder = index.optional("directoryUri")
        val rawConcurrent = index.optInt("maxConcurrent", DEFAULT_MAX_CONCURRENT)
            .coerceIn(MIN_CONCURRENT_DOWNLOADS, MAX_CONCURRENT_DOWNLOADS)
        return DownloadSettings(
            directoryUri = folder,
            directoryName = if (folder == null) DEFAULT_DOWNLOAD_FOLDER else index.optString("directoryName", "已选目录"),
            format = index.optional("format")?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() } ?: DownloadFormat.MP4,
            wifiOnly = index.optBoolean("wifiOnly", true),
            maxConcurrent = rawConcurrent,
            defaultQuality = index.optString("defaultQuality", ""),
        )
    }

    fun downloads(index: JSONObject): List<OfflineDownload> {
        val rows = index.optJSONArray("downloads") ?: return emptyList()
        if (rows.length() == 0) return emptyList()
        val series = index.getJSONArray("series")
        val details = List(series.length()) { series.getJSONObject(it).detail() }
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val detail = details[row.getInt("series")]
            val episode = detail.episodes.first { it.id == row.getString("episode") }
            val state = DownloadState.valueOf(row.getString("state"))
            val pending = row.optJSONArray("pendingPaths")
            OfflineDownload(
                id = row.getString("id"),
                series = detail,
                episode = episode,
                state = state,
                progress = if (state == DownloadState.COMPLETED) 1f else null,
                path = row.optional("path"),
                fileName = row.getString("fileName"),
                bytes = row.optLong("bytes"),
                error = row.optional("error"),
                format = DownloadFormat.valueOf(row.getString("format")),
                quality = row.optString("quality"),
                directoryUri = row.optional("directoryUri"),
                pendingPaths = if (pending == null) emptyList() else List(pending.length(), pending::getString),
                sharedDownloads = row.optBoolean("sharedDownloads"),
                subDirectory = row.optString("subDirectory", ""),
                createdAt = row.optLong("createdAt", 0L),
            )
        }
    }

    private fun DramaDetail.encode() = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("cover", cover)
        put("summary", summary)
        put("episodes", JSONArray().apply {
            episodes.forEach { episode -> put(JSONObject().apply {
                put("id", episode.id)
                put("index", episode.index)
                put("title", episode.title)
                put("comments", episode.commentCount)
            }) }
        })
    }

    private fun JSONObject.detail(): DramaDetail {
        val rows = getJSONArray("episodes")
        val episodes = List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            Episode(row.getString("id"), row.getInt("index"), row.getString("title"), row.optLong("comments"))
        }
        return DramaDetail(getString("id"), getString("title"), getString("cover"), getString("summary"), episodes)
    }

    private fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)
}
