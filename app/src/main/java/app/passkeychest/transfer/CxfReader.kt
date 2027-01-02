package app.passkeychest.transfer

import app.passkeychest.backup.BackupPasskey
import app.passkeychest.crypto.Aead
import app.passkeychest.provider.AssetLinks
import java.util.Base64

/** What another app sent: the passkeys that can be kept here, and how much was left out. */
internal class ReceivedPasskeys(
    val passkeys: List<BackupPasskey>,
    /** How many of [passkeys] came without a PRF key and got a new one. */
    val withoutPrf: Int,
    /** Passkeys that are damaged, or whose kind of key this app can't use. */
    val unusable: Int,
    /** Everything that isn't a passkey: passwords, cards, notes. Never read, only counted. */
    val others: Int,
) {
    fun wipe() = passkeys.forEach { it.privateKey.fill(0); it.prfKey.fill(0) }
}

/**
 * Reads the passkeys out of a transfer in the FIDO Alliance's Credential Exchange Format 1.0
 * ([Google Play Services passes it on][PlayServicesTransfer]): accounts holding items holding
 * credentials. Apps may send a whole account whatever was asked for, so anything that isn't a
 * passkey is skipped without being turned into text (see [JsonScanner]).
 */
internal object CxfReader {
    private const val MAX_PASSKEYS = 10_000
    private const val MAX_NAME_BYTES = 4 * 1024
    private const val MAX_NAME = 256
    private const val MAX_RP_ID = 253
    private const val MAX_CREDENTIAL_ID = 1023
    private const val MAX_USER_ID = 64
    private const val PRF_KEY_BYTES = 32

    private class Read(val passkey: BackupPasskey, val hasPrf: Boolean)

    /** Throws [JsonScanException] if [data] isn't such a transfer. The caller wipes [data]. */
    fun read(data: ByteArray, now: Long = System.currentTimeMillis()): ReceivedPasskeys {
        val json = JsonScanner(data)
        val found = ArrayList<Read>()
        var unusable = 0
        var others = 0
        var accountsSeen = false

        fun item() {
            if (!json.atObject) return json.skip()
            var created: Long? = null
            // Read once the whole item is known: its date may follow its credentials.
            val passkeysAt = ArrayList<Int>()
            json.readObject { field ->
                when (field) {
                    "creationAt" -> created = json.readLong()
                    "credentials" -> json.readArray {
                        val start = json.position
                        if (!json.atObject) json.skip()
                        else {
                            var type: String? = null
                            json.readObject { if (it == "type") type = json.readText(64) else json.skip() }
                            if (type == "passkey") passkeysAt += start else others++
                        }
                    }
                    else -> json.skip()
                }
            }
            for (at in passkeysAt) {
                val passkey = if (found.size < MAX_PASSKEYS) passkey(JsonScanner(data, at), createdAt(created, now)) else null
                if (passkey != null) found += passkey else unusable++
            }
        }

        try {
            json.readObject { field ->
                if (field != "accounts") json.skip()
                else {
                    accountsSeen = true
                    json.readArray {
                        if (!json.atObject) json.skip()
                        else json.readObject { if (it == "items") json.readArray(::item) else json.skip() }
                    }
                }
            }
            if (!accountsSeen) throw JsonScanException()
        } catch (t: Throwable) {
            found.forEach { it.passkey.privateKey.fill(0); it.passkey.prfKey.fill(0) }
            throw t
        }
        return ReceivedPasskeys(found.map { it.passkey }, found.count { !it.hasPrf }, unusable, others)
    }

    /** In milliseconds; the format has seconds. A missing or impossible date becomes [now]. */
    private fun createdAt(seconds: Long?, now: Long): Long = seconds?.takeIf { it in 1..now / 1000 }?.times(1000) ?: now

    /** The passkey at the scanner's position, or null if something it can't work without is missing or wrong. */
    private fun passkey(json: JsonScanner, createdAt: Long): Read? {
        var credentialId: ByteArray? = null
        var userId: ByteArray? = null
        var rpId: String? = null
        var userName: String? = null
        var displayName: String? = null
        var pkcs8: ByteArray? = null
        var prfKey: ByteArray? = null
        json.readObject { field ->
            when (field) {
                "credentialId" -> credentialId = json.readBinary()
                "userHandle" -> userId = json.readBinary()
                "rpId" -> rpId = json.readText(MAX_RP_ID)
                "username" -> userName = json.readText(MAX_NAME_BYTES)?.take(MAX_NAME)
                "userDisplayName" -> displayName = json.readText(MAX_NAME_BYTES)?.take(MAX_NAME)
                "key" -> { pkcs8?.fill(0); pkcs8 = json.readBinary() }
                "fido2Extensions" -> { prfKey?.fill(0); prfKey = json.readPrfKey() }
                else -> json.skip()
            }
        }
        val key = pkcs8?.let { bytes -> TransferKeys.fromPkcs8(bytes).also { bytes.fill(0) } }
        val id = credentialId?.takeIf { it.size in 1..MAX_CREDENTIAL_ID }
        val user = userId?.takeIf { it.size in 1..MAX_USER_ID }
        val site = rpId?.takeIf(AssetLinks::isValidHost)
        if (key == null || id == null || user == null || site == null) {
            key?.privateKey?.fill(0)
            prfKey?.fill(0)
            return null
        }
        return Read(
            BackupPasskey(
                id, site, null, user, userName.orEmpty(), displayName?.ifBlank { null }, key.alg, createdAt,
                key.privateKey, prfKey ?: Aead.randomBytes(PRF_KEY_BYTES),
                // The format doesn't carry the flag, but what another app could send can be backed up.
                backupEligible = true,
            ),
            hasPrf = prfKey != null,
        )
    }

    private fun JsonScanner.readBinary(): ByteArray? {
        val text = readRaw() ?: return null
        return try {
            Base64.getUrlDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            text.fill(0)
        }
    }

    /**
     * The key for PRF with user verification, the only kind this app does. Its output is an HMAC
     * with this key over the same salt as here (see WebAuthn.prf), so it stays the same after a transfer.
     */
    private fun JsonScanner.readPrfKey(): ByteArray? {
        if (!atObject) { skip(); return null }
        var algorithm: String? = null
        var key: ByteArray? = null
        readObject { extension ->
            if (extension != "hmacCredentials" || !atObject) skip()
            else readObject { field ->
                when (field) {
                    "algorithm" -> algorithm = readText(64)
                    "credWithUV" -> { key?.fill(0); key = readBinary() }
                    else -> skip()
                }
            }
        }
        if (algorithm == "hmac-sha256" && key?.size == PRF_KEY_BYTES) return key
        key?.fill(0)
        return null
    }
}
