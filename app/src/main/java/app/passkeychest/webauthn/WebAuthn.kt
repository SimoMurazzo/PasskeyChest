package app.passkeychest.webauthn

import app.passkeychest.crypto.Cbor
import app.passkeychest.crypto.AlgorithmOption
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.util.B64
import com.google.common.net.InternetDomainName
import com.upokecenter.cbor.CBORObject
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Inputs of the WebAuthn PRF extension for one credential. */
class PrfInputs(val first: ByteArray, val second: ByteArray?)

/** The PRF outputs for [PrfInputs], 32 bytes each. */
class PrfOutputs(val first: ByteArray, val second: ByteArray?)

class CreateOptions(
    val rpId: String?,
    val rpName: String?,
    val userId: ByteArray,
    val userName: String,
    val userDisplayName: String?,
    val challenge: String,
    val algorithms: List<Int>,
    val excludeCredentials: List<ByteArray>,
    val prfRequested: Boolean,
    val prfEval: PrfInputs?,
    val credPropsRequested: Boolean,
)

class GetOptions(
    val rpId: String?,
    val challenge: String,
    val allowCredentials: List<ByteArray>,
    val prfEval: PrfInputs?,
    val prfEvalByCredential: Map<String, PrfInputs>,
) {
    fun prfFor(credentialIdB64: String): PrfInputs? = prfEvalByCredential[credentialIdB64] ?: prfEval
}

/**
 * The WebAuthn "client + authenticator" work a credential provider does on Android: parse the
 * JSON request, build authenticator data, attestation object, client data and response JSON.
 * CBOR is produced by PeterO CBOR in CTAP2 canonical form; hashing/HMAC use the platform JCA.
 */
object WebAuthn {
    private const val FLAG_UP = 0x01
    private const val FLAG_UV = 0x04
    // Backup Eligible: the key can leave the device (manual encrypted export).
    private const val FLAG_BE = 0x08
    // Backup State: set once the passkey is in a backup file (see PasskeyEntry.backedUp). Never at
    // registration: a new passkey can't be in a backup yet.
    private const val FLAG_BS = 0x10
    private const val FLAG_AT = 0x40

    /**
     * All-zero AAGUID: the WebAuthn value for "authenticator not identified", shared by many
     * authenticators, so relying parties cannot single out this app.
     */
    val AAGUID = ByteArray(16)

    val TRANSPORTS = listOf("internal", "hybrid")

    // ---------------- Request parsing ----------------

    fun parseCreate(json: String): CreateOptions {
        val o = JSONObject(json)
        val rp = o.getJSONObject("rp")
        val user = o.getJSONObject("user")
        val ext = o.optJSONObject("extensions")
        val prf = ext?.optJSONObject("prf")
        // WebAuthn's rules for PRF inputs, applied here too: not every caller is a browser that did.
        require(prf?.has("evalByCredential") != true) { "evalByCredential is not allowed when creating a passkey" }
        // WebAuthn: a site that lists nothing means ES256 or RS256. One that lists only credential
        // types unknown here offers nothing usable, and gets no passkey (an empty list below).
        val params = o.optJSONArray("pubKeyCredParams").objects()
        val algorithms =
            if (params.isEmpty()) listOf(PasskeyAlgorithm.ES256.cose, PasskeyAlgorithm.RS256.cose)
            else params.filter { it.optString("type") == "public-key" }.map { it.getInt("alg") }
        return CreateOptions(
            rpId = rp.optNonEmpty("id"),
            rpName = rp.optNonEmpty("name"),
            userId = B64.decode(user.getString("id")),
            userName = user.optNonEmpty("name") ?: "",
            userDisplayName = user.optNonEmpty("displayName"),
            challenge = normalizeB64(o.getString("challenge")),
            algorithms = algorithms,
            excludeCredentials = credentialIds(o.optJSONArray("excludeCredentials")),
            prfRequested = prf != null,
            prfEval = prf?.optJSONObject("eval")?.let(::prfInputs),
            credPropsRequested = ext?.optBoolean("credProps") == true,
        )
    }

