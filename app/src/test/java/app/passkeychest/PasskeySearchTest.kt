package app.passkeychest

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.ui.matchesSearch
import app.passkeychest.vault.PasskeyEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeySearchTest {
    private val p = PasskeyEntry(
        byteArrayOf(1), "github.com", "GitHub", byteArrayOf(1), "alice@example.org", "Alice Smith",
        PasskeyAlgorithm.ES256, 0, null, ByteArray(0), label = "Work",
    )

    @Test fun matchesAnyFieldIgnoringCase() {
        for (q in listOf("", "  ", "GITHUB", "hub.co", "alice@", "smith", "work")) assertTrue(q, matchesSearch(p, q))
        assertFalse(matchesSearch(p, "gitlab"))
    }

    @Test fun everyWordMustMatchSomewhere() {
        assertTrue(matchesSearch(p, "github alice"))
        assertFalse(matchesSearch(p, "github bob"))
    }
}
