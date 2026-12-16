package app.passkeychest.vault

import android.content.Context
import android.util.AtomicFile
import app.passkeychest.crypto.Aead
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.util.B64
import com.upokecenter.cbor.CBORObject
import app.passkeychest.crypto.Cbor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.crypto.Cipher

/** Non-secret passkey metadata plus the private material sealed under the secret data key. */
class PasskeyEntry(
    val credentialId: ByteArray,
    val rpId: String,
    val rpName: String?,
    val userId: ByteArray,
    val userName: String,
    val userDisplayName: String?,
    val alg: PasskeyAlgorithm,
    val createdAt: Long,
    val lastUsedAt: Long?,
    internal val sealedSecret: ByteArray,
    /** Optional user-chosen name for this entry, independent of the account's user name. */
    val label: String? = null,
    /**
     * Reported as the WebAuthn BE and BS flags. Fixed at creation (relying parties may reject a
     * change): true for passkeys created since manual export existed, false for older ones.
     */
    val backupEligible: Boolean = false,
) {
    val idB64: String get() = B64.encode(credentialId)
    fun withLastUsed(t: Long) = PasskeyEntry(credentialId, rpId, rpName, userId, userName, userDisplayName, alg, createdAt, t, sealedSecret, label, backupEligible)
    fun withLabel(l: String?) = PasskeyEntry(credentialId, rpId, rpName, userId, userName, userDisplayName, alg, createdAt, lastUsedAt, sealedSecret, l, backupEligible)

    /** The account as the relying party named it. */
    val accountName: String get() = userDisplayName?.takeIf { it.isNotBlank() } ?: userName
}

/** Private key + PRF (hmac-secret style) key of one passkey. Call [wipe] when done. */
class PasskeySecret(val privateKey: ByteArray, val prfKey: ByteArray) {
    fun wipe() { privateKey.fill(0); prfKey.fill(0) }

    internal fun encode(): ByteArray = Cbor.encode(CBORObject.NewMap().Add(1, privateKey).Add(2, prfKey))

    internal companion object {
        fun decode(bytes: ByteArray): PasskeySecret {
            val m = CBORObject.DecodeFromBytes(bytes)
            return PasskeySecret(m[1].GetByteString(), m[2].GetByteString())
        }
    }
}

/**
 * A cipher that must be authorized by a BiometricPrompt (CryptoObject) before [Vault.unlock].
 * The first time, it encrypts a newly generated secret data key; afterwards it decrypts it.
 */
class AuthRequest internal constructor(val cipher: Cipher, internal val initializing: Boolean)

/** The unwrapped secret data key, valid for one user-authorized operation. */
class SecretSession internal constructor(private val dek: ByteArray) : AutoCloseable {
    internal fun seal(data: ByteArray, aad: ByteArray) = Aead.seal(dek, data, aad)
    internal fun open(blob: ByteArray, aad: ByteArray) = Aead.open(dek, blob, aad)
    override fun close() = dek.fill(0)
}

/**
 * Encrypted on-disk store, a single JSON file:
 * ```
 * { "v":1, "metaDek": <StrongBox meta key wrap>, "secretDek": <StrongBox auth key wrap>,
 *   "body": AES-GCM(metaDek, {"passkeys":[...], "backupPassword": AES-GCM(secretDek, pw)}) }
 * ```
 * Envelope encryption keeps StrongBox (slow, tiny buffers) operations down to one 32-byte unwrap.
 */
