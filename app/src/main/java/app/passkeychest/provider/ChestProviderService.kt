package app.passkeychest.provider

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.util.Log
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import app.passkeychest.IdleExit
import app.passkeychest.R
import app.passkeychest.crypto.isKeysNotReleased
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.vault.Vault
import app.passkeychest.webauthn.WebAuthn
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Entry point the Android Credential Manager framework binds to (Android 14+, no Play Services
 * needed). The "begin" calls run without UI, so they only read metadata; all secret operations
 * happen in [ProviderActivity] after the user authenticates.
 */
class ChestProviderService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("Only passkeys are supported"))
            return
        }
        // On a phone this edition isn't for, it offers nothing.
        if (!HardwareKeys.suitsPhone(this)) {
            callback.onResult(BeginCreateCredentialResponse.Builder().build())
            return
        }
        val count = runCatching { Vault.get(this).passkeys().count { !it.hidden } }.getOrDefault(0)
        val entry = CreateEntry.Builder(getString(R.string.app_name), pendingIntent(ProviderActivity.ACTION_CREATE, null))
            // The passkey is encrypted under a key held in StrongBox; the passkey itself is not in
            // the secure element (it can be backed up), so don't claim it is "stored" there.
            .setDescription(
                getString(
                    if (HardwareKeys.isInsecureDebugMode()) R.string.provider_entry_debug
                    else R.string.provider_entry_secure_element,
                ),
            )
            .setPublicKeyCredentialCount(count)
            .build()
        callback.onResult(BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build())
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        // Off the main thread: native-app callers need a network check (Digital Asset Links).
        val job = scope.launch {
            val response = runCatching { listEntries(request) }
                .onFailure { Log.w(TAG, "Listing failed", it) }
                .getOrElse { BeginGetCredentialResponse.Builder().build() }
            if (isActive) callback.onResult(response)
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onCreate() {
        super.onCreate()
        IdleExit.acquire() // while Android keeps the service bound
    }

    override fun onDestroy() {
        scope.cancel()
        IdleExit.release()
        super.onDestroy()
    }

    private fun listEntries(request: BeginGetCredentialRequest): BeginGetCredentialResponse {
        if (!HardwareKeys.suitsPhone(this)) return BeginGetCredentialResponse.Builder().build()
        val entries = mutableListOf<CredentialEntry>()
        // Metadata is unreadable while the device is locked; then we simply offer nothing. If the phone
        // is unlocked but hasn't released the keys (see isKeysNotReleased), the sheet shows one entry
        // saying what helps, instead of silently showing no passkeys.
        val all = runCatching { Vault.get(this).passkeys() }.getOrElse {
            Log.w(TAG, "Vault unavailable", it)
            if (it.isKeysNotReleased()) return BeginGetCredentialResponse.Builder()
                .addAuthenticationAction(AuthenticationAction(getString(R.string.provider_keys_not_released_entry),
                    pendingIntent(ProviderActivity.ACTION_KEYS_NOT_RELEASED, null)))
                .build()
            emptyList()
        }
        // Site icons (only if the user turned them on), decoded lazily per listed site.
        val stored = runCatching { Vault.get(this).icons() }.getOrDefault(emptyMap())
        val icons = HashMap<String, Icon?>()
        fun iconOf(rpId: String) = icons.getOrPut(rpId) {
            stored[rpId]?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let(Icon::createWithBitmap)
        }
        // Same caller checks as the signing step, so a phishing page or app can't even make another
        // site's passkeys appear in the picker: browsers must be privileged and the RP ID must
        // match their origin; apps must be listed in the site's Digital Asset Links file.
        // Unknown callers get nothing.
        val caller = request.callingAppInfo?.let { info -> runCatching { PrivilegedApps.resolve(this, info) }.getOrNull() }
        for (option in request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()) {
            if (caller == null) break
            val opts = runCatching { WebAuthn.parseGet(option.requestJson) }.getOrNull() ?: continue
            val rpId = opts.rpId ?: WebAuthn.hostOf(caller.origin) ?: continue
            val matches = all.filter { p ->
                // Hidden: the site no longer accepts it (see Signal).
                p.rpId == rpId && !p.hidden && (opts.allowCredentials.isEmpty() || opts.allowCredentials.any { it.contentEquals(p.credentialId) })
            }
            // Vault first, caller check second: for native apps the check fetches the site's
            // assetlinks.json, and this runs with no user interaction. Checking only sites we
            // hold a matching passkey for keeps an app from making us contact a host it chooses.
            if (matches.isEmpty() || !caller.mayUse(rpId)) continue
            matches.forEach { p ->
                entries += PublicKeyCredentialEntry.Builder(
                    this, p.userName.ifEmpty { p.userDisplayName ?: rpId },
                    pendingIntent(ProviderActivity.ACTION_GET, p.idB64), option,
                )
                    .setDisplayName(p.label ?: p.userDisplayName)
                    .apply { iconOf(rpId)?.let { setIcon(it) } }
                    .apply { p.lastUsedAt?.let { setLastUsedTime(Instant.ofEpochMilli(it)) } }
                    .build()
            }
        }
        return BeginGetCredentialResponse.Builder().setCredentialEntries(entries).build()
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null) // no session state is kept
    }

    private fun pendingIntent(action: String, credentialId: String?): PendingIntent {
        val intent = Intent(this, ProviderActivity::class.java)
            .setAction(action)
            .setPackage(packageName)
            .apply { credentialId?.let { putExtra(ProviderActivity.EXTRA_CREDENTIAL_ID, it) } }
        // MUTABLE is required: the framework adds the request to the intent when the user picks it.
        return PendingIntent.getActivity(
            this, requestCodes.incrementAndGet(), intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private companion object {
        const val TAG = "ChestProvider"
        val requestCodes = AtomicInteger()
    }
}
