package app.passkeychest.provider

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import androidx.core.graphics.createBitmap
import app.passkeychest.IdleExit
import app.passkeychest.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Optional site icons (off by default; see [Vault.fetchIconsEnabled]). When a passkey is created,
 * or restored from a backup, the site's icon is fetched directly from `https://<rpId>/`: the `<link rel="…icon…">` entries of
 * its home page, then `/favicon.ico`. No third-party favicon service is involved, and the request
 * happens while the user is registering on that very site, so it tells the site nothing new.
 *
 * Downloaded images are decoded, then re-encoded as a small PNG, so only pixels are stored.
 * Any failure just leaves the site with its coloured letter.
 */
object SiteIcons {
    private const val TAG = "SiteIcons"
    private const val TIMEOUT_MS = 5_000
    private const val MAX_HTML_BYTES = 512 * 1024
    private const val MAX_IMAGE_BYTES = 512 * 1024
    private const val MAX_DIMENSION = 4096
    private const val MAX_CANDIDATES = 3
    private const val PARALLEL_FETCHES = 4
    /** Stored size in pixels: 40 dp at xxxhdpi is 160 px. */
    const val SIZE = 128

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Fetches and stores the icon for [rpId] in the background, if the setting is on. */
    fun fetchInBackground(context: Context, rpId: String) {
        val app = context.applicationContext
        keepingProcess {
            scope.launch {
                runCatching {
                    val vault = Vault.get(app)
                    if (!vault.fetchIconsEnabled() || vault.icon(rpId) != null) return@launch
                    fetch(rpId)?.let { vault.setIcon(rpId, it) }
                }.onFailure { Log.w(TAG, "Icon fetch failed for $rpId", it) }
            }
        }
    }

    /** Keeps the process (see [IdleExit]) until the job that [start] launches, and its children, have finished. */
    private fun keepingProcess(start: () -> Job) {
        IdleExit.acquire()
        start().invokeOnCompletion { IdleExit.release() }
    }

    /**
     * After a restore: fetches the icons of [rpIds] that have none yet, if the setting is on,
     * [PARALLEL_FETCHES] sites at a time. Runs in the background, so it outlives the screen that
     * started it; [onStored] is called after each icon is saved.
     */
    fun fetchMissingInBackground(context: Context, rpIds: Collection<String>, onStored: () -> Unit = {}) {
        val app = context.applicationContext
        keepingProcess {
            scope.launch {
                val vault = Vault.get(app)
                val missing = runCatching {
                    if (!vault.fetchIconsEnabled()) emptyList() else rpIds.distinct().filter { vault.icon(it) == null }
                }.getOrDefault(emptyList())
                val queue = Channel<String>(Channel.UNLIMITED).apply { missing.forEach(::trySend); close() }
                repeat(minOf(PARALLEL_FETCHES, missing.size)) {
                    launch {
                        for (rpId in queue) {
                            runCatching {
                                if (!vault.fetchIconsEnabled()) return@launch // turned off meanwhile
                                fetch(rpId)?.let { vault.setIcon(rpId, it); withContext(Dispatchers.Main) { onStored() } }
                            }.onFailure { Log.w(TAG, "Icon fetch failed for $rpId", it) }
                        }
                    }
                }
            }
        }
    }

    /** Blocking (network). Returns a [SIZE]×[SIZE] PNG, or null. */
    fun fetch(rpId: String): ByteArray? {
        val host = rpId.lowercase()
        if (!AssetLinks.isValidHost(host)) return null
        val candidates = runCatching { pageIcons(URL("https://$host/")) }
            .onFailure { Log.i(TAG, "No icon links for $host: $it") }
            .getOrDefault(emptyList())
            .take(MAX_CANDIDATES) + URL("https://$host/favicon.ico")
        for (url in candidates.distinctBy { it.toString() }) {
            runCatching { download(url, MAX_IMAGE_BYTES)?.first?.let(::normalize) }
                .onFailure { Log.i(TAG, "Icon $url unusable: $it") }
                .getOrNull()?.let { return it }
        }
        return null
    }

