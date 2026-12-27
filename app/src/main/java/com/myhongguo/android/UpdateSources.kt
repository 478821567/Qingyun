package com.myhongguo.android

import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class UpdateSource(val label: String) {
    AUTO("自动"),
    DIRECT("GitHub 直连"),
    PROXY_PRIMARY("加速线路 1"),
    PROXY_BACKUP("加速线路 2"),
    PROXY_MONLOR("加速线路 3"),
}

data class UpdateRoute(val source: UpdateSource, val url: String)

/** Only public GitHub release resources can be wrapped; manifest URLs always remain canonical. */
object UpdateSources {
    private val proxyHosts = mapOf(
        UpdateSource.PROXY_PRIMARY to "gh-proxy.com",
        UpdateSource.PROXY_BACKUP to "ghfast.top",
        UpdateSource.PROXY_MONLOR to "gh.monlor.com",
    )
    private val proxyOrder = proxyHosts.keys.toList()
    private val assetHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

    fun routes(canonicalUrl: String, source: UpdateSource): List<UpdateRoute> {
        canonicalUri(canonicalUrl)
        val sources = if (source == UpdateSource.AUTO) listOf(UpdateSource.DIRECT) + proxyOrder else listOf(source)
        return sources.map { choice ->
            UpdateRoute(choice, proxyHosts[choice]?.let { "https://$it/$canonicalUrl" } ?: canonicalUrl)
        }
    }

    /**
     * AUTO probes every candidate and puts the fastest reachable line first. The remaining routes stay
     * as ordered fallbacks, so a degraded line can still be skipped at request time.
     * Blocking network I/O: call it from an IO dispatcher.
     */
    internal fun rankedRoutes(canonicalUrl: String, source: UpdateSource): List<UpdateRoute> =
        ranked(routes(canonicalUrl, source), source, canonicalUrl)

    internal fun rankedBetaReleaseListRoutes(repository: String, source: UpdateSource): List<UpdateRoute> {
        val url = "https://api.github.com/repos/$repository/releases?per_page=10"
        return ranked(betaReleaseListRoutes(repository, source), source, url)
    }

