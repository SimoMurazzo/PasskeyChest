package app.passkeychest.crypto

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import app.passkeychest.util.B64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.UnrecoverableKeyException
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * The Android Keystore keys of the app, all generated inside StrongBox (a discrete secure
 * element), never exportable, and only usable while the device is unlocked. The TEE edition
 * keeps them in the TEE instead (see [Edition]). Two AES-256-GCM keys anchor all on-device
 * encryption:
 *
 * - [META_ALIAS] wraps the data key protecting passkey metadata (site, user name). It needs
 *   no per-use authentication, because the system queries passkey lists without UI.
 * - [AUTH_ALIAS] wraps the data key protecting private keys, PRF secrets and the backup
 *   password. Every single use needs a fresh biometric (Class 3) or device PIN/pattern/password
 *   authentication bound to that exact cipher operation (timeout 0 + CryptoObject).
 *
 * A passkey the user chose to keep in the secure element has its own P-256 signing key there
 * instead, and an HMAC key for the PRF extension (see [generatePasskey]), both with the same
 * per-use authentication.
 */
object HardwareKeys {
    private const val KEYSTORE = "AndroidKeyStore"
    const val META_ALIAS = "passkeychest.meta.v1"
    const val AUTH_ALIAS = "passkeychest.auth.v1"
    private const val PASSKEY_ALIAS_PREFIX = "passkeychest.passkey.v1."
    private const val PRF_ALIAS_PREFIX = "passkeychest.passkey-prf.v1."
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_TAG_BITS = 128
    const val GCM_IV_BYTES = 12

    const val AUTHENTICATORS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    private val keyStore: KeyStore by lazy { KeyStore.getInstance(KEYSTORE).apply { load(null) } }

    sealed interface Readiness {
        data object Ready : Readiness
        data object NoStrongBox : Readiness
        /** The TEE edition on a device that has StrongBox, which the StrongBox edition is for. */
        data object HasStrongBox : Readiness
        data object NoSecureLockScreen : Readiness
        data class NoAuthenticator(val code: Int) : Readiness
    }

    /** True in the TEE edition. */
    const val KEYS_IN_TEE = Edition.KEY_LEVEL == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT

    /**
     * Whether an edition that keeps its keys at [keyLevel] is the one for a phone: the StrongBox
     * edition for a phone that has StrongBox, the TEE edition for one that doesn't.
     */
    internal fun editionSuits(keyLevel: Int, hasStrongBox: Boolean): Boolean = when (keyLevel) {
        KeyProperties.SECURITY_LEVEL_STRONGBOX -> hasStrongBox
        KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> !hasStrongBox
        else -> false
    }

    /** Whether this edition is the one for this phone. Debug builds run anywhere (see [BuildFlags]). */
    fun suitsPhone(context: Context): Boolean =
        BuildFlags.ALLOW_NON_STRONGBOX || editionSuits(Edition.KEY_LEVEL, hasStrongBox(context))

    /** Hard requirements: the phone this edition is for, a secure lock screen, and a usable authenticator. */
    fun readiness(context: Context): Readiness {
        if (!suitsPhone(context)) return if (hasStrongBox(context)) Readiness.HasStrongBox else Readiness.NoStrongBox
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (!keyguard.isDeviceSecure) return Readiness.NoSecureLockScreen
        val code = context.getSystemService(BiometricManager::class.java).canAuthenticate(AUTHENTICATORS)
        if (code != BiometricManager.BIOMETRIC_SUCCESS) return Readiness.NoAuthenticator(code)
        return Readiness.Ready
    }

    fun hasStrongBox(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)

    /** True in every debug build: where its keys are is not checked, on any phone (see [BuildFlags]). */
    fun isInsecureDebugMode(): Boolean = BuildFlags.ALLOW_NON_STRONGBOX

    /** Aliases whose key was confirmed to be in the edition's hardware during this process (a Keystore call each). */
    private val verified = ConcurrentHashMap.newKeySet<String>()

