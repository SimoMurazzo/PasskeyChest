package app.passkeychest.provider

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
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
import app.passkeychest.crypto.AlgorithmPriority
import app.passkeychest.crypto.Aead
import app.passkeychest.crypto.AuthFailedException
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.crypto.authorize
import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeySecret
import app.passkeychest.vault.Vault
import app.passkeychest.webauthn.WebAuthn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible activity the Credential Manager launches when the user picks this app. It verifies
 * the caller, asks for biometric/PIN (bound to the StrongBox key), performs the WebAuthn
 * operation and hands the JSON result back to the system.
 */
class ProviderActivity : ComponentActivity() {

    private class CreateFailure(val error: CreateCredentialException) : Exception(error.message)
    private class GetFailure(val error: GetCredentialException) : Exception(error.message)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IdleExit.acquire() // until onDestroy: the process must outlive the request, not the result
        if (HardwareKeys.readiness(this) != HardwareKeys.Readiness.Ready) {
            fail(IllegalStateException("StrongBox and a secure lock screen are required"))
            return
        }
        lifecycleScope.launch {
            try {
                when (intent.action) {
                    ACTION_CREATE -> create()
                    ACTION_GET -> get()
                    else -> finish()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Request failed", e)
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
        val stored = withContext(Dispatchers.IO) { vault.passkeys() }
        if (stored.any { p -> p.rpId == rpId && options.excludeCredentials.any { it.contentEquals(p.credentialId) } }) {
            throw CreateFailure(CreatePublicKeyCredentialDomException(InvalidStateError(), "A passkey for this account already exists here"))
        }
        // The site didn't exclude it, so a second passkey for this account is created. Say so
        // before the user approves; the existing one is kept (see Vault.add).
        val hasExisting = stored.any { it.rpId == rpId && it.userId.contentEquals(options.userId) }

        val auth = withContext(Dispatchers.IO) { vault.authRequest() }
        authorize(
            auth.cipher, "Create passkey for $rpId", subtitleFor(options.userName, caller),
            description = listOfNotNull(
                caller.requesterNotice(rpId),
                "This account already has a passkey here. It will be kept and marked \"(old)\".".takeIf { hasExisting },
            ).joinToString(" ").ifEmpty { null },
        )

        val json = withContext(Dispatchers.Default) {
            vault.unlock(auth).use { session ->
                val key = PasskeyKeys.generate(alg)
                val secret = PasskeySecret(key.privateKey, Aead.randomBytes(32))
                try {
                    // 16 random bytes, the length Google Password Manager and Bitwarden use.
                    val credentialId = Aead.randomBytes(16)
                    vault.add(session, secret, credentialId, rpId, options.rpName, options.userId,
                        options.userName, options.userDisplayName, alg)
                    // Optional (off by default): the site icon, fetched after the response is sent.
                    SiteIcons.fetchInBackground(this@ProviderActivity, rpId)
                    val clientData = WebAuthn.clientDataJson("webauthn.create", options.challenge, caller.origin,
                        caller.packageName.takeUnless { caller.isBrowser })
                    WebAuthn.registrationResponse(
                        options, credentialId, clientData,
                        WebAuthn.registrationAuthData(rpId, credentialId, key.coseKey, backupEligible = true),
                        key.spki, alg, secret.prfKey,
                    )
                } finally {
                    secret.wipe()
                }
            }
        }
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
        if (entry == null || entry.rpId != rpId ||
            (options.allowCredentials.isNotEmpty() && options.allowCredentials.none { it.contentEquals(credentialId) })
        ) {
            throw GetFailure(GetPublicKeyCredentialDomException(NotAllowedError(), "Passkey not valid for this site"))
        }

        // Built and checked before the prompt, so a malformed request never reaches the vault.
        val clientData = WebAuthn.clientDataJson("webauthn.get", options.challenge, caller.origin,
            caller.packageName.takeUnless { caller.isBrowser })
        val clientDataHash = runCatching { caller.clientDataHash(option.clientDataHash, clientData) }
            .getOrElse { throw GetFailure(GetPublicKeyCredentialDomException(SecurityError(), it.message)) }

        val auth = withContext(Dispatchers.IO) { vault.authRequest() }
        authorize(auth.cipher, "Sign in to $rpId", subtitleFor(entry.userName, caller), caller.requesterNotice(rpId))

        val json = withContext(Dispatchers.Default) {
            vault.unlock(auth).use { session ->
                val secret = vault.secretOf(entry, session)
                try {
                    val authData = WebAuthn.assertionAuthData(rpId, entry.backupEligible)
                    val signature = PasskeyKeys.sign(entry.alg, secret.privateKey, authData + clientDataHash)
                    WebAuthn.assertionResponse(
                        credentialId, clientData, authData, signature, entry.userId,
                        options.prfFor(entry.idB64), secret.prfKey,
                    )
                } finally {
                    secret.wipe()
                }
            }
        }
        withContext(Dispatchers.IO) { vault.markUsed(credentialId) }
        val result = Intent()
        PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(json)))
        setResult(RESULT_OK, result)
        finish()
    }

    // ---------------- Helpers ----------------

    private fun notAllowedMessage(caller: Caller, rpId: String) =
        if (caller.isBrowser) "RP ID does not match origin, and $rpId does not list it as a related origin"
        else "${caller.packageName} is not linked to $rpId (Digital Asset Links), or the check could not be completed"

    private fun subtitleFor(user: String, caller: Caller): String =
        if (caller.isBrowser) user else "$user · requested by app ${caller.packageName}"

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
        const val EXTRA_CREDENTIAL_ID = "credential_id"
    }
}
