package com.hongguo.account.protocol

import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl
import org.json.JSONObject

data class AccountCredentials(val cookie: String, val deviceId: String = "", val installId: String = "",
    val device: Map<String, String> = emptyMap(), val appDeviceCookie: String = "",
    val source: AccountCredentialSource = AccountCredentialSource.WEBSITE) {
    fun toJson() = JSONObject().put("cookie", cookie).put("deviceId", deviceId).put("installId", installId)
        .put("device", JSONObject(device)).put("appDeviceCookie", normalizeAppDeviceCookie(appDeviceCookie))
        .put("source", source.name).toString()
    override fun toString() = "AccountCredentials([redacted])"
    companion object {
        fun fromJson(value: String): AccountCredentials {
            require(value.length <= 131072) { "账号凭据过大" }
            val json = parseObject(value); val device = json.optJSONObject("device") ?: JSONObject()
            return AccountCredentials(json.str("cookie"), json.str("deviceId"), json.str("installId"),
                device.keys().asSequence().associateWith { device.str(it) }, normalizeAppDeviceCookie(json.str("appDeviceCookie")),
                AccountCredentialSource.entries.firstOrNull { it.name == json.str("source") } ?: AccountCredentialSource.WEBSITE)
                .also { checkCookie(it.cookie) }
        }
    }
}

/** Website cookies and app registration cookies have independent owners and persistence fields. */
internal fun normalizeAppDeviceCookie(value: String): String {
    require(value.length <= 16384 && value.none { it.code < 32 || it.code == 127 }) { "账号设备凭据格式无效" }
    val pairs = linkedMapOf<String, String>()
    value.split(';').forEach { part ->
        val name = part.substringBefore('=').trim()
        val token = part.substringAfter('=', "").trim()
        if (name in APP_DEVICE_COOKIE_NAMES && token.isNotEmpty()) pairs[name] = token
    }
    return APP_DEVICE_COOKIE_NAMES.mapNotNull { name -> pairs[name]?.let { "$name=$it" } }.joinToString("; ")
}

/** Flatten only root-path cookies that can be reused across every app account endpoint. */
internal fun registeredAppDeviceCookies(registrationUrl: HttpUrl, apiUrl: HttpUrl, headers: Headers): String {
    val target = apiUrl.resolve("/reading/user/info/v1/") ?: return ""
    return normalizeAppDeviceCookie(Cookie.parseAll(registrationUrl, headers).filter {
        it.name in APP_DEVICE_COOKIE_NAMES && it.path == "/" && it.matches(target) && it.expiresAt > System.currentTimeMillis()
    }.joinToString("; ") { "${it.name}=${it.value}" })
}

/** Keep the original session; registered device values replace stale names on app requests only. */
internal fun appRequestCookie(credentials: AccountCredentials): String {
    checkCookie(credentials.cookie)
    val pairs = linkedMapOf<String, String>()
    credentials.cookie.split(';').forEach { part ->
        val name = part.substringBefore('=').trim()
        val token = part.substringAfter('=', "").trim()
        if (name.isNotEmpty() && token.isNotEmpty()) pairs.putIfAbsent(name, token)
    }
    normalizeAppDeviceCookie(credentials.appDeviceCookie).split(';').forEach { part ->
        val name = part.substringBefore('=').trim()
        if (name in APP_DEVICE_COOKIE_NAMES) pairs[name] = part.substringAfter('=', "").trim()
    }
    // Old encrypted snapshots did not keep registration cookies. Their stable iid is authoritative.
    if (validIdentifier(credentials.installId)) pairs["install_id"] = credentials.installId
    return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

data class CloudProfile(val id: String, val nickname: String, val avatarUrl: String = "")

data class CloudProgress(
    val series: Series,
    val episodeId: String,
    val episodeIndex: Int,
    val position: Long,
    val duration: Long,
    val updatedAt: Long,
    val episodeCount: Int = 0,
)

data class CloudFavorite(val series: Series, val collectedAt: Long)

data class CloudLike(val series: Series, val likedAt: Long)

/** Counters of the signed-in account; null when the platform does not report one. */
data class CloudStats(val follows: Int? = null, val fans: Int? = null, val likes: Int? = null, val signature: String = "")

data class CloudReservation(
    val series: Series,
    val online: Boolean,
    val publishAt: Long,
    val publishText: String = "",
    /** Deletion uses the reservation item key, which can differ from the playback series ID. */
    val itemId: String = "",
    val itemType: Int? = null,
)
