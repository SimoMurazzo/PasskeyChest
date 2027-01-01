package app.passkeychest.provider

import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import androidx.credentials.provider.PendingIntentHandler
import androidx.lifecycle.lifecycleScope
import app.passkeychest.IdleExit
import app.passkeychest.R
import app.passkeychest.crypto.isKeysNotReleased
import app.passkeychest.crypto.AlgorithmPriority
import app.passkeychest.crypto.Aead
import app.passkeychest.crypto.AuthFailedException
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.crypto.StorageMode
import app.passkeychest.crypto.StoragePlan
import app.passkeychest.crypto.authorize
import app.passkeychest.ui.followAppLanguage
import app.passkeychest.ui.OverOtherAppsTheme
import app.passkeychest.ui.NoticeDialog
import app.passkeychest.ui.StorageChoiceDialog
import app.passkeychest.ui.StorageRefusedDialog
import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeySecret
import app.passkeychest.vault.Vault
import app.passkeychest.webauthn.PrfInputs
import app.passkeychest.webauthn.PrfOutputs
import app.passkeychest.webauthn.WebAuthn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible activity the Credential Manager launches when the user picks this app. It verifies
 * the caller, asks for biometric/PIN (bound to the StrongBox key), performs the WebAuthn
 * operation and hands the JSON result back to the system. Its only visible content is the
 * question where to keep a new passkey, when the user chose to be asked.
 */
class ProviderActivity : ComponentActivity() {

