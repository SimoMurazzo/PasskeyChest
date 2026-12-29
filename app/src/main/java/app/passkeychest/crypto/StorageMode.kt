package app.passkeychest.crypto

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import app.passkeychest.R

/** Where the private key of a new passkey is kept. Passkeys that already exist stay where they are. */
enum class StorageMode(internal val key: String, @StringRes val labelRes: Int, @StringRes val summaryRes: Int) {
    /** In the encrypted vault: any algorithm, included when the user exports a backup. */
    Vault("vault", R.string.settings_storage_vault, R.string.settings_storage_vault_summary),
    /**
     * In the secure element itself: P-256 only, never exportable, so in no backup. Strict: a site
     * that doesn't accept P-256 gets no passkey.
     */
    SecureElement("secure-element", R.string.settings_storage_secure_element, R.string.settings_storage_secure_element_summary),
    Ask("ask", R.string.settings_storage_ask, R.string.settings_storage_ask_summary);

    /** The label in the current locale; outside composition use `context.getString(labelRes)`. */
    val label: String @Composable get() = stringResource(labelRes)
    val summary: String @Composable get() = stringResource(summaryRes)

    companion object {
        private const val FILE = "storage"
        private const val KEY = "mode"

        /** Not secret, so it lives in plain preferences, readable by the provider without unlocking the vault. */
        fun load(context: Context): StorageMode =
            parse(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

        fun save(context: Context, mode: StorageMode) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(KEY, mode.key) }

        internal fun parse(stored: String?): StorageMode = entries.firstOrNull { it.key == stored } ?: Vault
    }
}

/** What one registration does about storage, from the user's [StorageMode] and what the site accepts. */
enum class StoragePlan {
    Vault,
    SecureElement,
    /** Both are possible: the user chooses now. */
    Ask,
    /** The user is asked, but the site doesn't accept P-256: the vault or nothing, still the user's choice. */
    AskVaultOnly,
    /** The user allows only the secure element and the site doesn't accept P-256: no passkey is created. */
    Refuse;

    companion object {
        /** [requestedAlgorithms] are the COSE identifiers the site listed; none listed means ES256 or RS256. */
        fun of(mode: StorageMode, requestedAlgorithms: List<Int>): StoragePlan {
            val p256 = requestedAlgorithms.isEmpty() || PasskeyAlgorithm.ES256.cose in requestedAlgorithms
            return when (mode) {
                StorageMode.Vault -> Vault
                StorageMode.SecureElement -> if (p256) SecureElement else Refuse
                StorageMode.Ask -> if (p256) Ask else AskVaultOnly
            }
        }
    }
}
