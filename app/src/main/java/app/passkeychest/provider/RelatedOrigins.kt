package app.passkeychest.provider

import android.util.Log
import com.google.common.net.InternetDomainName
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Related Origin Requests (WebAuthn Level 3, "Using Web Authentication across related origins"):
 * a site can let other domains use its RP ID by listing them in
 * `https://<rpId>/.well-known/webauthn` as `{"origins": ["https://example.org", ...]}`.
 *
 * Used only for browser callers, and only after the usual rule (RP ID = the page's domain or a
 * parent of it) has failed. The browser checks this file too, but PasskeyChest cannot see whether
 * it did, so it checks again rather than trusting every browser on the privileged list.
 * Fails closed: any fetch or parse problem means "not related".
 */
object RelatedOrigins {
    private const val TAG = "RelatedOrigins"
    private const val MAX_BYTES = 64 * 1024
    private const val CACHE_MS = 60 * 60 * 1000L

    /**
     * How many distinct sites (registrable domain labels, e.g. "example" for example.co.uk) the
     * file may name. The spec leaves this to the client but requires at least 5; Chrome uses 5.
     */
    const val MAX_LABELS = 5

    private class Entry(val origins: List<String>?, val expires: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    /** Blocking (network); call off the main thread. True if [rpId]'s file lists [callerOrigin]. */
    fun allows(rpId: String, callerOrigin: String): Boolean {
        val host = rpId.lowercase()
        if (!AssetLinks.isValidHost(host) || !callerOrigin.startsWith("https://")) return false
        val origins = originsOf(host) ?: return false
        return matches(origins, callerOrigin)
    }

    private fun originsOf(host: String): List<String>? {
        cache[host]?.takeIf { it.expires > System.currentTimeMillis() }?.let { return it.origins }
        val origins = runCatching {
            val response = WellKnown.get(URI("https", host, "/.well-known/webauthn", null).toURL(), MAX_BYTES)
            // As browsers do: the file must be served as JSON.
            check(response.contentType?.substringBefore(';')?.trim()?.lowercase() == "application/json") {
                "Content-Type ${response.contentType}"
            }
            parse(response.body)
        }.onFailure { Log.w(TAG, "Related origins check failed for $host", it) }.getOrNull()
        cache[host] = Entry(origins, System.currentTimeMillis() + if (origins != null) CACHE_MS else 60_000L)
        return origins
    }

    /** The `origins` array of the file; throws if the file isn't in that shape. */
    internal fun parse(json: String): List<String> {
        val array = JSONObject(json).getJSONArray("origins")
        return (0 until array.length()).mapNotNull { array.opt(it) as? String }
    }

    /**
     * The spec's "validating related origins" steps: walk the list in order; an entry counts only
     * while at most [MAX_LABELS] distinct sites have been seen (entries for further sites are
     * ignored); the caller matches if an entry has exactly its origin (scheme, host and port).
     */
    internal fun matches(origins: List<String>, callerOrigin: String): Boolean {
        val caller = originKey(callerOrigin) ?: return false
        val labelsSeen = LinkedHashSet<String>()
        for (item in origins) {
            val key = originKey(item) ?: continue
            val label = siteLabel(key.host) ?: continue
            if (labelsSeen.size >= MAX_LABELS && label !in labelsSeen) continue
            if (key == caller) return true
            if (labelsSeen.size < MAX_LABELS) labelsSeen += label
        }
        return false
    }

    private data class OriginKey(val scheme: String, val host: String, val port: Int)

    /** Scheme, host and port of a URL; null if it doesn't parse or has no host. */
    private fun originKey(url: String): OriginKey? = runCatching {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        val port = if (uri.port != -1) uri.port else when (scheme) { "https" -> 443; "http" -> 80; else -> -1 }
        OriginKey(scheme, host, port)
    }.getOrNull()

    /**
     * The site's name without its public suffix: "example" for www.example.co.uk. Uses the public
     * suffix list bundled with Guava. Null for IP addresses, bare suffixes and invalid names.
     */
    internal fun siteLabel(host: String): String? = runCatching {
        val name = InternetDomainName.from(host)
        if (!name.isUnderPublicSuffix) return null
        name.topPrivateDomain().parts().first()
    }.getOrNull()
}
