package app.passkeychest.crypto

import android.content.Context
import androidx.core.content.edit

/** Where the private key of a new passkey is kept. Passkeys that already exist stay where they are. */
enum class StorageMode(internal val key: String, val label: String, val summary: String) {
    /** In the encrypted vault: any algorithm, included when the user exports a backup. */
    Vault("vault", "Encrypted vault", "Uses your algorithm priority. Included when you export a backup."),
    /** In the secure element itself: P-256 only, never exportable, so in no backup. */
    SecureElement("secure-element", "Secure element only", "P-256 keys that never leave this phone's secure element. Can't be exported."),
    Ask("ask", "Ask every time", "Choose when a passkey is created.");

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
    /** The user wants the secure element, but it only holds P-256 keys and the site doesn't accept those. */
    VaultBecauseNoP256;

    companion object {
        /** [requestedAlgorithms] are the COSE identifiers the site listed; none listed means ES256. */
        fun of(mode: StorageMode, requestedAlgorithms: List<Int>): StoragePlan {
            val p256 = requestedAlgorithms.isEmpty() || PasskeyAlgorithm.ES256.cose in requestedAlgorithms
            return when (mode) {
                StorageMode.Vault -> Vault
                StorageMode.SecureElement -> if (p256) SecureElement else VaultBecauseNoP256
                // Nothing to ask where only one answer is possible.
                StorageMode.Ask -> if (p256) Ask else Vault
            }
        }
    }
}
