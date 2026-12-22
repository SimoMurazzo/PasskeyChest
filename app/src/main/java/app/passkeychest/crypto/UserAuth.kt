package app.passkeychest.crypto

import android.app.Activity
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AuthFailedException(val code: Int, message: String) : Exception(message) {
    val cancelled: Boolean
        get() = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
            code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
}

/** Shows the biometric/PIN prompt without a key operation (used to unlock the app's UI). */
suspend fun Activity.confirmUser(title: String): Unit =
    suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        BiometricPrompt.Builder(this)
            .setTitle(title)
            .setAllowedAuthenticators(HardwareKeys.AUTHENTICATORS)
            .build()
            .authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = cont.resume(Unit)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (cont.isActive) cont.resumeWithException(AuthFailedException(errorCode, errString.toString()))
                }
            })
    }

/**
 * Shows the system prompt (Class 3 biometric, falling back to the device PIN/pattern/password)
 * and returns [cipher] once the Keystore has authorized it for exactly one operation.
 */
suspend fun Activity.authorize(cipher: Cipher, title: String, subtitle: String?, description: String? = null): Cipher =
    suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        BiometricPrompt.Builder(this)
            .setTitle(title)
            .apply { subtitle?.let(::setSubtitle) }
            .apply { description?.let(::setDescription) }
            .setAllowedAuthenticators(HardwareKeys.AUTHENTICATORS)
            .build()
            .authenticate(
                BiometricPrompt.CryptoObject(cipher),
                signal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val c = result.cryptoObject?.cipher
                        if (c != null) cont.resume(c)
                        else cont.resumeWithException(AuthFailedException(-1, "No crypto object"))
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (cont.isActive) cont.resumeWithException(AuthFailedException(errorCode, errString.toString()))
                    }
                },
            )
    }
