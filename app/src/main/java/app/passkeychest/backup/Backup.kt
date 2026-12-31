package app.passkeychest.backup

import androidx.annotation.StringRes
import app.passkeychest.R
import app.passkeychest.crypto.Aead
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.util.B64
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Diceware passphrase from a 7776-word list (~12.9 bits per word), one word per line: the EFF large
 * wordlist, or in Italian a sample of the paroleitaliane list, chosen by the app's language
 * through `res/raw-it`.
 */
class Diceware(wordlist: InputStream) {
    private val words: List<String> = wordlist.bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() }
    private val random = SecureRandom()

    init {
        require(words.size == 7776 && words.toSet().size == 7776) { "Corrupt wordlist" }
    }

    fun generate(count: Int = 10): String = (1..count).joinToString(" ") { words[random.nextInt(words.size)] }
}

/**
 * A backup file this app can't read. [message] is the English text; [messageRes] is the same
 * text as a string resource, for showing it in the user's language.
 */
class BackupFormatException(@StringRes val messageRes: Int, message: String) : IllegalArgumentException(message)

/** Canonical form of a typed passphrase: lower-case words separated by single spaces. */
fun normalizePassphrase(s: String): String = s.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

/** One passkey in a decrypted backup. */
class BackupPasskey(
    val credentialId: ByteArray,
    val rpId: String,
    val rpName: String?,
    val userId: ByteArray,
    val userName: String,
    val userDisplayName: String?,
    val alg: PasskeyAlgorithm,
    val createdAt: Long,
    val privateKey: ByteArray,
    val prfKey: ByteArray,
    val label: String? = null,
    val backupEligible: Boolean = false,
    val prfUsed: Boolean = false,
    /** Set only while the passkey is hidden because its site rejected it (see PasskeyEntry.hidden). */
    val rejectedAt: Long? = null,
)

/**
 * Backup file: JSON with an Argon2id-derived key and AES-256-GCM authenticated encryption.
 * All header fields are bound to the ciphertext as associated data.
 * ```
 * { "format": "passkeychest-backup", "version": 1,
 *   "kdf": { "name": "argon2id", "salt": b64url, "memoryKiB": 65536, "iterations": 3, "parallelism": 1 },
 *   "cipher": { "name": "AES-256-GCM", "nonce": b64url },
 *   "ciphertext": b64url }
 * ```
 * The plaintext is JSON: { "passkeys": [ { credentialId, rpId, rpName, userId, userName,
 * userDisplayName, alg, createdAt, privateKey, prfKey, label?, backupEligible?, prfUsed?, rejectedAt? } ] } where privateKey is PKCS#8 DER for
 * ES256 (-7) and ES384 (-35), the 32-byte RFC 8032 private key for Ed25519 (-8/-19) and the 32-byte FIPS 204
 * seed for ML-DSA (-48/-49/-50). Binary values are base64url.
 */
object BackupCodec {
    private const val FORMAT = "passkeychest-backup"
    private const val MEMORY_KIB = 64 * 1024
    private const val ITERATIONS = 3
    private const val PARALLELISM = 1

    /** The largest backup file that is written or read. */
    const val MAX_FILE_BYTES = 16 * 1024 * 1024

    fun encrypt(passkeys: List<BackupPasskey>, passphrase: String): ByteArray {
        val plain = JSONObject().put("passkeys", JSONArray(passkeys.map(::toJson))).toString().toByteArray(Charsets.UTF_8)
        val salt = Aead.randomBytes(16)
        val key = deriveKey(passphrase, salt, MEMORY_KIB, ITERATIONS, PARALLELISM)
        try {
            val nonce = Aead.randomBytes(12)
            val aad = aad(salt, MEMORY_KIB, ITERATIONS, PARALLELISM, nonce)
            val ct = gcm(Cipher.ENCRYPT_MODE, key, nonce, aad, plain)
            return JSONObject()
                .put("format", FORMAT)
                .put("version", 1)
                .put("kdf", JSONObject()
                    .put("name", "argon2id")
                    .put("salt", B64.encode(salt))
                    .put("memoryKiB", MEMORY_KIB)
                    .put("iterations", ITERATIONS)
                    .put("parallelism", PARALLELISM))
                .put("cipher", JSONObject().put("name", "AES-256-GCM").put("nonce", B64.encode(nonce)))
                .put("ciphertext", B64.encode(ct))
                .toString(2)
                .toByteArray(Charsets.UTF_8)
        } finally {
            key.fill(0)
            plain.fill(0)
        }
    }