    fun parseGet(json: String): GetOptions {
        val o = JSONObject(json)
        val prf = o.optJSONObject("extensions")?.optJSONObject("prf")
        val byCred = prf?.optJSONObject("evalByCredential")
        val allowCredentials = credentialIds(o.optJSONArray("allowCredentials"))
        // WebAuthn's rules: inputs for a credential need that credential in a non-empty allow list,
        // under a valid, non-empty id given once. Checked before the user is asked anything.
        val byCredential = LinkedHashMap<String, PrfInputs>()
        for (key in byCred?.keys()?.asSequence().orEmpty()) {
            val id = B64.decode(key)
            require(id.isNotEmpty() && allowCredentials.any { it.contentEquals(id) }) { "evalByCredential names a credential that isn't in allowCredentials" }
            require(byCredential.put(B64.encode(id), prfInputs(byCred!!.getJSONObject(key))) == null) { "evalByCredential names a credential twice" }
        }
        return GetOptions(
            rpId = o.optNonEmpty("rpId"),
            challenge = normalizeB64(o.getString("challenge")),
            allowCredentials = allowCredentials,
            prfEval = prf?.optJSONObject("eval")?.let(::prfInputs),
            prfEvalByCredential = byCredential,
        )
    }

    /**
     * Algorithm choice, among those the relying party offers: the first option in [priority]
     * (the user's ranking, see [AlgorithmPriority]) that the relying party accepts. Within one
     * option (Ed25519 has two identifiers), the relying party's order decides.
     * The default ranking puts ML-DSA (post-quantum) first, then ES384 and RS256, then ES256
     * (what mainstream passkey providers use) and Ed25519.
     * Null when the relying party offers none of them ([parseCreate] has already turned "nothing
     * listed" into ES256 or RS256, between which the ranking chooses).
     */
    fun chooseAlgorithm(requested: List<Int>, priority: List<AlgorithmOption> = AlgorithmOption.DEFAULT): PasskeyAlgorithm? {
        val supported = requested.mapNotNull(PasskeyAlgorithm::fromCose)
        for (option in priority) supported.firstOrNull { it in option.algorithms }?.let { return it }
        return null
    }

    // ---------------- Origins ----------------

