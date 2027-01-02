package app.passkeychest.transfer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import app.passkeychest.R
import app.passkeychest.backup.BackupCodec
import app.passkeychest.crypto.Aead
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.util.B64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileNotFoundException
import kotlin.concurrent.thread

/**
 * The one import from another app that may be under way: where the other app writes, and what it
 * has written. The data goes through a pipe into memory and never into a file.
 */
internal object IncomingTransfer {
    /** The other app says it is done before its last bytes may have been read here. */
    private const val FINISH_MS = 10_000L

    private class Waiting(val address: Uri) {
        val data = CompletableDeferred<ByteArray>()
        var taken = false
    }
    @Volatile private var waiting: Waiting? = null

    /** Whether the user is in Play Services' or the other app's screens for an import, which must not lock this app. */
    val underWay: Boolean get() = waiting != null

    /** A new address, which only Play Services may write to, and give to the app the user picks. */
    fun begin(context: Context): Uri {
        cancel(context)
        val address = "content://${context.packageName}.transfer/${B64.encode(Aead.randomBytes(24))}".toUri()
        context.grantUriPermission(Hybrid.PLAY_SERVICES, address, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        waiting = Waiting(address)
        return address
    }

    /** What was written, for the caller to wipe. Ends the import. */
    suspend fun finish(context: Context): ByteArray {
        val w = waiting ?: throw TransferException(R.string.transfer_nothing_received)
        try {
            return withTimeoutOrNull(FINISH_MS) { w.data.await() }?.also { w.taken = true } ?: throw TransferException(R.string.transfer_nothing_received)
        } finally {
            cancel(context)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun cancel(context: Context) {
        val w = waiting ?: return
        waiting = null
        // Received but never taken: the user gave up in between.
        if (!w.taken && w.data.isCompleted) runCatching { w.data.getCompleted().fill(0) }
        context.revokeUriPermission(w.address, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    /** The writing end of a pipe, if [address] is the one waited for and nothing has arrived there yet. */
    fun open(address: Uri): ParcelFileDescriptor {
        val w = waiting?.takeIf { it.address == address && !it.data.isCompleted } ?: throw FileNotFoundException()
        val (read, write) = ParcelFileDescriptor.createPipe()
        thread(name = "incoming-transfer") {
            WipeableBuffer(64 * 1024).use { buffer ->
                val fits = runCatching { ParcelFileDescriptor.AutoCloseInputStream(read).use { buffer.readFrom(it, BackupCodec.MAX_FILE_BYTES) } }
                when {
                    fits.getOrDefault(true).not() -> w.data.completeExceptionally(TransferException(R.string.transfer_too_large))
                    // Opened and closed without writing, as an app may do to try the address.
                    fits.isFailure || buffer.size == 0 || waiting !== w -> Unit
                    else -> buffer.toByteArray().let { if (!w.data.complete(it)) it.fill(0) }
                }
            }
        }
        return write
    }
}

/** Lets the app that the user picked write its passkeys (see [IncomingTransfer]); nothing can be read from it. */
class IncomingProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if ('r' in mode) throw SecurityException("Write only")
        return IncomingTransfer.open(uri)
    }
    /** Not a formality: other apps' export screens are found by this type. */
    override fun getType(uri: Uri) = "application/octet-stream"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
