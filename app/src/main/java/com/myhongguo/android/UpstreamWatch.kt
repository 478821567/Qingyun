package com.myhongguo.android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * 只读查询上游取源仓库的公开状态。查询不需要任何凭据，也不会触发构建：
 * 检测到上游更新后由用户点击进入 Actions 页面手动运行，APK 内不保存任何 PAT。
 *
 * 是否"已更新"不看用户点过什么，而是比对：构建这份 APK 时 CI 记录的上游快照（assets 内）
 * 与上游此刻的最新标记。两者不同说明手上的 APK 还没包含新的上游代码。
 */
internal object UpstreamWatch {

    /** 构建工作流页面，用户在这里手动 Run。 */
    const val ACTIONS_URL = "https://github.com/478821567/Qingyun/actions/workflows/build-apk.yml"

    /** CI 在打包前写入的上游版本快照，缺失时视为没有基线。 */
    private const val SNAPSHOT_ASSET = "upstream_snapshot.properties"

    @Volatile
    private var snapshotCache: Map<String, String>? = null

    data class Line(
        val id: String,
        val label: String,
        val latest: String,
        val built: String,
        val fresh: Boolean,
    ) {
        val text: String
            get() = when {
                latest.isEmpty() -> "$label 取不到"
                fresh -> "$label $latest 已更新"
                else -> "$label $latest"
            }
    }

    /** 一条线路可以按顺序尝试多个公开接口，取到第一个非空标记为止。 */
    private class Target(val id: String, val label: String, val sources: List<Pair<String, String>>)

    private val targets = listOf(
        Target(
            "ooiua", "OOIUA",
            listOf(
                "https://api.github.com/repos/OOIUA/hongguo-android/releases/latest" to "tag_name",
            ),
        ),
        Target(
            "hongguotv", "N3urda",
            listOf(
                // 优先用发布版本号，和上面那条线路保持同样的展示；发布页取不到再看 tag，最后退回提交号。
                "https://api.github.com/repos/N3urda/hongguoTV/releases/latest" to "tag_name",
                "https://api.github.com/repos/N3urda/hongguoTV/tags?per_page=1" to "name",
                "https://api.github.com/repos/N3urda/hongguoTV/commits?per_page=1" to "sha",
            ),
        ),
    )

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    /** 读取两条上游的最新标记，并与本 APK 构建时的快照比对；网络失败的行返回空标记。 */
    suspend fun refresh(context: Context): List<Line> = withContext(Dispatchers.IO) {
        val snapshot = snapshot(context)
        targets.map { target ->
            val latest = runCatching { latest(target) }.getOrDefault("")
            val built = version(snapshot[target.id].orEmpty())
            Line(
                id = target.id,
                label = target.label,
                latest = latest,
                built = built,
                fresh = latest.isNotEmpty() && built.isNotEmpty() && latest != built,
            )
        }
    }

    /** 读取 CI 写入的构建快照；没有该文件（本地构建、旧版本）时返回空表，不做更新提示。 */
    private fun snapshot(context: Context): Map<String, String> {
        snapshotCache?.let { return it }
        val loaded = runCatching {
            context.assets.open(SNAPSHOT_ASSET).use { input ->
                val props = Properties()
                props.load(input)
                props.stringPropertyNames().associateWith { props.getProperty(it).orEmpty().trim() }
            }
        }.getOrDefault(emptyMap())
        snapshotCache = loaded
        return loaded
    }

    private fun latest(target: Target): String {
        target.sources.forEach { source ->
            val value = fetch(source.first, source.second)
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    private fun fetch(url: String, field: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            val body = response.body?.string().orEmpty().trim()
            if (body.isEmpty()) return ""
            val raw = if (body.startsWith("[")) {
                JSONArray(body).optJSONObject(0)?.optString(field).orEmpty()
            } else {
                JSONObject(body).optString(field)
            }
            return when (field) {
                // 提交号只露前 8 位，整串 40 位会把另一条线路挤掉。
                "sha" -> raw.take(8)
                // 版本号统一成 vX.Y.Z：上游 tag 可能带前缀（如 kotlin-v0.16.37），只留版本本身。
                "tag_name", "name" -> version(raw)
                else -> raw.take(24)
            }
        }
    }

    /** 把 kotlin-v0.16.37 这类标记压成 v0.16.37；取不到数字时原样返回。 */
    private fun version(raw: String): String {
        if (raw.isEmpty()) return ""
        val found = Regex("""\d+(?:\.\d+){1,3}""").findAll(raw).lastOrNull()?.value
        return if (found == null) raw.take(24) else "v$found"
    }
}