    private fun getOrCreate(alias: String, userAuth: Boolean): SecretKey {
        (keyStore.getKey(alias, null) as SecretKey?)?.let { existing ->
            // Checked the first time each process loads it, not only at creation, so a key that
            // is somehow not in the edition's hardware is never used. It is not deleted here: the
            // vault depends on it, and the app then offers to erase the vault.
            if (!BuildFlags.ALLOW_NON_STRONGBOX && alias !in verified) {
                check(inRequiredHardware(existing)) { "Key $alias is not in the required secure hardware" }
                verified += alias
            }
            return existing
        }
        val key = try {
            generate(alias, userAuth, strongBox = !KEYS_IN_TEE)
        } catch (e: StrongBoxUnavailableException) {
            if (!BuildFlags.ALLOW_NON_STRONGBOX) throw e
            Log.w("HardwareKeys", "DEBUG BUILD: no StrongBox, creating $alias in the ordinary Keystore")
            generate(alias, userAuth, strongBox = false)
        }
        if (!BuildFlags.ALLOW_NON_STRONGBOX) {
            if (!inRequiredHardware(key)) {
                keyStore.deleteEntry(alias) // nothing is encrypted under it yet
                error("Key was not created in the required secure hardware")
            }
            verified += alias
        }
        return key
    }

