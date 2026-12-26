package app.passkeychest

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.Vault
import app.passkeychest.vault.markOlder
import app.passkeychest.vault.oldLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class OldLabelTest {
    @Test fun appendsOldOnce() {
        assertEquals("alice (old)", oldLabel("alice"))
        assertEquals("alice (old)", oldLabel("alice (old)"))
        assertEquals("(old)", oldLabel(""))
    }

    /** The mark is written in the app's language; a name marked in another one isn't marked again. */
    @Test fun marksInTheAppsLanguageAndOnlyOnce() {
        assertEquals("alice (vecchia)", oldLabel("alice", "vecchia"))
        assertEquals("alice (old)", oldLabel("alice (old)", "vecchia"))
        assertEquals("alice (vecchia)", oldLabel("alice (vecchia)", "old"))
        assertEquals(Vault.MAX_LABEL, oldLabel("x".repeat(Vault.MAX_LABEL), "vecchia").length)
    }

    @Test fun staysWithinTheLabelLimit() {
        val marked = oldLabel("x".repeat(Vault.MAX_LABEL))
        assertEquals(Vault.MAX_LABEL, marked.length)
        assertEquals("x".repeat(Vault.MAX_LABEL - 6) + " (old)", marked)
    }

    private fun entry(id: Int, rpId: String, user: Int, createdAt: Long, label: String? = null) = PasskeyEntry(
        byteArrayOf(id.toByte()), rpId, null, byteArrayOf(user.toByte()), "alice", null,
        PasskeyAlgorithm.ES256, createdAt, null, ByteArray(0), label,
    )

    private fun names(list: List<PasskeyEntry>) = list.map { it.label ?: it.accountName }

    @Test fun marksEveryPasskeyOfTheAccountButTheNewest() {
        val list = listOf(
            entry(1, "a.example", 1, createdAt = 100),
            entry(2, "a.example", 1, createdAt = 300),
            entry(3, "a.example", 1, createdAt = 200, label = "work (old)"),
            entry(4, "a.example", 2, createdAt = 50),  // another account on the same site
            entry(5, "b.example", 1, createdAt = 50),  // same user handle on another site
        )
        val out = markOlder(list, "a.example", byteArrayOf(1))
        assertEquals(listOf("alice (old)", "alice", "work (old)", "alice", "alice"), names(out))
        // Nothing is removed or reordered.
        assertEquals(list.map { it.idB64 }, out.map { it.idB64 })
    }

    @Test fun olderImportedPasskeyIsMarkedNotTheDeviceOne() {
        val device = entry(1, "a.example", 1, createdAt = 300)
        val imported = entry(2, "a.example", 1, createdAt = 100)
        assertEquals(listOf("alice", "alice (old)"), names(markOlder(listOf(device, imported), "a.example", byteArrayOf(1))))
    }

    @Test fun newerImportedPasskeyMakesTheDeviceOneOld() {
        val device = entry(1, "a.example", 1, createdAt = 100)
        val imported = entry(2, "a.example", 1, createdAt = 300)
        assertEquals(listOf("alice (old)", "alice"), names(markOlder(listOf(device, imported), "a.example", byteArrayOf(1))))
    }

    @Test fun accountWithoutPasskeysIsLeftAlone() {
        val list = listOf(entry(1, "a.example", 1, createdAt = 100))
        assertEquals(listOf("alice"), names(markOlder(list, "b.example", byteArrayOf(1))))
    }
}
