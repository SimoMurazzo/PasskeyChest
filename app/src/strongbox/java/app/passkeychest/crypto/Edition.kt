package app.passkeychest.crypto

import android.security.keystore.KeyProperties

/** The StrongBox edition (app.passkeychest). Do not change; the TEE edition has its own copy of this file. */
internal object Edition {
    /** Where every key must be: StrongBox, on a phone that has it. */
    const val KEY_LEVEL = KeyProperties.SECURITY_LEVEL_STRONGBOX
}
