package app.passkeychest.provider

import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * The single way the app fetches a site's `/.well-known/` files (Digital Asset Links and related
 * origins): HTTPS only, no redirects, no cookies or cache, 5 s timeouts and a size cap. Any
 * problem throws, and callers treat that as "not allowed" (fail closed).
 */
internal object WellKnown {
    private const val TIMEOUT_MS = 5_000

    /**
     * Sent with every request the app makes (these files and site icons). Android's own format,
     * so parsers still read it, but with fixed values instead of the phone's: Android 14, the
     * placeholder model "K" that Chrome also uses, and the first Android 14 Pixel release build.
     * The real default would tell each site the phone model and exact build.
     */
    const val USER_AGENT = "Dalvik/2.1.0 (Linux; U; Android 14; K Build/UP1A.231005.007)"

    class Response(val body: String, val contentType: String?)

    /** Blocking (network); call off the main thread. */
    fun get(url: URL, maxBytes: Int): Response {
        val conn = url.openConnection() as? HttpsURLConnection ?: error("Not HTTPS: $url")
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", USER_AGENT)
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val buf = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    check(buf.size() <= maxBytes) { "${url.path} too large" }
                }
            }
            return Response(buf.toString(Charsets.UTF_8.name()), conn.contentType)
        } finally {
            conn.disconnect()
        }
    }
}
