package app.passkeychest

import android.security.keystore.KeyProperties
import app.passkeychest.crypto.HardwareKeys
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which edition runs on which phone: each on one kind only, so a phone never has a choice of hardware. */
class EditionSuitsTest {
    @Test fun strongBoxEditionNeedsStrongBox() {
        assertTrue(HardwareKeys.editionSuits(KeyProperties.SECURITY_LEVEL_STRONGBOX, hasStrongBox = true))
        assertFalse(HardwareKeys.editionSuits(KeyProperties.SECURITY_LEVEL_STRONGBOX, hasStrongBox = false))
    }

    @Test fun teeEditionRefusesStrongBoxPhones() {
        assertTrue(HardwareKeys.editionSuits(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT, hasStrongBox = false))
        assertFalse(HardwareKeys.editionSuits(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT, hasStrongBox = true))
    }

    @Test fun noOtherLevelSuitsAnyPhone() {
        for (level in listOf(
            KeyProperties.SECURITY_LEVEL_SOFTWARE, KeyProperties.SECURITY_LEVEL_UNKNOWN, KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE,
        )) {
            assertFalse(HardwareKeys.editionSuits(level, hasStrongBox = true))
            assertFalse(HardwareKeys.editionSuits(level, hasStrongBox = false))
        }
    }
}