    /** @throws javax.crypto.AEADBadTagException on a wrong passphrase or tampered file. */
    fun decrypt(file: ByteArray, passphrase: String): List<BackupPasskey> {
        val o = JSONObject(String(file, Charsets.UTF_8))
        if (o.getString("format") != FORMAT || o.getInt("version") != 1) {
            throw BackupFormatException(R.string.provider_backup_not_passkeychest, "Not a PasskeyChest backup")
        }
        val kdf = o.getJSONObject("kdf")
        val cipher = o.getJSONObject("cipher")
        if (kdf.getString("name") != "argon2id" || cipher.getString("name") != "AES-256-GCM") {
            throw BackupFormatException(R.string.provider_backup_unsupported_algorithms, "Unsupported algorithms")
        }
        val salt = B64.decode(kdf.getString("salt"))
        val m = kdf.getInt("memoryKiB")
        val t = kdf.getInt("iterations")
        val p = kdf.getInt("parallelism")
        val nonce = B64.decode(cipher.getString("nonce"))
        // Bounds keep a hostile file from exhausting memory/CPU or weakening the KDF.
        if (salt.size !in 16..64 || nonce.size != 12) throw BackupFormatException(R.string.provider_backup_bad_header, "Bad header")
        if (m !in 19 * 1024..256 * 1024 || t !in 1..16 || p !in 1..8) {
            throw BackupFormatException(R.string.provider_backup_kdf_out_of_range, "KDF parameters out of range")
        }
        val key = deriveKey(passphrase, salt, m, t, p)
        val plain = try {
            gcm(Cipher.DECRYPT_MODE, key, nonce, aad(salt, m, t, p, nonce), B64.decode(o.getString("ciphertext")))
        } finally {
            key.fill(0)
        }
        try {
            val list = JSONObject(String(plain, Charsets.UTF_8)).getJSONArray("passkeys")
            return (0 until list.length()).map { fromJson(list.getJSONObject(it)) }
        } finally {
            plain.fill(0)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, m: Int, t: Int, p: Int): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(m)
            .withIterations(t)
            .withParallelism(p)
            .build()
        val out = ByteArray(32)
        val pw = normalizePassphrase(passphrase).toByteArray(Charsets.UTF_8)
        try {
            Argon2BytesGenerator().apply { init(params) }.generateBytes(pw, out)
        } finally {
            pw.fill(0)
        }
        return out
    }

    private fun aad(salt: ByteArray, m: Int, t: Int, p: Int, nonce: ByteArray) =
        "$FORMAT|1|argon2id|${B64.encode(salt)}|$m|$t|$p|AES-256-GCM|${B64.encode(nonce)}".toByteArray(Charsets.UTF_8)

    private fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(aad)
            doFinal(data)
        }

    private fun toJson(p: BackupPasskey) = JSONObject()
        .put("credentialId", B64.encode(p.credentialId))
        .put("rpId", p.rpId)
        .put("rpName", p.rpName)
        .put("userId", B64.encode(p.userId))
        .put("userName", p.userName)
        .put("userDisplayName", p.userDisplayName)
        .put("alg", p.alg.cose)
        .put("createdAt", p.createdAt)
        .put("privateKey", B64.encode(p.privateKey))
        .put("prfKey", B64.encode(p.prfKey))
        .put("label", p.label)
        .put("backupEligible", p.backupEligible)
        .apply { if (p.prfUsed) put("prfUsed", true) }
        .put("rejectedAt", p.rejectedAt)

    /** Keys of the wrong size or form are refused here, so a damaged or hand-made file can't put one in the vault. */
    private fun fromJson(o: JSONObject) = passkeyFromJson(o).also {
        if (it.prfKey.size != 32 || !PasskeyKeys.isWellFormedPrivateKey(it.alg, it.privateKey)) {
            it.privateKey.fill(0); it.prfKey.fill(0)
            throw BackupFormatException(R.string.provider_backup_bad_key, "A key in the backup is not valid")
        }
    }

    private fun passkeyFromJson(o: JSONObject) = BackupPasskey(
        credentialId = B64.decode(o.getString("credentialId")),
        rpId = o.getString("rpId"),
        rpName = o.optString("rpName").ifEmpty { null },
        userId = B64.decode(o.getString("userId")),
        userName = o.getString("userName"),
        userDisplayName = o.optString("userDisplayName").ifEmpty { null },
        alg = PasskeyAlgorithm.fromCose(o.getInt("alg"))
            ?: throw BackupFormatException(R.string.provider_backup_unsupported_algorithm, "Unsupported algorithm"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        privateKey = B64.decode(o.getString("privateKey")),
        prfKey = B64.decode(o.getString("prfKey")),
        label = o.optString("label").ifEmpty { null },
        backupEligible = o.optBoolean("backupEligible", false),
        prfUsed = o.optBoolean("prfUsed", false),
        rejectedAt = if (o.has("rejectedAt")) o.getLong("rejectedAt") else null,
    )
}