    private fun pageIcons(page: URL): List<URL> {
        val (bytes, finalUrl) = download(page, MAX_HTML_BYTES, truncate = true) ?: return emptyList()
        return iconLinks(String(bytes, Charsets.UTF_8), finalUrl)
    }

    /**
     * Icon URLs declared in [html], best first: sizes from 96 px up (smallest first), then smaller
     * or unknown sizes (largest first). SVG is skipped (Android can't decode it), as is anything
     * not served over HTTPS.
     */
    internal fun iconLinks(html: String, base: URL): List<URL> {
        class Link(val url: URL, val size: Int)
        val links = LINK_TAG.findAll(html).mapNotNull { tag ->
            val attrs = ATTRIBUTE.findAll(tag.value).associate { m ->
                m.groupValues[1].lowercase() to (m.groups[2] ?: m.groups[3] ?: m.groups[4])!!.value
            }
            val rel = attrs["rel"]?.lowercase()?.split(Regex("\\s+")) ?: return@mapNotNull null
            val touch = rel.any { it.startsWith("apple-touch-icon") }
            if (!touch && "icon" !in rel) return@mapNotNull null
            val href = attrs["href"]?.trim()?.replace("&amp;", "&")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            if (attrs["type"]?.contains("svg", ignoreCase = true) == true) return@mapNotNull null
            val url = runCatching { URL(base, href) }.getOrNull() ?: return@mapNotNull null
            if (url.protocol != "https" || url.path.endsWith(".svg", ignoreCase = true)) return@mapNotNull null
            val declared = attrs["sizes"]?.lowercase()?.split(Regex("\\s+"))
                ?.mapNotNull { it.substringBefore('x').toIntOrNull() }?.maxOrNull()
            Link(url, declared ?: if (touch) 180 else 0)
        }.toList()
        val (big, small) = links.partition { it.size >= 96 }
        return (big.sortedBy { it.size } + small.sortedByDescending { it.size }).map { it.url }.distinct()
    }

    /** HTTPS GET following HTTPS-only redirects. Returns the body and the final URL. */
    private fun download(url: URL, maxBytes: Int, truncate: Boolean = false): Pair<ByteArray, URL>? {
        val conn = url.openConnection() as? HttpsURLConnection ?: return null
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = true // HttpURLConnection never follows HTTPS → HTTP
            conn.setRequestProperty("User-Agent", WellKnown.USER_AGENT)
            conn.useCaches = false
            if (conn.responseCode != 200) return null
            if (conn.url.protocol != "https") return null
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > maxBytes) {
                        if (!truncate) return null
                        out.write(buf, 0, maxBytes - out.size())
                        break
                    }
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray() to conn.url
        } finally {
            conn.disconnect()
        }
    }

    /** Decodes any format Android supports (PNG, JPEG, WebP, GIF, BMP, ICO) into a square PNG. */
    private fun normalize(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val (w, h) = bounds.outWidth to bounds.outHeight
        if (w < 16 || h < 16 || w > MAX_DIMENSION || h > MAX_DIMENSION) return null
        var sample = 1
        while (minOf(w, h) / (sample * 2) >= SIZE) sample *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: return null
        val out = createBitmap(SIZE, SIZE)
        // Fit inside the square, centred, keeping the aspect ratio.
        val scale = SIZE.toFloat() / maxOf(src.width, src.height)
        val dw = (src.width * scale).toInt(); val dh = (src.height * scale).toInt()
        val dst = Rect((SIZE - dw) / 2, (SIZE - dh) / 2, (SIZE + dw) / 2, (SIZE + dh) / 2)
        Canvas(out).drawBitmap(src, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        src.recycle()
        return ByteArrayOutputStream().use { os ->
            out.compress(Bitmap.CompressFormat.PNG, 100, os)
            out.recycle()
            os.toByteArray()
        }
    }

    private val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val ATTRIBUTE = Regex("([a-zA-Z][\\w:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))")
}
