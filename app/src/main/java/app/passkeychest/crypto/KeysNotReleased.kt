package app.passkeychest.crypto

import android.security.KeyStoreException
import android.security.keystore.UserNotAuthenticatedException
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * Keystore refuses the app's keys as if the phone were locked, although it is unlocked. Some
 * phones don't release keys bound to the unlocked state after a fingerprint unlock; they stay
 * refused until the phone is unlocked with its PIN, pattern or password. Nothing is lost, so the
 * app explains this instead of treating it as a broken vault.
 */
fun Throwable.isKeysNotReleased(): Boolean = generateSequence(this) { it.cause }.any { e ->
    e is UserNotAuthenticatedException ||
        (e is KeyStoreException && e.numericErrorCode == KeyStoreException.ERROR_USER_AUTHENTICATION_REQUIRED) ||
        // By name only for errors raised by the key system itself. Other exceptions can carry text
        // chosen by a website or app (a site name, a package name), which must not trigger this.
        ((e is GeneralSecurityException || e is ProviderException) && e.message?.contains("KEY_USER_NOT_AUTHENTICATED") == true)
}
