package app.passkeychest.transfer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap

/** The app at the other end of a transfer, as Google Play Services named it. */
internal class OtherApp(
    val packageName: String,
    /** The name it gives itself, which any app can choose; the package name if it can't be found. */
    val name: String,
    val icon: Bitmap?,
    /** Whether it is one of the phone's passkey apps, turned on or not. */
    val isPasskeyApp: Boolean,
) {
    companion object {
        /** Extras of a request to export, and of the answer to one to import, named by Jetpack's credentials.providerevents library. */
        private const val EXTRA_PACKAGE = "androidx.credentials.providerevents.extra.CALLING_PACKAGE_NAME"
        private const val MAX_NAME = 40

        fun of(context: Context, intent: Intent?): OtherApp? {
            val packageName = intent?.getStringExtra(EXTRA_PACKAGE)?.takeIf { it.isNotBlank() } ?: return null
            val pm = context.packageManager
            val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
            val name = info?.let { pm.getApplicationLabel(it).toString().replace(Regex("\\s+"), " ").trim().take(MAX_NAME) }
            return OtherApp(
                packageName, name?.ifEmpty { null } ?: packageName,
                info?.let { runCatching { pm.getApplicationIcon(it).toBitmap(144, 144) }.getOrNull() },
                pm.queryIntentServices(Intent("android.service.credentials.CredentialProviderService").setPackage(packageName), 0).isNotEmpty(),
            )
        }
    }
}