    private class CreateFailure(val error: CreateCredentialException) : Exception(error.message)
    private class GetFailure(val error: GetCredentialException) : Exception(error.message)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        followAppLanguage(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IdleExit.acquire() // until onDestroy: the process must outlive the request, not the result
        val readiness = HardwareKeys.readiness(this)
        if (readiness != HardwareKeys.Readiness.Ready) {
            fail(IllegalStateException("PasskeyChest can't be used on this device as it is: $readiness"))
            return
        }
        lifecycleScope.launch {
            try {
                when (intent.action) {
                    ACTION_CREATE -> create()
                    ACTION_GET -> get()
                    ACTION_KEYS_NOT_RELEASED -> {
                        // The entry Android's passkey sheet shows instead of the passkeys (see ChestProviderService).
                        tellKeysNotReleased()
                        setResult(RESULT_CANCELED)
                        finish()
                    }
                    else -> finish()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Request failed", e)
                // Say what helps before the request fails; the browser would only report a generic error.
                if (e.isKeysNotReleased()) runCatching { tellKeysNotReleased() }
                fail(e)
            }
        }
    }

    override fun onDestroy() {
        IdleExit.release()
        super.onDestroy()
    }

    // ---------------- Registration ----------------

    private suspend fun create() {
        val request = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
            ?: throw IllegalStateException("Missing request")
        val pk = request.callingRequest as? CreatePublicKeyCredentialRequest
            ?: throw CreateFailure(CreateCredentialUnknownException("Only passkeys are supported"))
        val caller = runCatching { PrivilegedApps.resolve(this, request.callingAppInfo) }
            .getOrElse { throw CreateFailure(CreatePublicKeyCredentialDomException(SecurityError(), it.message)) }
        val options = WebAuthn.parseCreate(pk.requestJson)
        val rpId = options.rpId ?: WebAuthn.hostOf(caller.origin)
            ?: throw CreateFailure(CreatePublicKeyCredentialDomException(SecurityError(), "No relying party ID"))
        if (!withContext(Dispatchers.IO) { caller.mayUse(rpId) }) {
            throw CreateFailure(CreatePublicKeyCredentialDomException(SecurityError(), notAllowedMessage(caller, rpId)))
        }
        val alg = WebAuthn.chooseAlgorithm(options.algorithms, AlgorithmPriority.load(this))
            ?: throw CreateFailure(CreatePublicKeyCredentialDomException(NotSupportedError(), "No supported algorithm"))
        val vault = Vault.get(this)
        // A passkey the site rejected doesn't count as one it has: it isn't offered at sign-in, so
        // refusing a new one because of it would leave the user with no way in.
        val kept = withContext(Dispatchers.IO) { vault.passkeys() }
        val stored = kept.filterNot { it.hidden }
        if (stored.any { p -> p.rpId == rpId && options.excludeCredentials.any { it.contentEquals(p.credentialId) } }) {
            throw CreateFailure(CreatePublicKeyCredentialDomException(InvalidStateError(), "A passkey for this account already exists here"))
        }
        // The site didn't exclude it, so a second passkey for this account is created. Say so
        // before the user approves; the existing one is kept (see Vault.add), a hidden one too.
        val hasExisting = kept.any { it.rpId == rpId && it.userId.contentEquals(options.userId) }

        // Where the private key goes: the vault (any algorithm, exportable) or the secure element
        // itself (P-256, never exportable). The user's setting decides, or the user does now.
        val plan = StoragePlan.of(StorageMode.load(this), options.algorithms)
        val inSecureElement = when (plan) {
            StoragePlan.SecureElement -> true
            StoragePlan.Ask -> askStorage(rpId, alg, secureElementAvailable = true)
            StoragePlan.AskVaultOnly -> askStorage(rpId, alg, secureElementAvailable = false)
            StoragePlan.Vault -> false
            StoragePlan.Refuse -> {
                // "Secure element only" means only: never an exportable passkey instead. Say why, then fail.
                tellStorageRefused(rpId)
                throw CreateFailure(CreatePublicKeyCredentialDomException(NotSupportedError(),
                    "The site doesn't accept P-256 keys, which the secure element requires"))
            }
        }
        val notices = listOfNotNull(
            caller.requesterNotice(this, rpId),
            // A vault passkey answers PRF inputs given at creation: this approval releases that key too.
            getString(R.string.provider_prf_notice).takeIf { !inSecureElement && options.prfRequested && options.prfEval != null },
            getString(R.string.provider_existing_marked_old).takeIf { hasExisting },
            getString(R.string.provider_kept_in_secure_element).takeIf { inSecureElement },
        ).joinToString(" ").ifEmpty { null }
        // 16 random bytes, the length Google Password Manager and Bitwarden use.
        val credentialId = Aead.randomBytes(16)
        val clientData = WebAuthn.clientDataJson("webauthn.create", options.challenge, caller.origin,
            caller.packageName.takeUnless { caller.isBrowser })
        val title = getString(R.string.provider_create_title, rpId)
        val subtitle = subtitleFor(options.userName, caller)

        // PRF inputs given at creation are answered at creation, so the site has its key at once.
        val prfInputs = options.prfEval.takeIf { options.prfRequested }
        val json = if (inSecureElement) {
            val public = withContext(Dispatchers.IO) { PasskeyKeys.es256Public(HardwareKeys.generatePasskey(credentialId)) }
            val prf: PrfOutputs?
            try {
                // Approval is bound to the new key's first signature, which also proves the key
                // answers to this authentication. The signature itself isn't sent (no attestation).
                val signature = withContext(Dispatchers.IO) { HardwareKeys.passkeySignature(credentialId) }
                authorize(signature, title, subtitle, notices)
                withContext(Dispatchers.Default) { signature.update(clientData); signature.sign() }
                // As at sign-in, each output takes a prompt of its own; cancelling one cancels the creation.
                prf = prfInputs?.let { secureElementPrf(credentialId, rpId, subtitle, caller.requesterNotice(this, rpId), it) }
                withContext(Dispatchers.IO) {
                    vault.addHardware(credentialId, rpId, options.rpName, options.userId, options.userName, options.userDisplayName,
                        prfUsed = prf != null)
                }
            } catch (e: Throwable) {
                // Cancelled or failed: no passkey was created, so its key must not stay behind.
                runCatching { HardwareKeys.deletePasskey(credentialId) }
                throw e
            }
            WebAuthn.registrationResponse(
                options, credentialId, clientData,
                WebAuthn.registrationAuthData(rpId, credentialId, public.coseKey, backupEligible = false),
                public.spki, PasskeyAlgorithm.ES256, prf,
            )
        } else {
            val auth = withContext(Dispatchers.IO) { vault.authRequest() }
            authorize(auth.cipher, title, subtitle, notices)
            withContext(Dispatchers.Default) {
                // Generated before the vault is unlocked: an RSA key takes a second or more, and
                // the vault's key should be in memory only while the new one is sealed.
                val key = PasskeyKeys.generate(alg)
                // The request may have been cancelled meanwhile: then no passkey is saved, as the
                // site would never learn of it.
                ensureActive()
                val secret = PasskeySecret(key.privateKey, Aead.randomBytes(32))
                try {
                    vault.unlock(auth).use { session ->
                        // PRF output given at creation counts as use, like at sign-in.
                        vault.add(session, secret, credentialId, rpId, options.rpName, options.userId,
                            options.userName, options.userDisplayName, alg, prfUsed = prfInputs != null)
                    }
                    WebAuthn.registrationResponse(
                        options, credentialId, clientData,
                        WebAuthn.registrationAuthData(rpId, credentialId, key.coseKey, backupEligible = true),
                        key.spki, alg, prfInputs?.let { WebAuthn.prfOutputs(secret.prfKey, it) },
                    )
                } finally {
                    secret.wipe()
                }
            }
        }
        // Optional (off by default): the site icon, fetched after the response is sent.
        SiteIcons.fetchInBackground(this, rpId)
        val result = Intent()
        PendingIntentHandler.setCreateCredentialResponse(result, CreatePublicKeyCredentialResponse(json))
        setResult(RESULT_OK, result)
        finish()
    }

    // ---------------- Authentication ----------------

    private suspend fun get() {
        val request = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
            ?: throw IllegalStateException("Missing request")
        val option = request.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
            ?: throw GetFailure(GetCredentialUnknownException("No passkey option"))
        val caller = runCatching { PrivilegedApps.resolve(this, request.callingAppInfo) }
            .getOrElse { throw GetFailure(GetPublicKeyCredentialDomException(SecurityError(), it.message)) }
        val options = WebAuthn.parseGet(option.requestJson)
        val rpId = options.rpId ?: WebAuthn.hostOf(caller.origin)
            ?: throw GetFailure(GetPublicKeyCredentialDomException(SecurityError(), "No relying party ID"))
        if (!withContext(Dispatchers.IO) { caller.mayUse(rpId) }) {
            throw GetFailure(GetPublicKeyCredentialDomException(SecurityError(), notAllowedMessage(caller, rpId)))
        }
        val credentialId = B64.decode(intent.getStringExtra(EXTRA_CREDENTIAL_ID) ?: throw IllegalStateException("No credential"))
        val vault = Vault.get(this)
        val entry = withContext(Dispatchers.IO) { vault.find(credentialId) }
        // Hidden: its site rejected it after it was listed for this sign-in.
        if (entry == null || entry.rpId != rpId || entry.hidden ||
            (options.allowCredentials.isNotEmpty() && options.allowCredentials.none { it.contentEquals(credentialId) })
        ) {
            throw GetFailure(GetPublicKeyCredentialDomException(NotAllowedError(), "Passkey not valid for this site"))
        }

        // Built and checked before the prompt, so a malformed request never reaches the vault.
        val clientData = WebAuthn.clientDataJson("webauthn.get", options.challenge, caller.origin,
            caller.packageName.takeUnless { caller.isBrowser })
        val clientDataHash = runCatching { caller.clientDataHash(option.clientDataHash, clientData) }
            .getOrElse { throw GetFailure(GetPublicKeyCredentialDomException(SecurityError(), it.message)) }

        val title = getString(R.string.provider_sign_in_title, rpId)
        val subtitle = subtitleFor(entry.userName, caller)
        val authData = WebAuthn.assertionAuthData(rpId, entry.backupEligible, entry.backedUp)
        var prfGiven = false
        val json = if (entry.hardware) {
            // The secure element signs: the private key never enters this process, and the vault
            // isn't unlocked.
            val signer = withContext(Dispatchers.IO) {
                runCatching { HardwareKeys.passkeySignature(credentialId) }.getOrElse {
                    Log.w(TAG, "Secure-element key unusable", it)
                    throw GetFailure(GetPublicKeyCredentialDomException(NotAllowedError(),
                        "The key of this passkey is no longer usable in the secure element"))
                }
            }
            authorize(signer, title, subtitle, caller.requesterNotice(this, rpId))
            val signature = withContext(Dispatchers.Default) { signer.update(authData + clientDataHash); signer.sign() }
            val prf = options.prfFor(entry.idB64)?.let { secureElementPrf(credentialId, rpId, subtitle, caller.requesterNotice(this, rpId), it) }
            prfGiven = prf != null
            WebAuthn.assertionResponse(credentialId, clientData, authData, signature, entry.userId, prf)
        } else {
            val auth = withContext(Dispatchers.IO) { vault.authRequest() }
            // One approval covers the signature and the PRF outputs here, so it says when a key is released.
            val notices = listOfNotNull(
                caller.requesterNotice(this, rpId),
                getString(R.string.provider_prf_notice).takeIf { options.prfFor(entry.idB64) != null },
            ).joinToString(" ").ifEmpty { null }
            authorize(auth.cipher, title, subtitle, notices)
            withContext(Dispatchers.Default) {
                vault.unlock(auth).use { session ->
                    val secret = vault.secretOf(entry, session)
                    try {
                        val signature = PasskeyKeys.sign(entry.alg, secret.privateKey, authData + clientDataHash)
                        val prf = options.prfFor(entry.idB64)?.let { WebAuthn.prfOutputs(secret.prfKey, it) }
                        prfGiven = prf != null
                        WebAuthn.assertionResponse(credentialId, clientData, authData, signature, entry.userId, prf)
                    } finally {
                        secret.wipe()
                    }
                }
            }
        }
        withContext(Dispatchers.IO) { vault.markUsed(credentialId, prf = prfGiven) }
        val result = Intent()
        PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(json)))
        setResult(RESULT_OK, result)
        finish()
    }

    /**
     * The PRF outputs of a secure-element passkey, computed in the secure element. Its key takes
     * one authentication for each operation, as the signing key does, so each output gets a
     * prompt of its own after the one for the signature; the prompt says why.
     */
    private suspend fun secureElementPrf(
        credentialId: ByteArray, rpId: String, subtitle: String?, requesterNotice: String?, inputs: PrfInputs,
    ): PrfOutputs {
        val salts = listOfNotNull(inputs.first, inputs.second).map(WebAuthn::prfSalt)
        val outputs = ArrayList<ByteArray>()
        try {
            for ((i, salt) in salts.withIndex()) {
                val mac = withContext(Dispatchers.IO) { HardwareKeys.passkeyPrf(credentialId) }
                // Like the sign-in prompt, this one names who asked when it isn't the site itself.
                val why = listOfNotNull(
                    requesterNotice,
                    getString(R.string.provider_prf_explanation, rpId),
                    getString(R.string.provider_prf_key_of, i + 1, salts.size).takeIf { salts.size > 1 },
                ).joinToString(" ")
                authorize(mac, getString(R.string.provider_prf_title, rpId), subtitle, why)
                outputs += withContext(Dispatchers.Default) { mac.doFinal(salt) }
            }
        } catch (e: Throwable) {
            // Cancelled or failed part-way: nothing is returned, so an output already computed must not linger.
            outputs.forEach { it.fill(0) }
            throw e
        }
        return PrfOutputs(outputs[0], outputs.getOrNull(1))
    }

    // ---------------- Helpers ----------------

    /**
     * A dialog about where the new passkey is kept: the choice ([vaultAlgorithm] set; answers true
     * for the secure element) or, with [vaultAlgorithm] null, the notice that none was created.
     */
    private class StorageQuestion(
        val rpId: String, val vaultAlgorithm: PasskeyAlgorithm?, val secureElementAvailable: Boolean,
        val answer: CompletableDeferred<Boolean>,
    )

    /** The storage dialog on screen, if any. */
    private var storageQuestion by mutableStateOf<StorageQuestion?>(null)

    /**
     * Asks where to keep the new passkey; true means the secure element. Without
     * [secureElementAvailable] the only choices are the vault and cancelling. Cancelling cancels
     * the request.
     */
    private suspend fun askStorage(rpId: String, vaultAlgorithm: PasskeyAlgorithm, secureElementAvailable: Boolean): Boolean =
        showStorageDialog(StorageQuestion(rpId, vaultAlgorithm, secureElementAvailable, CompletableDeferred()))

    /** Tells the user that "Secure element only" stopped this registration; returns when dismissed. */
    private suspend fun tellStorageRefused(rpId: String) {
        showStorageDialog(StorageQuestion(rpId, null, false, CompletableDeferred()))
    }

    /** Explains that the phone hasn't released the keys since its last unlock; returns when closed. */
    private suspend fun tellKeysNotReleased() {
        val closed = CompletableDeferred<Unit>()
        setContent {
            OverOtherAppsTheme {
                NoticeDialog(getString(R.string.provider_keys_not_released_title), getString(R.string.provider_keys_not_released_text)) {
                    closed.complete(Unit)
                }
            }
        }
        closed.await()
    }

    /** The screen only gets content for these dialogs, so other requests stay as light as before. */
    private suspend fun showStorageDialog(question: StorageQuestion): Boolean {
        storageQuestion = question
        setContent {
            OverOtherAppsTheme {
                storageQuestion?.let { q ->
                    if (q.vaultAlgorithm == null) StorageRefusedDialog(q.rpId) { q.answer.complete(false) }
                    else StorageChoiceDialog(
                        rpId = q.rpId,
                        vaultAlgorithm = q.vaultAlgorithm,
                        secureElementAvailable = q.secureElementAvailable,
                        onChoose = { q.answer.complete(it) },
                        onCancel = { q.answer.completeExceptionally(AuthFailedException(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "Cancelled")) },
                    )
                }
            }
        }
        try {
            return question.answer.await()
        } finally {
            storageQuestion = null
        }
    }

    private fun notAllowedMessage(caller: Caller, rpId: String) =
        if (caller.isBrowser) "RP ID does not match origin, and $rpId does not list it as a related origin"
        else "${caller.packageName} is not linked to $rpId (Digital Asset Links), or the check could not be completed"

    private fun subtitleFor(user: String, caller: Caller): String =
        if (caller.isBrowser) user else getString(R.string.provider_subtitle_app, user, caller.packageName)

    private fun fail(e: Exception) {
        val result = Intent()
        val cancelled = e is AuthFailedException && e.cancelled
        when (intent.action) {
            ACTION_CREATE -> PendingIntentHandler.setCreateCredentialException(result, when {
                e is CreateFailure -> e.error
                cancelled -> CreateCredentialCancellationException(e.message)
                e is AuthFailedException -> CreatePublicKeyCredentialDomException(NotAllowedError(), e.message)
                else -> CreateCredentialUnknownException(e.message)
            })
            ACTION_GET -> PendingIntentHandler.setGetCredentialException(result, when {
                e is GetFailure -> e.error
                cancelled -> GetCredentialCancellationException(e.message)
                e is AuthFailedException -> GetPublicKeyCredentialDomException(NotAllowedError(), e.message)
                else -> GetCredentialUnknownException(e.message)
            })
        }
        setResult(RESULT_OK, result)
        finish()
    }

    companion object {
        private const val TAG = "ProviderActivity"
        const val ACTION_CREATE = "app.passkeychest.action.CREATE"
        const val ACTION_GET = "app.passkeychest.action.GET"
        const val ACTION_KEYS_NOT_RELEASED = "app.passkeychest.action.KEYS_NOT_RELEASED"
        const val EXTRA_CREDENTIAL_ID = "credential_id"
    }
}