    private fun generate(alias: String, userAuth: Boolean, strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setIsStrongBoxBacked(strongBox)
            .setUnlockedDeviceRequired(true)
            .apply {
                if (userAuth) {
                    setUserAuthenticationRequired(true)
                    // 0 = every operation needs its own authentication (CryptoObject-bound).
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    // The device credential can always unlock this key, so invalidating it when
                    // a fingerprint is enrolled (which requires that credential) adds no security
                    // and would only destroy the user's passkeys.
                    setInvalidatedByBiometricEnrollment(false)
                }
            }
            .build()
        // Throws StrongBoxUnavailableException when StrongBox is missing. Release builds have no
        // fallback; debug builds may retry without StrongBox (see getOrCreate).
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun inRequiredHardware(key: SecretKey): Boolean {
        val info = SecretKeyFactory.getInstance(key.algorithm, KEYSTORE)
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        return info.securityLevel == Edition.KEY_LEVEL
    }

    fun metaKey(): SecretKey = getOrCreate(META_ALIAS, userAuth = false)
    fun authKey(): SecretKey = getOrCreate(AUTH_ALIAS, userAuth = true)

    /** Cipher for the per-use authenticated key; pass it to the BiometricPrompt as CryptoObject. */
    fun authCipher(mode: Int, iv: ByteArray?): Cipher = Cipher.getInstance(TRANSFORMATION).apply {
        if (mode == Cipher.ENCRYPT_MODE) init(mode, authKey())
        else init(mode, authKey(), GCMParameterSpec(GCM_TAG_BITS, requireNotNull(iv)))
    }

    /** Wraps [data] with the metadata key. Output: iv || ciphertext+tag. */
    fun metaWrap(data: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, metaKey()) }
        return c.iv + c.doFinal(data)
    }

    fun metaUnwrap(blob: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, metaKey(), GCMParameterSpec(GCM_TAG_BITS, blob, 0, GCM_IV_BYTES))
        }
        return c.doFinal(blob, GCM_IV_BYTES, blob.size - GCM_IV_BYTES)
    }

    // ---- Secure-element passkeys: the passkey's own private key lives in StrongBox ----

    private fun passkeyAlias(credentialId: ByteArray) = PASSKEY_ALIAS_PREFIX + B64.encode(credentialId)
    private fun prfAlias(credentialId: ByteArray) = PRF_ALIAS_PREFIX + B64.encode(credentialId)

    /**
     * Generates the two keys of a passkey inside StrongBox and returns the public key: a P-256
     * signing key and an HMAC-SHA-256 key that computes the passkey's PRF outputs. Neither can be
     * exported or read by the app or the system: they can only sign and compute, and every
     * single operation needs its own biometric/PIN authentication, like [AUTH_ALIAS]. Slow
     * (secure element); call off the main thread.
     */
    fun generatePasskey(credentialId: ByteArray): PublicKey {
        val alias = passkeyAlias(credentialId)
        val prfAlias = prfAlias(credentialId)
        check(!keyStore.containsAlias(alias) && !keyStore.containsAlias(prfAlias)) { "A key for this passkey already exists" }
        try {
            val pair = generateVerified(alias, { generatePasskeyPair(alias, it) }) { inRequiredHardware(it.private) }
            generateVerified(prfAlias, { generatePrfKey(prfAlias, it) }, ::inRequiredHardware)
            return pair.public
        } catch (e: Throwable) {
            deletePasskey(credentialId) // never half a passkey
            throw e
        }
    }

    /** Runs [generate] for the edition's hardware and confirms the key is there; only debug builds may fall back. */
    private fun <K> generateVerified(alias: String, generate: (strongBox: Boolean) -> K, inRequiredHardware: (K) -> Boolean): K {
        val key = try {
            generate(!KEYS_IN_TEE)
        } catch (e: StrongBoxUnavailableException) {
            if (!BuildFlags.ALLOW_NON_STRONGBOX) throw e
            Log.w("HardwareKeys", "DEBUG BUILD: no StrongBox, creating a passkey key in the ordinary Keystore")
            generate(false)
        }
        if (!BuildFlags.ALLOW_NON_STRONGBOX) {
            if (!inRequiredHardware(key)) {
                keyStore.deleteEntry(alias)
                error("Key was not created in the required secure hardware")
            }
            verified += alias
        }
        return key
    }

    private fun generatePrfKey(alias: String, strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setKeySize(256)
            .setIsStrongBoxBacked(strongBox)
            .setUnlockedDeviceRequired(true)
            .setUserAuthenticationRequired(true)
            // Per use, like the signing key: a sign-in that asks for PRF output therefore takes
            // one more authentication for each output.
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            .setInvalidatedByBiometricEnrollment(false)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun generatePasskeyPair(alias: String, strongBox: Boolean): KeyPair {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setIsStrongBoxBacked(strongBox)
            .setUnlockedDeviceRequired(true)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            // As for the vault key: enrolling a fingerprint must not destroy passkeys, least of
            // all these, which are in no backup.
            .setInvalidatedByBiometricEnrollment(false)
            .build()
        return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE)
            .apply { initialize(spec) }
            .generateKeyPair()
    }

    private fun inRequiredHardware(key: PrivateKey): Boolean {
        val info = KeyFactory.getInstance(key.algorithm, KEYSTORE).getKeySpec(key, KeyInfo::class.java)
        return info.securityLevel == Edition.KEY_LEVEL
    }

    /**
     * A signature operation (ECDSA P-256 with SHA-256, DER output as WebAuthn expects) on a
     * secure-element passkey; pass it to the BiometricPrompt as CryptoObject, then update and sign.
     * @throws java.security.GeneralSecurityException if the key is gone or no longer usable.
     */
    fun passkeySignature(credentialId: ByteArray): Signature {
        val alias = passkeyAlias(credentialId)
        val key = keyStore.getKey(alias, null) as PrivateKey?
            ?: throw UnrecoverableKeyException("The key of this passkey is not in the secure element")
        if (!BuildFlags.ALLOW_NON_STRONGBOX && alias !in verified) {
            check(inRequiredHardware(key)) { "Key $alias is not in the required secure hardware" }
            verified += alias
        }
        return Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
    }

    /**
     * An HMAC-SHA-256 operation with a secure-element passkey's PRF key; pass it to the
     * BiometricPrompt as CryptoObject, then compute one output.
     */
    fun passkeyPrf(credentialId: ByteArray): Mac {
        val alias = prfAlias(credentialId)
        val key = keyStore.getKey(alias, null) as SecretKey
        if (!BuildFlags.ALLOW_NON_STRONGBOX && alias !in verified) {
            check(inRequiredHardware(key)) { "Key $alias is not in the required secure hardware" }
            verified += alias
        }
        return Mac.getInstance("HmacSHA256").apply { init(key) }
    }

    /** Deletes a secure-element passkey's keys. The passkey can't be used or recovered afterwards. */
    fun deletePasskey(credentialId: ByteArray) {
        for (alias in listOf(passkeyAlias(credentialId), prfAlias(credentialId))) {
            keyStore.deleteEntry(alias)
            verified -= alias
        }
    }

    /** Removes every hardware key. Everything encrypted under them, and every secure-element passkey, becomes unrecoverable. */
    fun destroyAll() {
        keyStore.deleteEntry(META_ALIAS)
        keyStore.deleteEntry(AUTH_ALIAS)
        keyStore.aliases().toList().filter { it.startsWith(PASSKEY_ALIAS_PREFIX) || it.startsWith(PRF_ALIAS_PREFIX) }
            .forEach(keyStore::deleteEntry)
        verified.clear()
    }
}
