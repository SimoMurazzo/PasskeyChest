package app.passkeychest.ui

import android.content.Context
import androidx.core.content.edit

/**
 * The card on the passkey list that warns not to remove the screen lock, which destroys the
 * vault's keys (see SECURITY.md, Operational risks). Shown once the vault has been opened, until
 * the user dismisses it.
 */
object LockWarning {
    private const val FILE = "ui"
    private const val KEY = "lock_warning_dismissed_v1"

    fun dismissed(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun dismiss(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY, true) }
}
