package app.passkeychest.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration

/**
 * Makes an activity use the language chosen for the app (Android's per-app language setting) or,
 * without one, the phone's. Android can restart a screen with the language it had before the
 * setting changed: when the setting changes while the app isn't running, the screen comes back
 * in its old language until the app is closed for good. Call from attachBaseContext, after super.
 */
internal fun Activity.followAppLanguage(base: Context) {
    val manager = base.getSystemService(LocaleManager::class.java) ?: return
    val wanted = manager.applicationLocales.takeUnless { it.isEmpty } ?: manager.systemLocales
    if (wanted.isEmpty || wanted == base.resources.configuration.locales) return
    applyOverrideConfiguration(Configuration().apply { setLocales(wanted) })
}
