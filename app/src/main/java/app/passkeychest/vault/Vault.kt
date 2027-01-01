package app.passkeychest.vault

import android.content.Context
import android.util.AtomicFile
import app.passkeychest.R
import app.passkeychest.crypto.Aead
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.util.B64
import com.upokecenter.cbor.CBORObject
import app.passkeychest.crypto.Cbor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import javax.crypto.Cipher

/**
 * Non-secret passkey metadata plus the private material sealed under the secret data key. A
 * [hardware] passkey has no sealed material: its private key is in the secure element.
 */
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
     * Reported as the WebAuthn BE flag. Fixed at creation (relying parties may reject a change):
     * true for vault passkeys created since manual export existed, false for older ones.
     */
    val backupEligible: Boolean = false,
    /**
     * The private key is a non-exportable key in the secure element (see
     * [HardwareKeys.generatePasskey]) instead of sealed material in the vault. Such a passkey is
     * P-256, has its PRF key there too, is never backup-eligible and is left out of exports.
     */
    val hardware: Boolean = false,
    /**
     * A site has received PRF output from this passkey, so it may hold data encrypted with a key
     * derived from it. Only known from when PasskeyChest started recording it.
     */
    val prfUsed: Boolean = false,
    /**
     * Reported as the WebAuthn BS flag: the passkey is in a backup file, because an export that
     * included it was written, or because it was restored from one. Never cleared: the app can't
     * know whether that file still exists.
     */
    val backedUp: Boolean = false,
    /** When the site first said that it no longer accepts this passkey (see [Signal]); null if it accepts it, as far as known. */
    val rejectedAt: Long? = null,
    /** The user chose to go on offering a passkey the site rejected. Holds until the site accepts it again. */
    val keptByUser: Boolean = false,
) {
    /** Rejected by its site: not offered at sign-in and listed apart, but never deleted by the app. */
    val hidden: Boolean get() = rejectedAt != null && !keptByUser

    val idB64: String get() = B64.encode(credentialId)
    fun withLastUsed(t: Long, prf: Boolean = false) = copy(lastUsedAt = t, prfUsed = prfUsed || prf)
    fun withLabel(l: String?) = copy(label = l)
    fun withBackedUp() = copy(backedUp = true)
    fun withAccount(name: String, displayName: String?) = copy(userName = name, userDisplayName = displayName)
    fun withRejection(at: Long?, keptByUser: Boolean) = copy(rejectedAt = at, keptByUser = keptByUser)

    private fun copy(
        userName: String = this.userName, userDisplayName: String? = this.userDisplayName,
        lastUsedAt: Long? = this.lastUsedAt, label: String? = this.label, prfUsed: Boolean = this.prfUsed,
        backedUp: Boolean = this.backedUp, rejectedAt: Long? = this.rejectedAt, keptByUser: Boolean = this.keptByUser,
    ) = PasskeyEntry(credentialId, rpId, rpName, userId, userName, userDisplayName, alg, createdAt, lastUsedAt, sealedSecret,
        label, backupEligible, hardware, prfUsed, backedUp, rejectedAt, keptByUser)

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
 *   "body": AES-GCM(metaDek, {"passkeys":[...], "backupPassword": AES-GCM(secretDek, pw),
 *                            "fetchIcons": bool, "icons": {rpId: PNG}, "lastSignalAt": time,
 *                            "signalLog": [changes signals made in the last 7 days]}) }
 * ```
 * Envelope encryption keeps StrongBox (slow, tiny buffers) operations down to one 32-byte unwrap.
 */
class Vault private constructor(context: Context) {
    private val appContext = context

    /** "old" in the app's language now, for marking an older passkey of an account (see [oldLabel]). */
    private fun oldWord() = appContext.getString(R.string.vault_old_word)

    private val file = AtomicFile(File(context.noBackupFilesDir, "vault.json"))

    private data class State(
        val metaDekWrapped: ByteArray,
        val secretDekWrapped: ByteArray?,
        val passkeys: List<PasskeyEntry>,
        val backupPassword: ByteArray?,
        /** Opt-in: fetch site icons when a passkey is created. */
        val fetchIcons: Boolean = false,
        /** Site icons (small PNGs) by RP ID; only for sites that still have a passkey. */
        val icons: Map<String, ByteArray> = emptyMap(),
        /** When a site last sent a signal about a passkey here; the day is right, not the time. */
        val lastSignalAt: Long? = null,
        /** What signals changed in the last days (see [SignalEvent]); only for sites that still have a passkey. */
        val signalLog: List<SignalEvent> = emptyList(),
    ) {
        /** Drops icons and recent changes of sites that no longer have any passkey. */
        fun pruned() = copy(
            icons = icons.filterKeys { rp -> passkeys.any { it.rpId == rp } },
            signalLog = signalLog.filter { e -> passkeys.any { it.rpId == e.rpId } },
        )
    }

    // ---- Metadata (no user authentication; device must be unlocked) ----

    @Synchronized
    fun passkeys(): List<PasskeyEntry> = load().passkeys

    @Synchronized
    fun find(credentialId: ByteArray): PasskeyEntry? =
        load().passkeys.firstOrNull { it.credentialId.contentEquals(credentialId) }

    @Synchronized
    fun hasBackupPassword(): Boolean = load().backupPassword != null

    /** Deletes a passkey; for one kept in the secure element, its key there as well. */
    @Synchronized
    fun delete(credentialId: ByteArray) {
        val s = load()
        val entry = s.passkeys.firstOrNull { it.credentialId.contentEquals(credentialId) }
        save(s.copy(passkeys = s.passkeys.filterNot { it.credentialId.contentEquals(credentialId) }).pruned())
        // After the vault no longer lists it: a key without an entry is harmless, an entry without its key is not.
        if (entry?.hardware == true) HardwareKeys.deletePasskey(credentialId)
    }

    @Synchronized
    fun rename(credentialId: ByteArray, label: String?) {
        val clean = label?.trim()?.take(MAX_LABEL)?.ifEmpty { null }
        val s = load()
        save(s.copy(passkeys = s.passkeys.map { if (it.credentialId.contentEquals(credentialId)) it.withLabel(clean) else it }))
    }

    /** Marks every passkey of this account except the most recently created one as "(old)". */
    @Synchronized
    fun markOlderPasskeys(rpId: String, userId: ByteArray) {
        val s = load()
        save(s.copy(passkeys = markOlder(s.passkeys, rpId, userId, oldWord())))
    }

    /** Records that the passkeys with these [credentialIds] are now in a written backup file. */
    @Synchronized
    fun markBackedUp(credentialIds: Collection<String>) {
        val s = load()
        save(s.copy(passkeys = s.passkeys.map { if (it.idB64 in credentialIds) it.withBackedUp() else it }))
    }

    /** Records a sign-in; [prf] when the site received PRF output with it. */
    @Synchronized
    fun markUsed(credentialId: ByteArray, prf: Boolean = false) {
        val s = load()
        val now = System.currentTimeMillis()
        save(s.copy(passkeys = s.passkeys.map { if (it.credentialId.contentEquals(credentialId)) it.withLastUsed(now, prf) else it }))
    }

    // ---- Signals from sites ----

    /**
     * Applies a signal from [sender], who may use the site's passkeys, and returns what it changed
     * (see [signalChanges]), which is also kept for [signalLog]. Written only if it changes
     * something, or as the first of the day.
     */
    @Synchronized
    internal fun applySignal(signal: Signal, sender: SignalSender): List<SignalChange> {
        val s = load()
        if (s.passkeys.none(signal::concerns)) return emptyList()
        val now = System.currentTimeMillis()
        val updated = applySignal(s.passkeys, signal, now)
        if (updated === s.passkeys && s.lastSignalAt?.let(::dayOf) == dayOf(now)) return emptyList()
        val changes = signalChanges(s.passkeys, updated)
        save(s.copy(passkeys = updated, lastSignalAt = now, signalLog = s.signalLog + signalEvents(changes, sender, now)))
        return changes
    }

    /** What signals changed in the last 7 days, newest first. */
    @Synchronized
    internal fun signalLog(): List<SignalEvent> = load().signalLog.recent(System.currentTimeMillis()).sortedByDescending { it.at }

    /** The user's choice to offer a rejected passkey at sign-in all the same. */
    @Synchronized
    fun offerAgain(credentialId: ByteArray) {
        val s = load()
        save(s.copy(passkeys = s.passkeys.map {
            if (it.credentialId.contentEquals(credentialId) && it.hidden) it.withRejection(it.rejectedAt, keptByUser = true) else it
        }))
    }

    @Synchronized
    fun lastSignalAt(): Long? = load().lastSignalAt

    private fun dayOf(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

    // ---- Site icons (optional; metadata like the rest) ----

    @Synchronized
    fun fetchIconsEnabled(): Boolean = load().fetchIcons

    /** Only controls fetching: icons already stored are kept either way. */
    @Synchronized
    fun setFetchIcons(enabled: Boolean) {
        save(load().copy(fetchIcons = enabled))
    }

    @Synchronized
    fun icon(rpId: String): ByteArray? = load().icons[rpId]

    @Synchronized
    fun icons(): Map<String, ByteArray> = load().icons

    /** Stores [png] for [rpId], unless the setting was turned off or the site has no passkey. */
    @Synchronized
    fun setIcon(rpId: String, png: ByteArray) {
        val s = load()
        if (!s.fetchIcons || s.passkeys.none { it.rpId == rpId }) return
        save(s.copy(icons = s.icons + (rpId to png)))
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
            save(s.copy(secretDekWrapped = wrapped))
            return SecretSession(dek)
        }
        val wrapped = checkNotNull(s.secretDekWrapped)
        return SecretSession(request.cipher.doFinal(wrapped, HardwareKeys.GCM_IV_BYTES, wrapped.size - HardwareKeys.GCM_IV_BYTES))
    }

    fun secretOf(entry: PasskeyEntry, session: SecretSession): PasskeySecret {
        check(!entry.hardware) { "The key of this passkey is in the secure element" }
        val encoded = session.open(entry.sealedSecret, entry.credentialId)
        try {
            return PasskeySecret.decode(encoded)
        } finally {
            encoded.fill(0) // the decoded secret has its own arrays, which the caller wipes
        }
    }

    /**
     * Stores a passkey and returns the stored entry. A passkey already here for the same site and
     * user account is never deleted: its private key and PRF key may still be needed (the site may
     * reject the new one, or hold data encrypted with the old PRF output). With [markExistingOld]
     * it is kept under its name plus "(old)" ("(vecchia)" in Italian); the user deletes it by hand when it is no longer needed.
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
        prfUsed: Boolean = false,
        backedUp: Boolean = false,
        rejectedAt: Long? = null,
        markExistingOld: Boolean = true,
    ): PasskeyEntry {
        val encoded = secret.encode()
        val sealed = try { session.seal(encoded, credentialId) } finally { encoded.fill(0) }
        return store(
            PasskeyEntry(
                credentialId, rpId, rpName, userId, userName, userDisplayName, alg, createdAt, null,
                sealed, label?.trim()?.take(MAX_LABEL)?.ifEmpty { null },
                backupEligible, prfUsed = prfUsed, backedUp = backedUp, rejectedAt = rejectedAt,
            ),
            markExistingOld,
        )
    }

    /**
     * Stores a passkey whose P-256 private key was generated in the secure element for
     * [credentialId] (see [HardwareKeys.generatePasskey]). Only metadata is written, so no
     * [SecretSession] is needed. Existing passkeys of the account are kept, as in [add].
     */
    @Synchronized
    fun addHardware(
        credentialId: ByteArray, rpId: String, rpName: String?, userId: ByteArray,
        userName: String, userDisplayName: String?, prfUsed: Boolean = false,
    ): PasskeyEntry = store(
        PasskeyEntry(
            credentialId, rpId, rpName, userId, userName, userDisplayName, PasskeyAlgorithm.ES256,
            System.currentTimeMillis(), null, ByteArray(0), backupEligible = false, hardware = true, prfUsed = prfUsed,
        ),
        markExistingOld = true,
    )

    private fun store(entry: PasskeyEntry, markExistingOld: Boolean): PasskeyEntry {
        val s = load()
        val kept = s.passkeys.filterNot { it.credentialId.contentEquals(entry.credentialId) }.map {
            if (markExistingOld && it.rpId == entry.rpId && it.userId.contentEquals(entry.userId)) it.withLabel(oldLabel(it.label ?: it.accountName, oldWord()))
            else it
        }
        save(s.copy(passkeys = kept + entry).pruned())
        return entry
    }

    @Synchronized
    fun setBackupPassword(session: SecretSession, password: String) {
        val s = load()
        val bytes = password.toByteArray(Charsets.UTF_8)
        val sealed = try { session.seal(bytes, AAD_BACKUP_PASSWORD) } finally { bytes.fill(0) }
        save(s.copy(backupPassword = sealed))
    }

    @Synchronized
    fun backupPassword(session: SecretSession): String? {
        val bytes = session.open(load().backupPassword ?: return null, AAD_BACKUP_PASSWORD)
        try {
            return String(bytes, Charsets.UTF_8)
        } finally {
            bytes.fill(0)
        }
    }

    /** Deletes all passkeys, the backup password and every StrongBox key. */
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
                body.optBoolean("fetchIcons", false),
                body.optJSONObject("icons")?.let { o -> o.keys().asSequence().associateWith { B64.decode(o.getString(it)) } }.orEmpty(),
                if (body.has("lastSignalAt")) body.getLong("lastSignalAt") else null,
                body.optJSONArray("signalLog")?.let { a -> (0 until a.length()).mapNotNull { SignalEvent.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            )
        } finally {
            metaDek.fill(0)
        }
    }

    /** Also drops changes from signals older than 7 days, so they aren't kept after the page stops showing them. */
    private fun save(state: State) {
        val current = state.copy(signalLog = state.signalLog.recent(System.currentTimeMillis()))
        val metaDek = HardwareKeys.metaUnwrap(current.metaDekWrapped)
        try { write(current, metaDek) } finally { metaDek.fill(0) }
    }

    private fun write(state: State, metaDek: ByteArray) {
        val body = JSONObject()
            .put("passkeys", JSONArray(state.passkeys.map(::entryToJson)))
            .apply { state.backupPassword?.let { put("backupPassword", B64.encode(it)) } }
            .put("fetchIcons", state.fetchIcons)
            .put("icons", JSONObject(state.icons.mapValues { B64.encode(it.value) }))
            .put("lastSignalAt", state.lastSignalAt)
            .put("signalLog", JSONArray(state.signalLog.map { it.toJson() }))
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
        .apply { if (e.hardware) put("hardware", true) }
        .apply { if (e.prfUsed) put("prfUsed", true) }
        .apply { if (e.backedUp) put("backedUp", true) }
        .put("rejectedAt", e.rejectedAt)
        .apply { if (e.keptByUser) put("keptByUser", true) }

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
        hardware = o.optBoolean("hardware", false),
        prfUsed = o.optBoolean("prfUsed", false),
        backedUp = o.optBoolean("backedUp", false),
        rejectedAt = if (o.has("rejectedAt")) o.getLong("rejectedAt") else null,
        keptByUser = o.optBoolean("keptByUser", false),
    )

    companion object {
        const val MAX_LABEL = 64
        private val AAD_BODY = "passkeychest-vault-body-v1".toByteArray()
        private val AAD_BACKUP_PASSWORD = "passkeychest-backup-password-v1".toByteArray()

        @Volatile private var instance: Vault? = null
        /** @throws IllegalStateException on a phone this edition isn't for: no vault, and so no key, is ever made there. */
        fun get(context: Context): Vault {
            check(HardwareKeys.suitsPhone(context)) { "This edition of PasskeyChest is not for this device" }
            return instance ?: synchronized(this) { instance ?: Vault(context.applicationContext).also { instance = it } }
        }
    }
}

/** The words "(old)" is written with in each of the app's languages; any of them counts as marked. */
internal val OLD_WORDS = listOf("old", "vecchia")

/**
 * [name] marked as an older passkey of its account: "([word])" appended once, within
 * [Vault.MAX_LABEL]. [word] is in the app's language when the passkey is marked; the name is saved
 * that way, so one already ending in a mark of another language isn't marked again.
 */
internal fun oldLabel(name: String, word: String = OLD_WORDS[0]): String {
    if (OLD_WORDS.any { name.endsWith("($it)") }) return name
    val suffix = " ($word)"
    return (name.take(Vault.MAX_LABEL - suffix.length).trimEnd() + suffix).trim()
}

/**
 * [passkeys] with every passkey of the account ([rpId], [userId]) marked "(old)", except the most
 * recently created one, which is left untouched. Nothing is removed.
 */
internal fun markOlder(passkeys: List<PasskeyEntry>, rpId: String, userId: ByteArray, word: String = OLD_WORDS[0]): List<PasskeyEntry> {
    fun PasskeyEntry.inAccount() = this.rpId == rpId && this.userId.contentEquals(userId)
    val newest = passkeys.filter { it.inAccount() }.maxByOrNull { it.createdAt } ?: return passkeys
    return passkeys.map { if (it.inAccount() && it !== newest) it.withLabel(oldLabel(it.label ?: it.accountName, word)) else it }
}

fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
