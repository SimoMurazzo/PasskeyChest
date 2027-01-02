package app.passkeychest.transfer

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import app.passkeychest.R
import app.passkeychest.crypto.Aead
import app.passkeychest.util.B64
import java.io.ByteArrayOutputStream

/**
 * Whether other apps may ask for an export. When allowed, [ExportActivity] is enabled and Google
 * Play Services lists PasskeyChest among the apps to import from. Play Services is told the app's
 * name and icon, and nothing about the passkeys.
 */
internal object ExportOffer {
    private const val TAG = "ChestTransfer"
    private const val FILE = "transfer"
    /** What Play Services hands back when it starts [ExportActivity]; no other app knows it. */
    private const val KEY_ID = "id"
    private const val KEY_VERSION = "version"
    private const val KEY_AT = "at"
    /** Play Services may forget the registration, for instance when its data is cleared. */
    private const val RENEW_MS = 24 * 60 * 60 * 1000L
    private const val ICON_PX = 72

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun screen(context: Context) = ComponentName(context, ExportActivity::class.java)
    private fun version(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    fun allowed(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(screen(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun isOurId(context: Context, id: String?): Boolean = id != null && id == prefs(context).getString(KEY_ID, null)

    private fun enable(context: Context, on: Boolean) = context.packageManager.setComponentEnabledSetting(
        screen(context),
        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
        PackageManager.DONT_KILL_APP,
    )

    /** Stays off if Play Services doesn't accept it. */
    suspend fun allow(context: Context) {
        register(context)
        enable(context, true)
    }

    /** Off at once. Play Services may go on listing the app if it can't be told, but has nothing to open. */
    suspend fun disallow(context: Context) {
        enable(context, false)
        prefs(context).edit { remove(KEY_ID) }
        try {
            clear(context)
        } catch (e: TransferException) {
            Log.w(TAG, "Not unregistered, renew() tries again", e)
        }
    }

    private suspend fun clear(context: Context) {
        // Without data the matcher lists nothing.
        PlayServicesTransfer.registerExport(context, matcher(context), ByteArray(0))
        prefs(context).edit { clear() }
    }

    /** Repeats the registration after an update of the app and once a day, and an unregistration that failed. */
    suspend fun renew(context: Context) {
        val p = prefs(context)
        if (!p.contains(KEY_AT)) return
        try {
            if (!allowed(context)) clear(context)
            else if (p.getLong(KEY_VERSION, 0) != version(context) || System.currentTimeMillis() - p.getLong(KEY_AT, 0) !in 0..RENEW_MS) register(context)
        } catch (e: TransferException) {
            Log.w(TAG, "Registration not renewed", e)
        }
    }

    private suspend fun register(context: Context) {
        val id = prefs(context).getString(KEY_ID, null) ?: B64.encode(Aead.randomBytes(24))
        val icon = ByteArrayOutputStream().also {
            context.packageManager.getApplicationIcon(context.packageName).toBitmap(ICON_PX, ICON_PX).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        // The layout matcher.c reads.
        PlayServicesTransfer.registerExport(context, matcher(context), "$id\u0000${context.getString(R.string.app_name)}\u0000".toByteArray() + icon)
        prefs(context).edit { putString(KEY_ID, id).putLong(KEY_VERSION, version(context)).putLong(KEY_AT, System.currentTimeMillis()) }
    }

    /** Compiled from matcher/matcher.c. */
    private fun matcher(context: Context): ByteArray = context.resources.openRawResource(R.raw.transfer_matcher).use { it.readBytes() }
}
