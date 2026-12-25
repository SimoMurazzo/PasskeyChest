package app.passkeychest

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.ui.SortKey
import app.passkeychest.ui.SortOrder
import app.passkeychest.vault.PasskeyEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SortOrderTest {
    private fun entry(rp: String, created: Long, used: Long?) = PasskeyEntry(
        byteArrayOf(rp.hashCode().toByte()), rp, null, byteArrayOf(1), "alice", null,
        PasskeyAlgorithm.ES256, created, used, ByteArray(0),
    )
    private val a = entry("a.example", created = 100, used = null) // never used: counts as used at 100
    private val b = entry("b.example", created = 300, used = 400)
    private val c = entry("c.example", created = 200, used = 250)
    private val all = listOf(c, a, b)
    private fun order(k: SortKey, rev: Boolean) = SortOrder.apply(all, k, rev).map { it.rpId.first() }

    @Test fun eachKeyHasItsNaturalDirectionAndReverses() {
        assertEquals(listOf('a', 'b', 'c'), order(SortKey.Name, false))
        assertEquals(listOf('c', 'b', 'a'), order(SortKey.Name, true))
        assertEquals(listOf('b', 'c', 'a'), order(SortKey.Created, false))  // newest first
        assertEquals(listOf('a', 'c', 'b'), order(SortKey.Created, true))
        assertEquals(listOf('b', 'c', 'a'), order(SortKey.LastUsed, false)) // most recent first
        assertEquals(listOf('a', 'c', 'b'), order(SortKey.LastUsed, true))
    }

    @Test fun neverUsedFallsBackToCreation() {
        val new = entry("d.example", created = 500, used = null) // created after b was last used
        assertEquals('d', SortOrder.apply(all + new, SortKey.LastUsed, false).first().rpId.first())
    }
}
