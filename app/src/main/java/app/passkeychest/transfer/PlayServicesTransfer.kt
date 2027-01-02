package app.passkeychest.transfer

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.net.toUri
import app.passkeychest.R
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.provider.SignalService
import app.passkeychest.util.cursor
import app.passkeychest.util.objectFields
import app.passkeychest.util.writeField
import app.passkeychest.util.writeObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A transfer that can't go on; [messageRes] says why. */
internal class TransferException(@param:StringRes val messageRes: Int, cause: Throwable? = null) : Exception(cause)

/**
 * Passing passkeys from one app to another on this phone. Google Play Services arranges it: it
 * lists the apps that can export and connects the two. Google's library for this is closed-source,
 * so the app talks to Play Services itself, as it does for signals (see SignalService). Where the
 * calls and their layout come from is in docs/ARCHITECTURE.md.
 */
internal object PlayServicesTransfer {
    private const val TAG = "ChestTransfer"
    private const val TIMEOUT_MS = 20_000L

    private const val SERVICE_ACTION = "com.google.android.gms.identitycredentials.service.START"
    private const val SERVICE_ID = 352
    private const val CLIENT_VERSION = 12_451_000
    private const val BROKER = "com.google.android.gms.common.internal.IGmsServiceBroker"
    private const val BROKER_CALLBACKS = "com.google.android.gms.common.internal.IGmsCallbacks"
    private const val SERVICE = "com.google.android.gms.identitycredentials.internal.IIdentityCredentialService"
    private const val SERVICE_CALLBACKS = "com.google.android.gms.identitycredentials.internal.IIdentityCredentialCallbacks"

    private const val GET_SERVICE = IBinder.FIRST_CALL_TRANSACTION + 45
    private const val IMPORT_CREDENTIALS = IBinder.FIRST_CALL_TRANSACTION + 3
    private const val REGISTER_EXPORT = IBinder.FIRST_CALL_TRANSACTION + 4

    private const val SUCCESS = 0
    /** Play Services is replacing the part that does this, for instance right after an update. */
    private const val API_UNAVAILABLE = 16

    private const val REGISTRY = "credential_transfer"
    private const val REQUEST = """{"credentialTypes":["passkey"],"knownExtensions":[]}"""

    /** The screen of Play Services where the user picks the app to import from, which then writes to [receiveAt]. */
    suspend fun importScreen(context: Context, receiveAt: Uri): PendingIntent = withService(context) { service ->
        val screen = call(context, service, IMPORT_CREDENTIALS, {
            writeField(1) { writeString(REQUEST) }
            writeField(2) { receiveAt.writeToParcel(this, 0) }
        }) { reply ->
            reply.cursor().objectFields()?.get(1)?.let { reply.setDataPosition(it); PendingIntent.CREATOR.createFromParcel(reply) }
        }
        screen?.takeIf { it.creatorPackage == Hybrid.PLAY_SERVICES } ?: throw IllegalStateException("No screen in the reply")
    }

    /** Has Play Services run [matcher] over [data] whenever an app asks to import, which decides whether this app is listed. */
    suspend fun registerExport(context: Context, matcher: ByteArray, data: ByteArray) {
        withService(context) { service ->
            call(context, service, REGISTER_EXPORT, {
                writeField(1) { writeByteArray(matcher) }
                writeField(2) { writeByteArray(data) }
                writeField(3) { writeString(REGISTRY) }
            }) { }
        }
    }

