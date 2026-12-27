package info.plateaukao.einkbro.unit

import info.plateaukao.einkbro.data.remote.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Detects whether a web page declares itself as an installable standalone Web App (PWA)
 * via legacy mobile web-app meta tags or a Web App Manifest with a standalone display mode.
 */
object WebAppDetector {
    const val ICON_SIZE = 192
    private const val TIMEOUT_SECONDS = 2L
    private const val MAX_MANIFEST_BYTES = 128L * 1024
    private val STANDALONE_DISPLAY_MODES = setOf("standalone", "fullscreen", "minimal-ui")

    data class ProbeResult(
        val metaCapable: Boolean = false,
        val manifestUrl: String? = null,
    )

    fun parseProbe(rawJsResult: String?): ProbeResult {
        if (rawJsResult.isNullOrBlank() || rawJsResult == "null") return ProbeResult()
        return try {
            // evaluateJavascript returns a JSON-encoded string literal for JS string results.
            val unwrapped = JSONObject("""{"v":$rawJsResult}""").optString("v", "")
            val json = if (unwrapped.startsWith("{")) JSONObject(unwrapped) else JSONObject(rawJsResult)
            val metaCapable = json.optBoolean("metaCapable", false)
            val manifestUrl = if (json.isNull("manifestUrl")) null else json.optString("manifestUrl").takeIf { it.isNotBlank() }
            ProbeResult(metaCapable = metaCapable, manifestUrl = manifestUrl)
        } catch (_: Exception) {
            ProbeResult()
        }
    }

    data class WebApp(
        val name: String? = null,
        val startUrl: String? = null,
        val icons: List<String> = emptyList(),
    )

    suspend fun detect(
        probe: ProbeResult,
        pageUrl: String,
    ): WebApp? {
        val fallback = if (probe.metaCapable) WebApp() else null
        val page = pageUrl.toHttpUrlOrNull() ?: return null
        val manifest = probe.manifestUrl?.toHttpUrlOrNull() ?: return fallback
        if (!manifest.isSafeFor(page)) return fallback

        return withContext(Dispatchers.IO) {
            try {
                val client = SharedHttpClient.default.newBuilder()
                    .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .followSslRedirects(false)
                    .build()
                val request = Request.Builder().url(manifest)
                    .header("Accept", "application/manifest+json, application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful || (response.body?.contentLength() ?: -1) > MAX_MANIFEST_BYTES) {
                        return@withContext fallback
                    }
                    val body = response.peekBody(MAX_MANIFEST_BYTES + 1)
                    if (body.contentLength() > MAX_MANIFEST_BYTES) return@withContext fallback
                    val json = JSONObject(body.string())
                    if (!probe.metaCapable && json.optString("display").trim().lowercase() !in STANDALONE_DISPLAY_MODES) {
                        return@withContext null
                    }
                    parseApp(json, response.request.url, page)
                }
            } catch (_: Exception) {
                fallback
            }
        }
    }

    private fun HttpUrl.isSafeFor(page: HttpUrl) =
        username.isEmpty() && password.isEmpty() && (isHttps || !page.isHttps)

    private fun parseApp(json: JSONObject, manifest: HttpUrl, page: HttpUrl): WebApp {
        fun JSONObject.text(key: String) = (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }

        val start = json.text("start_url")?.let(manifest::resolve)?.takeIf {
            it.isSafeFor(page) && it.scheme == page.scheme && it.host == page.host && it.port == page.port
        }
        val icons = json.optJSONArray("icons")
        val candidates = buildList {
            if (icons == null) return@buildList
            for (i in 0 until icons.length()) {
                val icon = icons.optJSONObject(i) ?: continue
                val src = icon.text("src")?.let(manifest::resolve) ?: continue
                if (!src.isSafeFor(page)) continue
                val purpose = icon.text("purpose")?.split(' ') ?: listOf("any")
                if ("any" !in purpose && "maskable" !in purpose) continue
                add(FaviconCandidates.Candidate(
                    src.toString(), sizes = icon.optString("sizes"), type = icon.optString("type")
                ))
            }
        }
        return WebApp(
            json.text("short_name") ?: json.text("name"),
            start?.toString(),
            FaviconCandidates.orderedIcons(candidates, forShortcut = true).distinct().take(3),
        )
    }
}