    /** Checks the WebAuthn rule that the RP ID is the origin's host or a registrable suffix of it. Offline. */
    fun rpIdMatchesWebOrigin(rpId: String, origin: String): Boolean {
        val uri = runCatching { URI(origin) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val id = rpId.lowercase()
        val secure = uri.scheme == "https" || (uri.scheme == "http" && host == "localhost")
        if (!secure || id.isEmpty() || id.startsWith(".")) return false
        // Reject bare TLD-like IDs.
        if (!id.contains('.') && id != "localhost") return false
        // A parent domain may be the RP ID only if it is a real site, not a public suffix such as
        // co.uk or github.io, which unrelated sites share. (A site that is itself a suffix may
        // still use its own name, as the HTML rule allows.)
        return host == id || (host.endsWith(".$id") && !isPublicSuffix(id))
    }

    /** Per the public suffix list bundled with Guava (ICANN and private sections). */
    private fun isPublicSuffix(domain: String): Boolean =
        runCatching { InternetDomainName.from(domain).isPublicSuffix }.getOrDefault(false)

    fun hostOf(origin: String): String? = runCatching { URI(origin).host?.lowercase() }.getOrNull()

    /** The origin's host, with its port when that isn't the scheme's default. Null if it has no host. */
    fun hostAndPort(origin: String): String? {
        val uri = runCatching { URI(origin) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val default = when (uri.scheme) { "https" -> 443; "http" -> 80; else -> -1 }
        return if (uri.port == -1 || uri.port == default) host else "$host:${uri.port}"
    }

    fun apkKeyHashOrigin(signingCert: ByteArray): String =
        "android:apk-key-hash:" + B64.encode(sha256(signingCert))

    // ---------------- Authenticator data ----------------

    fun registrationAuthData(rpId: String, credentialId: ByteArray, coseKey: ByteArray, backupEligible: Boolean): ByteArray =
        ByteBuffer.allocate(32 + 1 + 4 + 16 + 2 + credentialId.size + coseKey.size)
            .put(sha256(rpId.toByteArray()))
            .put((FLAG_UP or FLAG_UV or FLAG_AT or (if (backupEligible) FLAG_BE else 0)).toByte())
            .putInt(0) // signature counter: not used by multi-device-style passkeys
            .put(AAGUID)
            .putShort(credentialId.size.toShort())
            .put(credentialId)
            .put(coseKey)
            .array()

    fun assertionAuthData(rpId: String, backupEligible: Boolean, backedUp: Boolean): ByteArray =
        ByteBuffer.allocate(37)
            .put(sha256(rpId.toByteArray()))
            .put((FLAG_UP or FLAG_UV or (if (backupEligible) FLAG_BE else 0) or (if (backupEligible && backedUp) FLAG_BS else 0)).toByte())
            .putInt(0)
            .array()

    fun attestationObjectNone(authData: ByteArray): ByteArray = Cbor.encode(
        CBORObject.NewMap()
            .Add("fmt", "none")
            .Add("attStmt", CBORObject.NewMap())
            .Add("authData", authData),
    )

    // ---------------- Client data ----------------

    fun clientDataJson(type: String, challenge: String, origin: String, androidPackageName: String?): ByteArray =
        JSONObject()
            .put("type", type)
            .put("challenge", challenge)
            .put("origin", origin)
            .put("crossOrigin", false)
            .apply { androidPackageName?.let { put("androidPackageName", it) } }
            .toString()
            .toByteArray(Charsets.UTF_8)

    // ---------------- PRF ----------------

    /**
     * WebAuthn PRF evaluated the way CTAP2 hmac-secret does it:
     * HMAC-SHA-256(credentialPrfKey, SHA-256("WebAuthn PRF" || 0x00 || input)).
     */
    fun prf(prfKey: ByteArray, input: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(prfKey, "HmacSHA256"))
            doFinal(prfSalt(input))
        }

    /** What the passkey's PRF key is applied to for [input]; a secure-element key gets it as is. */
    fun prfSalt(input: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run {
        update("WebAuthn PRF".toByteArray(Charsets.US_ASCII))
        update(0)
        digest(input)
    }

    fun prfOutputs(prfKey: ByteArray, inputs: PrfInputs) =
        PrfOutputs(prf(prfKey, inputs.first), inputs.second?.let { prf(prfKey, it) })

    private fun prfResults(outputs: PrfOutputs) = JSONObject()
        .put("first", B64.encode(outputs.first))
        .apply { outputs.second?.let { put("second", B64.encode(it)) } }

    // ---------------- Responses ----------------

    fun registrationResponse(
        options: CreateOptions,
        credentialId: ByteArray,
        clientDataJson: ByteArray,
        authData: ByteArray,
        spki: ByteArray,
        alg: PasskeyAlgorithm,
        /** The PRF outputs for the inputs the site gave at creation, if it gave any. */
        prf: PrfOutputs?,
    ): String {
        val ext = JSONObject()
        if (options.credPropsRequested) ext.put("credProps", JSONObject().put("rk", true))
        if (options.prfRequested) {
            ext.put("prf", JSONObject().put("enabled", true).apply {
                if (prf != null) put("results", prfResults(prf))
            })
        }
        val id = B64.encode(credentialId)
        return JSONObject()
            .put("id", id)
            .put("rawId", id)
            .put("type", "public-key")
            .put("authenticatorAttachment", "platform")
            .put("response", JSONObject()
                .put("clientDataJSON", B64.encode(clientDataJson))
                .put("attestationObject", B64.encode(attestationObjectNone(authData)))
                .put("authenticatorData", B64.encode(authData))
                .put("transports", JSONArray(TRANSPORTS))
                .put("publicKey", B64.encode(spki))
                .put("publicKeyAlgorithm", alg.cose))
            .put("clientExtensionResults", ext)
            .toString()
    }

    fun assertionResponse(
        credentialId: ByteArray,
        clientDataJson: ByteArray,
        authData: ByteArray,
        signature: ByteArray,
        userHandle: ByteArray,
        /** The PRF outputs the site asked for, if any. */
        prf: PrfOutputs?,
    ): String {
        val ext = JSONObject()
        if (prf != null) ext.put("prf", JSONObject().put("results", prfResults(prf)))
        val id = B64.encode(credentialId)
        return JSONObject()
            .put("id", id)
            .put("rawId", id)
            .put("type", "public-key")
            .put("authenticatorAttachment", "platform")
            .put("response", JSONObject()
                .put("clientDataJSON", B64.encode(clientDataJson))
                .put("authenticatorData", B64.encode(authData))
                .put("signature", B64.encode(signature))
                .put("userHandle", B64.encode(userHandle)))
            .put("clientExtensionResults", ext)
            .toString()
    }

    // ---------------- Helpers ----------------

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    private fun normalizeB64(s: String) = B64.encode(B64.decode(s))

    private fun prfInputs(o: JSONObject) = PrfInputs(
        B64.decode(o.getString("first")),
        // A second input that is present but empty is still an input: it gets an output.
        if (o.has("second") && !o.isNull("second")) B64.decode(o.getString("second")) else null,
    )

    private fun credentialIds(a: JSONArray?) = a.objects()
        .filter { it.optString("type", "public-key") == "public-key" }
        .map { B64.decode(it.getString("id")) }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.optNonEmpty(key: String): String? =
        if (has(key) && !isNull(key)) getString(key).takeIf { it.isNotEmpty() } else null
}
