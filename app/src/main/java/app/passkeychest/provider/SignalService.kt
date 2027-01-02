package app.passkeychest.provider

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import androidx.credentials.provider.CallingAppInfo
import app.passkeychest.IdleExit
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.Signal
import app.passkeychest.vault.SignalSender
import app.passkeychest.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Receives WebAuthn signals: a site saying which passkeys it still accepts, or that an account was
 * renamed. Android has no callback for them; Google Play Services binds to this service, named in
 * res/xml/provider.xml, and passes them on. The service speaks that interface itself, so the app
 * needs no Play Services library. Any app can bind, so a call is refused unless Play Services made
 * it, and the browser or app that sent the signal then passes the same checks as for a sign-in.
 *
 * Nothing is reported back to the sender: a site must not learn from the answer whether a passkey is here.
 */
open class SignalService : Service() {

    // Being bound doesn't keep the process (see IdleExit): any app can bind. Only a signal being applied does.
    override fun onBind(intent: Intent?): IBinder = receiver

    private val receiver = object : Binder() {
        init { attachInterface(null, DESCRIPTOR) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            // Liveness and interface queries, which carry nothing.
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (!isPlayServices(this@SignalService, getCallingUid())) return false
            data.enforceInterface(DESCRIPTOR)
            // Recognised by its contents, not by the call's number, which isn't documented. Other
            // requests that come this way (creating a passkey without asking) are ignored.
            runCatching { receive(data) }.onFailure { Log.w(TAG, "Unreadable request", it) }
            reply?.writeNoException()
            return true
        }
    }

    private fun receive(data: Parcel) {
        val request = data.readSignal() ?: return
        val signal = Signal.parse(request.type, request.data.getCharSequence(EXTRA_JSON)?.toString() ?: return) ?: return
        val sender = request.data.getBundle(EXTRA_CALLER)?.let(::callingApp) ?: return
        val app = applicationContext
        // Play Services may unbind before this is done, so it doesn't depend on the service.
        IdleExit.keepingProcess { scope.launch { runCatching { handle(app, signal, sender) }.onFailure { Log.w(TAG, "Signal dropped", it) } } }
    }

    internal companion object {
        private const val TAG = "ChestSignals"
        private const val DESCRIPTOR = "com.google.android.gms.identitycredentials.provider.ICredentialProviderService"

        // Names used by Jetpack's credentials and credentials.providerevents libraries.
        private const val EXTRA_JSON = "androidx.credentials.signal_request_json_key"
        private const val EXTRA_CALLER = "androidx.credentials.providerevents.extra.CALLING_APP_INFO"
        private const val EXTRA_CALLER_PACKAGE = "androidx.credentials.provider.extra.CREDENTIAL_REQUEST_PACKAGE_NAME"
        private const val EXTRA_CALLER_SIGNING = "androidx.credentials.provider.extra.CREDENTIAL_REQUEST_SIGNING_INFO"
        private const val EXTRA_CALLER_ORIGIN = "androidx.credentials.provider.extra.CREDENTIAL_REQUEST_ORIGIN"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /**
         * Blocking. Fails, and the signal is lost, while the phone is locked or hasn't released the
         * vault's keys; sites are expected to repeat their signals.
         */
        private fun handle(context: Context, signal: Signal, sender: CallingAppInfo) {
            if (!HardwareKeys.suitsPhone(context)) return
            val vault = Vault.get(context)
            var caller: Caller? = null
            if (!mayApply(vault.passkeys(), signal) { PrivilegedApps.resolve(context, sender).also { caller = it }.mayUse(signal.rpId) }) return
            val from = caller?.let { SignalSender(it.packageName, it.origin.takeIf { _ -> it.isBrowser }) } ?: return
            SignalNotifications.post(context, vault.applySignal(signal, from))
        }

        /** Whether [uid] is the real Google Play Services: its package, signed with one of Google's certificates. */
        fun isPlayServices(context: Context, uid: Int): Boolean {
            val pm = context.packageManager
            return isPlayServices(pm.getPackagesForUid(uid), certificatesOf(PrivilegedApps.allowlist(context), Hybrid.PLAY_SERVICES)) {
                pm.hasSigningCertificate(Hybrid.PLAY_SERVICES, it, PackageManager.CERT_INPUT_SHA256)
            }
        }

        /** Whether the real Google Play Services is installed; the app talks to nothing else under that name. */
        fun hasPlayServices(context: Context): Boolean =
            runCatching { isPlayServices(context, context.packageManager.getPackageUid(Hybrid.PLAY_SERVICES, 0)) }.getOrDefault(false)

        /** The browser or app that sent the signal, as Play Services identified it. */
        @SuppressLint("VisibleForTests") // public, and the only way to build one from its parts
        private fun callingApp(info: Bundle): CallingAppInfo? = CallingAppInfo(
            info.getString(EXTRA_CALLER_PACKAGE) ?: return null,
            info.getParcelable(EXTRA_CALLER_SIGNING, SigningInfo::class.java) ?: return null,
            info.getString(EXTRA_CALLER_ORIGIN),
        )
    }
}

/**
 * Whether a signal is applied: only if it is about a passkey kept here and its sender may use the
 * site's passkeys, asked in that order, so that [senderMayUse] (which may contact the site) isn't
 * run for a site or account chosen freely by the sender.
 */
internal fun mayApply(passkeys: List<PasskeyEntry>, signal: Signal, senderMayUse: () -> Boolean): Boolean =
    passkeys.any(signal::concerns) && senderMayUse()

/**
 * Whether a caller is Play Services: [packagesOfUid], the packages of its user ID, include it, and
 * that package is [signedWith] one of Google's [certificates]. With no certificate known, nobody is.
 */
internal fun isPlayServices(packagesOfUid: Array<String>?, certificates: List<ByteArray>, signedWith: (ByteArray) -> Boolean): Boolean =
    packagesOfUid?.contains(Hybrid.PLAY_SERVICES) == true && certificates.any(signedWith)

/** The SHA-256 fingerprints of the release certificates that the privileged-apps [allowlist] gives for [packageName]. */
internal fun certificatesOf(allowlist: String, packageName: String): List<ByteArray> {
    val apps = JSONObject(allowlist).getJSONArray("apps")
    return (0 until apps.length()).map { apps.getJSONObject(it).getJSONObject("info") }
        .filter { it.getString("package_name") == packageName }
        .flatMap { info -> info.getJSONArray("signatures").let { s -> (0 until s.length()).map(s::getJSONObject) } }
        .filter { it.optString("build") == "release" }
        .map { it.getString("cert_fingerprint_sha256").split(":").map { b -> b.toInt(16).toByte() }.toByteArray() }
}
