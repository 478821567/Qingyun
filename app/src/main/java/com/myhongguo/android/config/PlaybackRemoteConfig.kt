// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.config

import org.json.JSONObject

/**
 * 远程配置快照：接口主机、接口路径、协议版本号都由它下发。
 *
 * 任何字段缺失、类型不对或整份解析失败，都回落到 [BUILT_IN]，
 * 保证一份写坏的配置不会把播放链路整条掐断。
 */
internal data class PlaybackRemoteConfig(
    val configVersion: Long,
    val uaVersionCode: String?,
    val uaVersionName: String?,
    val autoFollowOfficial: Boolean,
    val hostList: List<String>,
    val multiVideoModelPath: String?,
    val videoModelPath: String?,
    val showErrorDetail: Boolean,
    val webHost: String,
) {
    companion object {
        /** APK 内置主源，与改造前硬编码值保持一致。 */
        const val DEFAULT_HOST_PRIMARY = "api5-normal-sinfonlineb.fqnovel.com"

        /** APK 内置备用源，与改造前硬编码值保持一致。 */
        const val DEFAULT_HOST_RETRY = "api5-normal-hl.fqnovel.com"
        const val DEFAULT_WEB_HOST = "hongguoduanju.com"

        /** 与 AppSource.API_DOMAINS 同口径，配置里的主机必须落在这些后缀下。 */
        private val ALLOWED_HOST_SUFFIXES = listOf("fqnovel.com", "snssdk.com")

        /** 网页线路只允许官网域名后缀，配置改不动后缀以外的主机。 */
        private val ALLOWED_WEB_SUFFIXES = listOf("hongguoduanju.com")

        private const val DEFAULT_MULTI_PATH = "/novel/player/multi_video_model/v1/"
        private const val DEFAULT_SINGLE_PATH = "/novel/player/video_model/v1/"

        /** 一次远程配置都没拉到时用的内置默认值。 */
        val BUILT_IN = PlaybackRemoteConfig(
            configVersion = 0L,
            uaVersionCode = null,
            uaVersionName = null,
            autoFollowOfficial = true,
            hostList = listOf(DEFAULT_HOST_PRIMARY, DEFAULT_HOST_RETRY),
            multiVideoModelPath = DEFAULT_MULTI_PATH,
            videoModelPath = DEFAULT_SINGLE_PATH,
            showErrorDetail = true,
            webHost = DEFAULT_WEB_HOST,
        )

        /** 解析远端 JSON；不是合法 JSON 或缺 config_version 时返回 null，调用方保留旧配置。 */
        fun parse(raw: String): PlaybackRemoteConfig? {
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val version = root.optLong("config_version", 0L)
            if (version <= 0L) return null
            val identity = root.optJSONObject("identity")
            val endpoints = root.optJSONObject("endpoints")
            val log = root.optJSONObject("log")
            return PlaybackRemoteConfig(
                configVersion = version,
                uaVersionCode = text(identity, "ua_version_code"),
                uaVersionName = text(identity, "ua_version_name"),
                autoFollowOfficial = identity?.optBoolean("auto_follow_official", true) ?: true,
                hostList = parseHosts(root.optJSONObject("hosts")),
                multiVideoModelPath = text(endpoints, "multi_video_model"),
                videoModelPath = text(endpoints, "video_model"),
                showErrorDetail = log?.optBoolean("show_error_detail", true) ?: true,
                webHost = parseWebHost(root.optJSONObject("web")),
            )
        }

        /** 主机按 priority 升序排列，enabled=false 的直接剔除；全部失效时回落到内置值。 */
        private fun parseHosts(hosts: JSONObject?): List<String> {
            val array = hosts?.optJSONArray("list") ?: return BUILT_IN.hostList
            val entries = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index)
                val host = item?.optString("host")?.trim().orEmpty()
                if (item == null || host.isEmpty() || !hostAllowed(host)) {
                    null
                } else {
                    Triple(host, item.optInt("priority", 100), item.optBoolean("enabled", true))
                }
            }
            val ordered = entries.filter { it.third }.sortedBy { it.second }.map { it.first }
            return ordered.ifEmpty { BUILT_IN.hostList }
        }

        /** 只承认官方域名后缀：远程配置即使被改坏，也指不到第三方主机。 */
        private fun hostAllowed(host: String): Boolean =
            ALLOWED_HOST_SUFFIXES.any { suffix -> host == suffix || host.endsWith("." + suffix) }

        /** web.host 缺失或不在官网后缀内时退回内置域名。 */
        private fun parseWebHost(web: org.json.JSONObject?): String {
            val host = web?.optString("host")?.trim()?.trimEnd('/').orEmpty()
                .removePrefix("https://").removePrefix("http://")
            return if (host.isEmpty() || !webHostAllowed(host)) DEFAULT_WEB_HOST else host
        }

        private fun webHostAllowed(host: String): Boolean =
            ALLOWED_WEB_SUFFIXES.any { suffix -> host == suffix || host.endsWith("." + suffix) }

        private fun text(source: JSONObject?, key: String): String? {
            val value = source?.optString(key)?.trim().orEmpty()
            return value.ifEmpty { null }
        }
    }
}
