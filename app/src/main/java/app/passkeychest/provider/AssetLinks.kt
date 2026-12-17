package app.passkeychest.provider

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Digital Asset Links check for native app callers: the relying party's site must publish
 * `https://<rpId>/.well-known/assetlinks.json` granting [RELATION] to the calling app's package
 * name and signing certificate(s). This is what stops a malicious app from using passkeys of
 * another site. Browsers never trigger it.
 *
 * Fails closed: any fetch or parse problem means "not verified".
 * Fetching follows the Digital Asset Links rules: HTTPS only, no redirects, and `include`
 * statements followed (one level deep, also HTTPS).
 */
object AssetLinks {
    private const val TAG = "AssetLinks"
    private const val RELATION = "delegate_permission/common.get_login_creds"
    private const val TIMEOUT_MS = 5_000
    private const val MAX_BYTES = 512 * 1024
    private const val MAX_INCLUDES = 8
    private const val CACHE_MS = 60 * 60 * 1000L
    private val HOST = Regex("^(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,62}$")

    /** A lower-case DNS name with a letter-led TLD (no IP literals, ports or paths). */
    fun isValidHost(host: String) = HOST.matches(host)

    private class Entry(val ok: Boolean, val expires: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    /**
     * Blocking (network); call off the main thread. [certFingerprints] are SHA-256 fingerprints in
     * the assetlinks format (upper-case hex, colon-separated); every one must be listed.
     */
    fun isAppLinked(rpId: String, packageName: String, certFingerprints: List<String>): Boolean {
        val host = rpId.lowercase()
        if (!isValidHost(host) || certFingerprints.isEmpty()) return false
        val key = "$host|$packageName|${certFingerprints.sorted().joinToString(",")}"
        cache[key]?.takeIf { it.expires > System.currentTimeMillis() }?.let { return it.ok }
        val ok = runCatching {
            val url = URI("https", host, "/.well-known/assetlinks.json", null).toURL()
            grants(statements(url, allowIncludes = true), packageName, certFingerprints)
        }.onFailure { Log.w(TAG, "Asset links check failed for $host", it) }.getOrDefault(false)
        // Cache failures briefly too, but not for long, so a transient network error recovers.
        cache[key] = Entry(ok, System.currentTimeMillis() + if (ok) CACHE_MS else 60_000L)
        return ok
    }

    /** True if [statements] grant [RELATION] to [packageName] for every one of [certFingerprints]. */
    internal fun grants(statements: List<JSONObject>, packageName: String, certFingerprints: List<String>): Boolean {
        val granted = statements.filter { s ->
            val relations = s.optJSONArray("relation")
            val target = s.optJSONObject("target")
            relations != null && (0 until relations.length()).any { relations.optString(it) == RELATION } &&
                target?.optString("namespace") == "android_app" &&
                target.optString("package_name") == packageName
        }.flatMap { s ->
            val fps = s.getJSONObject("target").optJSONArray("sha256_cert_fingerprints") ?: JSONArray()
            (0 until fps.length()).map { fps.getString(it).uppercase() }
        }.toSet()
        return certFingerprints.isNotEmpty() && certFingerprints.all { it.uppercase() in granted }
    }

    private fun statements(url: URL, allowIncludes: Boolean): List<JSONObject> {
        val array = JSONArray(fetch(url))
        val out = mutableListOf<JSONObject>()
        var includes = 0
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val include = o.optString("include")
            when {
                include.isNotEmpty() && allowIncludes && includes++ < MAX_INCLUDES -> {
                    val incUrl = URI(include).toURL()
                    require(incUrl.protocol == "https") { "Non-HTTPS include" }
                    out += statements(incUrl, allowIncludes = false)
                }
                include.isEmpty() -> out += o
            }
        }
        return out
    }

    private fun fetch(url: URL): String {
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val buf = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    check(buf.size() <= MAX_BYTES) { "assetlinks.json too large" }
                }
            }
            return buf.toString(Charsets.UTF_8.name())
        } finally {
            conn.disconnect()
        }
    }
}
