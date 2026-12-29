package app.passkeychest

import android.security.keystore.KeyProperties
import app.passkeychest.crypto.Edition
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fails the build if this edition's constant is ever changed: the StrongBox edition accepts StrongBox keys only. */
class EditionTest {
    @Test fun keyLevel() = assertEquals(KeyProperties.SECURITY_LEVEL_STRONGBOX, Edition.KEY_LEVEL)
}