class Vault private constructor(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "vault.json"))

    private class State(
        val metaDekWrapped: ByteArray,
        val secretDekWrapped: ByteArray?,
        val passkeys: List<PasskeyEntry>,
        val backupPassword: ByteArray?,
    )

    // ---- Metadata (no user authentication; device must be unlocked) ----

    @Synchronized
    fun passkeys(): List<PasskeyEntry> = load().passkeys

    @Synchronized
    fun find(credentialId: ByteArray): PasskeyEntry? =
        load().passkeys.firstOrNull { it.credentialId.contentEquals(credentialId) }

    @Synchronized
    fun hasBackupPassword(): Boolean = load().backupPassword != null

    @Synchronized
    fun delete(credentialId: ByteArray) {
        val s = load()
        save(State(s.metaDekWrapped, s.secretDekWrapped, s.passkeys.filterNot { it.credentialId.contentEquals(credentialId) }, s.backupPassword))
    }

    @Synchronized
    fun rename(credentialId: ByteArray, label: String?) {
        val clean = label?.trim()?.take(MAX_LABEL)?.ifEmpty { null }
        val s = load()
        save(State(s.metaDekWrapped, s.secretDekWrapped, s.passkeys.map { if (it.credentialId.contentEquals(credentialId)) it.withLabel(clean) else it }, s.backupPassword))
    }

    @Synchronized
    fun markUsed(credentialId: ByteArray) {
        val s = load()
        val now = System.currentTimeMillis()
        save(State(s.metaDekWrapped, s.secretDekWrapped, s.passkeys.map { if (it.credentialId.contentEquals(credentialId)) it.withLastUsed(now) else it }, s.backupPassword))
    }

    // ---- Secrets (each operation needs a fresh biometric/PIN authorization) ----

    @Synchronized
    fun authRequest(): AuthRequest {
        val wrapped = load().secretDekWrapped
        return if (wrapped == null) AuthRequest(HardwareKeys.authCipher(Cipher.ENCRYPT_MODE, null), true)
        else AuthRequest(HardwareKeys.authCipher(Cipher.DECRYPT_MODE, wrapped.copyOf(HardwareKeys.GCM_IV_BYTES)), false)
    }

    /** Uses the now-authorized cipher to obtain the secret data key (creating it on first use). */
    @Synchronized
    fun unlock(request: AuthRequest): SecretSession {
        val s = load()
        if (request.initializing) {
            check(s.secretDekWrapped == null) { "Vault was initialized concurrently, try again" }
            val dek = Aead.randomBytes(32)
            val wrapped = request.cipher.iv + request.cipher.doFinal(dek)
            save(State(s.metaDekWrapped, wrapped, s.passkeys, s.backupPassword))
            return SecretSession(dek)
        }
        val wrapped = checkNotNull(s.secretDekWrapped)
        return SecretSession(request.cipher.doFinal(wrapped, HardwareKeys.GCM_IV_BYTES, wrapped.size - HardwareKeys.GCM_IV_BYTES))
    }

    fun secretOf(entry: PasskeyEntry, session: SecretSession): PasskeySecret =
        PasskeySecret.decode(session.open(entry.sealedSecret, entry.credentialId))

    /**
     * Stores a passkey. An existing passkey for the same site and user account is replaced, as the
     * WebAuthn spec requires for discoverable credentials. Returns the stored entry.
     */
    @Synchronized
    fun add(
        session: SecretSession,
        secret: PasskeySecret,
        credentialId: ByteArray, rpId: String, rpName: String?, userId: ByteArray,
        userName: String, userDisplayName: String?, alg: PasskeyAlgorithm,
        createdAt: Long = System.currentTimeMillis(),
        label: String? = null,
        backupEligible: Boolean = true,
    ): PasskeyEntry {
        val entry = PasskeyEntry(
            credentialId, rpId, rpName, userId, userName, userDisplayName, alg, createdAt, null,
            session.seal(secret.encode(), credentialId), label?.trim()?.take(MAX_LABEL)?.ifEmpty { null },
            backupEligible,
        )
        val s = load()
        val kept = s.passkeys.filterNot {
            (it.rpId == rpId && it.userId.contentEquals(userId)) || it.credentialId.contentEquals(credentialId)
        }
        save(State(s.metaDekWrapped, s.secretDekWrapped, kept + entry, s.backupPassword))
        return entry
    }

    @Synchronized
    fun setBackupPassword(session: SecretSession, password: String) {
        val s = load()
        val sealed = session.seal(password.toByteArray(Charsets.UTF_8), AAD_BACKUP_PASSWORD)
        save(State(s.metaDekWrapped, s.secretDekWrapped, s.passkeys, sealed))
    }

    @Synchronized
    fun backupPassword(session: SecretSession): String? =
        load().backupPassword?.let { String(session.open(it, AAD_BACKUP_PASSWORD), Charsets.UTF_8) }

    /** Deletes all passkeys, the backup password and both StrongBox keys. */
    @Synchronized
    fun wipeEverything() {
        file.delete()
        HardwareKeys.destroyAll()
    }

    // ---- Persistence ----

    private fun load(): State {
        if (!file.baseFile.exists()) {
            val metaDek = Aead.randomBytes(32)
            val state = State(HardwareKeys.metaWrap(metaDek), null, emptyList(), null)
            write(state, metaDek)
            return state
        }
        val outer = JSONObject(String(file.readFully(), Charsets.UTF_8))
        require(outer.getInt("v") == 1) { "Unsupported vault version" }
        val metaDekWrapped = B64.decode(outer.getString("metaDek"))
        val metaDek = HardwareKeys.metaUnwrap(metaDekWrapped)
        try {
            val body = JSONObject(String(Aead.open(metaDek, B64.decode(outer.getString("body")), AAD_BODY), Charsets.UTF_8))
            val list = body.getJSONArray("passkeys")
            return State(
                metaDekWrapped,
                outer.optString("secretDek").takeIf { it.isNotEmpty() }?.let(B64::decode),
                (0 until list.length()).map { entryFromJson(list.getJSONObject(it)) },
                body.optString("backupPassword").takeIf { it.isNotEmpty() }?.let(B64::decode),
            )
        } finally {
            metaDek.fill(0)
        }
    }

    private fun save(state: State) {
        val metaDek = HardwareKeys.metaUnwrap(state.metaDekWrapped)
        try { write(state, metaDek) } finally { metaDek.fill(0) }
    }

    private fun write(state: State, metaDek: ByteArray) {
        val body = JSONObject()
            .put("passkeys", JSONArray(state.passkeys.map(::entryToJson)))
            .apply { state.backupPassword?.let { put("backupPassword", B64.encode(it)) } }
        val outer = JSONObject()
            .put("v", 1)
            .put("metaDek", B64.encode(state.metaDekWrapped))
            .apply { state.secretDekWrapped?.let { put("secretDek", B64.encode(it)) } }
            .put("body", B64.encode(Aead.seal(metaDek, body.toString().toByteArray(Charsets.UTF_8), AAD_BODY)))
        val out = file.startWrite()
        try {
            out.write(outer.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private fun entryToJson(e: PasskeyEntry) = JSONObject()
        .put("credentialId", B64.encode(e.credentialId))
        .put("rpId", e.rpId)
        .put("rpName", e.rpName)
        .put("userId", B64.encode(e.userId))
        .put("userName", e.userName)
        .put("userDisplayName", e.userDisplayName)
        .put("alg", e.alg.cose)
        .put("createdAt", e.createdAt)
        .put("lastUsedAt", e.lastUsedAt)
        .put("secret", B64.encode(e.sealedSecret))
        .put("label", e.label)
        .put("backupEligible", e.backupEligible)

    private fun entryFromJson(o: JSONObject) = PasskeyEntry(
        credentialId = B64.decode(o.getString("credentialId")),
        rpId = o.getString("rpId"),
        rpName = o.optStringOrNull("rpName"),
        userId = B64.decode(o.getString("userId")),
        userName = o.getString("userName"),
        userDisplayName = o.optStringOrNull("userDisplayName"),
        alg = requireNotNull(PasskeyAlgorithm.fromCose(o.getInt("alg"))),
        createdAt = o.getLong("createdAt"),
        lastUsedAt = if (o.has("lastUsedAt")) o.getLong("lastUsedAt") else null,
        sealedSecret = B64.decode(o.getString("secret")),
        label = o.optStringOrNull("label"),
        backupEligible = o.optBoolean("backupEligible", false),
    )

    companion object {
        const val MAX_LABEL = 64
        private val AAD_BODY = "passkeychest-vault-body-v1".toByteArray()
        private val AAD_BACKUP_PASSWORD = "passkeychest-backup-password-v1".toByteArray()

        @Volatile private var instance: Vault? = null
        fun get(context: Context): Vault =
            instance ?: synchronized(this) { instance ?: Vault(context.applicationContext).also { instance = it } }
    }
}

fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
