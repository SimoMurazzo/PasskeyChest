package app.passkeychest.ui

import android.app.Activity
import app.passkeychest.crypto.authorize
import app.passkeychest.vault.SecretSession
import app.passkeychest.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs [block] with the secret data key after a biometric/PIN prompt. */
internal suspend fun <T> Activity.withSecrets(title: String, subtitle: String?, description: String? = null, block: (Vault, SecretSession) -> T): T {
    val vault = Vault.get(this)
    val auth = withContext(Dispatchers.IO) { vault.authRequest() }
    authorize(auth.cipher, title, subtitle, description)
    return withContext(Dispatchers.Default) { vault.unlock(auth).use { block(vault, it) } }
}
