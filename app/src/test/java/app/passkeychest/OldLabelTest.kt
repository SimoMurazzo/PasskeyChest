package app.passkeychest

import app.passkeychest.vault.Vault
import app.passkeychest.vault.oldLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class OldLabelTest {
    @Test fun appendsOldOnce() {
        assertEquals("alice (old)", oldLabel("alice"))
        assertEquals("alice (old)", oldLabel("alice (old)"))
        assertEquals("(old)", oldLabel(""))
    }

    @Test fun staysWithinTheLabelLimit() {
        val marked = oldLabel("x".repeat(Vault.MAX_LABEL))
        assertEquals(Vault.MAX_LABEL, marked.length)
        assertEquals("x".repeat(Vault.MAX_LABEL - 6) + " (old)", marked)
    }
}
