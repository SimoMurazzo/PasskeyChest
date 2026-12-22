package app.passkeychest.crypto

/** Debug build only. The release source set has its own copy of this file with every flag off. */
internal object BuildFlags {
    /**
     * Lets debug builds run without StrongBox (emulators, test phones), using the ordinary
     * Keystore instead. Keys are then NOT in a secure element: never use real passkeys here.
     */
    const val ALLOW_NON_STRONGBOX = true
}