    private fun ranked(candidates: List<UpdateRoute>, source: UpdateSource, cacheKey: String): List<UpdateRoute> {
        if (source != UpdateSource.AUTO || candidates.size <= 1) return candidates
        val now = System.currentTimeMillis()
        probeCache[cacheKey]?.let { if (now - it.at <= PROBE_TTL_MS) return it.routes }
        val latencyOf = ConcurrentHashMap<UpdateSource, Long>()
        val probes = candidates.map { route ->
            Thread({
                latencyOf[route.source] = probe(route.url)
            }, "update-probe-${route.source.name}").apply {
                isDaemon = true
                start()
            }
        }
        val deadline = System.currentTimeMillis() + PROBE_TIMEOUT_MS + 1_000L
        for (worker in probes) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining > 0) worker.join(remaining)
        }
        // Stable sort: a probe that failed (or did not finish) keeps its fallback position at the end.
        val ordered = candidates.sortedBy { latencyOf[it.source] ?: Long.MAX_VALUE }
        if (probeCache.size >= PROBE_CACHE_LIMIT) probeCache.clear()
        probeCache[cacheKey] = Probed(ordered, now)
        return ordered
    }

    /** Time to first byte, following release redirects so proxies are measured against the asset host. */
    private fun probe(url: String): Long {
        val started = System.nanoTime()
        var connection: HttpURLConnection? = null
        var current = url
        var hops = 0
        try {
            while (hops <= PROBE_MAX_HOPS) {
                val opened = URI(current).toURL().openConnection() as HttpURLConnection
                connection = opened
                opened.instanceFollowRedirects = false
                opened.useCaches = false
                opened.connectTimeout = PROBE_TIMEOUT_MS
                opened.readTimeout = PROBE_TIMEOUT_MS
                opened.requestMethod = "GET"
                opened.setRequestProperty("Range", "bytes=0-0")
                opened.setRequestProperty("Accept-Encoding", "identity")
                opened.setRequestProperty("User-Agent", "Hongguo-Android-Updater")
                val status = opened.responseCode
                if (status in PROBE_REDIRECTS && hops < PROBE_MAX_HOPS) {
                    val location = opened.getHeaderField("Location") ?: return Long.MAX_VALUE
                    current = resolveRedirect(URI(current), location).toString()
                    opened.disconnect()
                    connection = null
                    hops++
                    continue
                }
                if (status !in PROBE_OK_STATUSES) return Long.MAX_VALUE
                opened.inputStream.use { it.read() }
                return (System.nanoTime() - started) / 1_000_000L
            }
            return Long.MAX_VALUE
        } catch (_: Exception) {
            return Long.MAX_VALUE
        } finally {
            connection?.disconnect()
        }
    }

    private data class Probed(val routes: List<UpdateRoute>, val at: Long)

    private val probeCache = ConcurrentHashMap<String, Probed>()

    private const val PROBE_TIMEOUT_MS = 3_000
    private const val PROBE_MAX_HOPS = 2
    private const val PROBE_TTL_MS = 60_000L
    private const val PROBE_CACHE_LIMIT = 16
    private val PROBE_REDIRECTS = setOf(301, 302, 303, 307, 308)
    private val PROBE_OK_STATUSES = setOf(200, 206)

    internal fun betaReleaseListRoutes(repository: String, source: UpdateSource): List<UpdateRoute> {
        UpdateManifestCodec.validatedRepository(repository)
        val url = "https://api.github.com/repos/$repository/releases?per_page=10"
        val direct = UpdateRoute(UpdateSource.DIRECT, url)
        val proxy =
            UpdateRoute(UpdateSource.PROXY_PRIMARY, "https://${proxyHosts.getValue(UpdateSource.PROXY_PRIMARY)}/$url")
        return when (source) {
            UpdateSource.DIRECT -> listOf(direct)
            UpdateSource.PROXY_PRIMARY -> listOf(proxy)
            // The other asset proxies don't serve api.github.com. Their asset routing still applies.
            else -> listOf(direct, proxy)
        }
    }

    internal fun nextProxy(source: UpdateSource): UpdateSource =
        proxyOrder[(proxyOrder.indexOf(source) + 1) % proxyOrder.size]

    fun checkedTransportUri(raw: String): URI {
        val uri = secureUri(raw)
        val host = uri.host.lowercase(Locale.ROOT)
        when {
            host == "github.com" -> canonicalUri(raw)
            host in assetHosts -> Unit // GitHub asset redirects contain an expiring signed query.
            host in proxyHosts.values -> {
                require(uri.rawQuery == null) { "UPDATE_SOURCE_URL_INVALID" }
                canonicalUri(uri.rawPath.removePrefix("/"))
            }
            else -> throw IllegalArgumentException("UPDATE_SOURCE_URL_INVALID")
        }
        return uri
    }

    /** Android URI.resolve can collapse the embedded https:// path used by public proxy redirects. */
    fun resolveRedirect(current: URI, location: String): URI {
        val target = try {
            when {
                location.startsWith("//") -> "${current.scheme}:$location"
                location.startsWith('/') -> "${current.scheme}://${current.rawAuthority}$location"
                else -> java.net.URL(current.toURL(), location).toString()
            }
        } catch (_: Exception) { throw IllegalArgumentException("UPDATE_SOURCE_URL_INVALID") }
        return checkedTransportUri(target)
    }

    private fun canonicalUri(raw: String): URI {
        val uri = secureUri(raw)
        require(uri.host.equals("github.com", true) && uri.rawQuery == null) { "UPDATE_SOURCE_URL_INVALID" }
        val path = uri.path.orEmpty()
        require(path.startsWith('/') && path.none { it.isISOControl() || it == '\\' }) { "UPDATE_SOURCE_URL_INVALID" }
        val parts = path.removePrefix("/").split('/')
        require(parts.size == 6 && parts.none { it.isBlank() || it == "." || it == ".." } &&
            parts[0].matches(Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}")) &&
            parts[1].matches(Regex("[A-Za-z0-9_.-]{1,100}")) && parts[2] == "releases" &&
            ((parts[3] == "latest" && parts[4] == "download") || parts[3] == "download")) {
            "UPDATE_SOURCE_URL_INVALID"
        }
        // Encoded slashes/dots cannot alter the interpretation of the nested GitHub URL.
        require(!uri.rawPath.orEmpty().contains(Regex("%(2f|5c|25)", RegexOption.IGNORE_CASE))) { "UPDATE_SOURCE_URL_INVALID" }
        return uri
    }

    private fun secureUri(raw: String): URI {
        val uri = try { URI(raw) } catch (_: Exception) { throw IllegalArgumentException("UPDATE_SOURCE_URL_INVALID") }
        require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            uri.rawFragment == null && !uri.isOpaque && (uri.port == -1 || uri.port == 443)) {
            "UPDATE_SOURCE_URL_INVALID"
        }
        return uri
    }
}
