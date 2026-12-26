package app.passkeychest.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import app.passkeychest.R
import app.passkeychest.vault.PasskeyEntry

/**
 * How the passkey list is ordered. Each key has a natural direction (A to Z, newest first, most
 * recently used first); choosing the key that is already selected reverses it. Kept in the UI
 * preferences, so it survives restarts.
 */
internal enum class SortKey(
    val pref: String,
    @StringRes val labelRes: Int,
    @StringRes val naturalLabelRes: Int,
    @StringRes val reversedLabelRes: Int,
) {
    Name("name", R.string.settings_sort_name, R.string.settings_sort_name_natural, R.string.settings_sort_name_reversed),
    Created("created", R.string.settings_sort_created, R.string.settings_sort_created_natural, R.string.settings_sort_created_reversed),
    LastUsed("used", R.string.settings_sort_last_used, R.string.settings_sort_last_used_natural, R.string.settings_sort_last_used_reversed),
    ;

    /** The label in the current locale. */
    val label: String @Composable get() = stringResource(labelRes)
    val naturalLabel: String @Composable get() = stringResource(naturalLabelRes)
    val reversedLabel: String @Composable get() = stringResource(reversedLabelRes)
}

internal object SortOrder {
    private const val FILE = "ui"
    private const val KEY = "sort_key"
    private const val REVERSED = "sort_reversed"

    var key by mutableStateOf(SortKey.Name)
        private set
    /** True when the key's natural direction is reversed (Z to A, oldest first, least recent first). */
    var reversed by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        key = SortKey.entries.firstOrNull { it.pref == prefs.getString(KEY, null) } ?: SortKey.Name
        reversed = prefs.getBoolean(REVERSED, false)
    }

    /** Selects [k] in its natural direction, or reverses the direction if [k] is already selected. */
    fun choose(context: Context, k: SortKey) {
        reversed = if (k == key) !reversed else false
        key = k
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(KEY, k.pref); putBoolean(REVERSED, reversed) }
    }

    /**
     * [passkeys] in the chosen order. Name sorts by site, then account, as the list always has.
     * A passkey that was never used counts as last used when it was created. Ties keep site order.
     */
    fun apply(passkeys: List<PasskeyEntry>, key: SortKey, reversed: Boolean): List<PasskeyEntry> {
        val byName = compareBy<PasskeyEntry>({ it.rpId.lowercase() }, { (it.label ?: it.accountName).lowercase() })
        val natural: Comparator<PasskeyEntry> = when (key) {
            SortKey.Name -> byName
            SortKey.Created -> compareByDescending<PasskeyEntry> { it.createdAt }.then(byName)
            SortKey.LastUsed -> compareByDescending<PasskeyEntry> { it.lastUsedAt ?: it.createdAt }.then(byName)
        }
        return passkeys.sortedWith(if (reversed) natural.reversed() else natural)
    }
}
