package app.passkeychest.provider

import android.content.Context
import androidx.credentials.provider.CallingAppInfo
import app.passkeychest.R
import app.passkeychest.webauthn.WebAuthn

/** Who is asking: a web origin vouched for by a privileged browser, or a native Android app. */
class Caller(
    val origin: String,
    val packageName: String,
    val isBrowser: Boolean,
    /** SHA-256 signing-certificate fingerprints (assetlinks format), for native apps. */
    val certFingerprints: List<String> = emptyList(),
) {
    /**
     * Whether this caller may use passkeys for [rpId]. Browsers: the RP ID must match the origin
     * they vouch for (offline), or the site must list that origin as related to it (network).
     * Native apps: the site must list the app in its Digital Asset Links file (network). Blocking
     * when it needs the network; call off the main thread.
     */
    fun mayUse(rpId: String): Boolean =
        if (isBrowser) WebAuthn.rpIdMatchesWebOrigin(rpId, origin) || RelatedOrigins.allows(rpId, origin)
        else AssetLinks.isAppLinked(rpId, packageName, certFingerprints)

    /**
     * The client data hash to sign: the one a browser [supplied] (browsers hash their own
     * clientDataJSON and pass only the hash), otherwise the hash of the [clientData] built here.
     * A native app's supplied hash is ignored: it can't be checked against the origin the app is
     * known by, so the app gets a signature over that origin only. Throws if a browser's hash
     * isn't a SHA-256 hash.
     */
    fun clientDataHash(supplied: ByteArray?, clientData: ByteArray): ByteArray {
        if (!isBrowser || supplied == null) return WebAuthn.sha256(clientData)
        if (supplied.size != 32) throw SecurityException("Client data hash is not a SHA-256 hash")
        return supplied
    }

    /**
     * For the approval prompt: names the website that is asking when it isn't exactly [rpId]'s
     * own address, so the user sees both. That is a subdomain of the site, another port, or a
     * domain the site lists as a related origin. Null for the site itself and for native apps,
     * which the prompt names by package.
     */
    fun requesterNotice(context: Context, rpId: String): String? = requester(rpId)?.let {
        if (it.relatedSite) context.getString(R.string.provider_requested_by_related, it.site, rpId)
        else context.getString(R.string.provider_requested_by, it.site)
    }

    /** The website named by [requesterNotice], and whether [rpId] lists it as a related site. */
    data class Requester(val site: String, val relatedSite: Boolean)

    fun requester(rpId: String): Requester? {
        if (!isBrowser) return null
        val site = WebAuthn.hostAndPort(origin) ?: origin
        if (!WebAuthn.rpIdMatchesWebOrigin(rpId, origin)) return Requester(site, relatedSite = true)
        return if (site == rpId.lowercase()) null else Requester(site, relatedSite = false)
    }
}

/**
 * Browsers may only claim a web origin if their package name and signing certificate are on the
 * privileged-apps list. We ship a snapshot of Google's public list
 * (gstatic.com/gpm-passkeys-privileged-apps/apps.json), so browser checks need no network;
 * Jetpack's [CallingAppInfo.getOrigin] performs the package + certificate check against it.
 */
object PrivilegedApps {
    @Volatile private var cached: String? = null

    fun allowlist(context: Context): String = cached ?: context.resources.openRawResource(R.raw.privileged_browsers)
        .bufferedReader().use { it.readText() }.also { cached = it }

    fun resolve(context: Context, info: CallingAppInfo): Caller {
        if (info.isOriginPopulated()) {
            val origin = runCatching { info.getOrigin(allowlist(context)) }.getOrNull()
                ?: throw SecurityException("${info.packageName} claimed a web origin but is not a known browser")
            return Caller(origin.trimEnd('/'), info.packageName, isBrowser = true)
        }
        // Native app: the origin is its signing certificate hash, and its right to use a site's
        // passkeys is checked against that site's Digital Asset Links file (see Caller.mayUse).
        val certs = info.signingInfo.apkContentsSigners.map { it.toByteArray() }
        return Caller(
            WebAuthn.apkKeyHashOrigin(certs.first()), info.packageName, isBrowser = false,
            certFingerprints = certs.map { c -> WebAuthn.sha256(c).joinToString(":") { "%02X".format(it) } },
        )
    }
}
