package app.passkeychest.crypto

import android.security.keystore.KeyProperties

/** The TEE edition (app.passkeychest.tee). The StrongBox edition has its own copy of this file. */
internal object Edition {
    /** Where every key must be: the TEE (the processor's trusted environment), on a phone without StrongBox. */
    const val KEY_LEVEL = KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
}