    private suspend fun <T> withService(context: Context, block: suspend (IBinder) -> T): T = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        try {
            if (!SignalService.hasPlayServices(app)) throw TransferException(R.string.transfer_unavailable)
            val done = withTimeoutOrNull(TIMEOUT_MS) {
                val broker = CompletableDeferred<IBinder>()
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder) { broker.complete(service) }
                    override fun onServiceDisconnected(name: ComponentName?) = Unit
                    override fun onNullBinding(name: ComponentName?) { broker.completeExceptionally(IllegalStateException("No binding")) }
                }
                try {
                    check(app.bindService(serviceIntent(app), connection, Context.BIND_AUTO_CREATE)) { "Can't bind" }
                    Result.success(block(openService(app, broker.await())))
                } finally {
                    runCatching { app.unbindService(connection) }
                }
            }
            (done ?: throw IllegalStateException("No answer")).getOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: TransferException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Play Services didn't do it", e)
            throw TransferException(R.string.transfer_unavailable, e)
        }
    }

    /** Play Services loads this service on demand and has to be asked where it is; binding by action finds nothing. */
    private fun serviceIntent(context: Context): Intent {
        val found = context.contentResolver.call(
            "content://com.google.android.gms.chimera".toUri(), "serviceIntentCall", null,
            Bundle().apply { putString("serviceActionBundleKey", SERVICE_ACTION) },
        )?.getParcelable("serviceResponseIntentKey", Intent::class.java)
        return checkNotNull(found?.takeIf { it.component?.packageName == Hybrid.PLAY_SERVICES }) { "Service not found" }
    }

    private suspend fun openService(context: Context, broker: IBinder): IBinder {
        val answer = CompletableDeferred<IBinder>()
        val callbacks = callbacks(context, BROKER_CALLBACKS) { data ->
            val status = data.readInt()
            val service = data.readStrongBinder()
            if (status == SUCCESS && service != null) answer.complete(service) else answer.completeExceptionally(failure(status))
        }
        transact(broker, GET_SERVICE, BROKER) {
            writeStrongBinder(callbacks)
            writeInt(1)
            writeObject {
                writeField(1) { writeInt(6) } // version of this object
                writeField(2) { writeInt(SERVICE_ID) }
                writeField(3) { writeInt(CLIENT_VERSION) }
                writeField(4) { writeString(context.packageName) }
                writeField(6) { writeInt(0) } // no scopes
                writeField(7) { writeBundle(Bundle()) }
                writeField(10) { writeInt(0) } // no required features
                writeField(11) { writeInt(0) }
                writeField(12) { writeInt(1) }
            }
        }
        return answer.await()
    }

    /** Calls the service and waits for its answer: a status object, then a result, which [read] starts at. */
    private suspend fun <T> call(context: Context, service: IBinder, code: Int, request: Parcel.() -> Unit, read: (Parcel) -> T): T {
        val answer = CompletableDeferred<T>()
        val callbacks = callbacks(context, SERVICE_CALLBACKS) { data ->
            try {
                check(data.readInt() != 0) { "No status" }
                val fields = checkNotNull(data.cursor().objectFields()) { "Unreadable status" }
                val end = data.dataPosition()
                val status = fields[1]?.let { data.setDataPosition(it); data.readInt() } ?: SUCCESS
                data.setDataPosition(end)
                if (status != SUCCESS) throw failure(status)
                data.readInt() // whether a result follows; reading it finds out as well
                answer.complete(read(data))
            } catch (e: Exception) {
                answer.completeExceptionally(e)
            }
        }
        transact(service, code, SERVICE) {
            writeStrongBinder(callbacks)
            writeInt(1)
            writeObject(request)
        }
        return answer.await()
    }

    private fun failure(status: Int): Exception =
        if (status == API_UNAVAILABLE) TransferException(R.string.transfer_try_again) else IllegalStateException("Status $status")

    private fun callbacks(context: Context, descriptor: String, receive: (Parcel) -> Unit) = object : Binder() {
        init { attachInterface(null, descriptor) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (!SignalService.isPlayServices(context, getCallingUid())) return false
            data.enforceInterface(descriptor)
            receive(data)
            reply?.writeNoException()
            return true
        }
    }

    private fun transact(target: IBinder, code: Int, descriptor: String, write: Parcel.() -> Unit) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(descriptor)
            data.write()
            check(target.transact(code, data, reply, 0)) { "Unknown call" }
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
