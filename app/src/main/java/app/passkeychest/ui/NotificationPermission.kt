package app.passkeychest.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import app.passkeychest.hybrid.Hybrid

/**
 * The notification permission, for updates from sites (see SignalNotifications). Explained and
 * asked for once, after the vault is unlocked; after that, only from Settings → Updates from sites.
 */
object NotificationPermission {
    private const val FILE = "ui"
    private const val KEY = "notifications_asked_v1"

    /** Not yet asked, not granted, and updates can arrive at all: without Play Services none do. */
    fun shouldAsk(context: Context): Boolean =
        !context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false) &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            Hybrid.playServicesInstalled(context)

    fun markAsked(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY, true) }
}
