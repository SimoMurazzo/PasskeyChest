package app.passkeychest.provider

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.util.ParcelCursor
import app.passkeychest.util.objectFields
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.Signal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SignalReceiverTest {
    // ---- Who may call ----

    private val google = byteArrayOf(1)
    private val gms = "com.google.android.gms"

    @Test fun onlyPlayServicesSignedByGoogleMayCall() {
        assertTrue(isPlayServices(arrayOf("com.google.android.gsf", gms), listOf(byteArrayOf(0), google)) { it === google })
        assertFalse("another app", isPlayServices(arrayOf("com.example.app"), listOf(google)) { true })
        assertFalse("no package for the user ID", isPlayServices(null, listOf(google)) { true })
        assertFalse("a package of that name signed by someone else", isPlayServices(arrayOf(gms), listOf(google)) { false })
        assertFalse("no certificate known", isPlayServices(arrayOf(gms), emptyList()) { true })
    }

    // ---- Which signals are applied ----

    private val passkey = PasskeyEntry(byteArrayOf(1), "a.example", null, byteArrayOf(9), "alice", "Alice", PasskeyAlgorithm.ES256, 1L, 2L, byteArrayOf(7))

    @Test fun theSenderIsCheckedOnlyForAPasskeyKeptHere() {
        var asked = 0
        val other = Signal.Unknown("b.example", byteArrayOf(1))
        assertFalse(mayApply(listOf(passkey), other) { asked++; true })
        assertFalse(mayApply(emptyList(), Signal.Unknown("a.example", byteArrayOf(1))) { asked++; true })
        assertEquals("the site must not be contacted", 0, asked)
    }

    @Test fun aSignalFromASenderThatMayNotUseTheSiteIsRefused() {
        val signal = Signal.Unknown("a.example", byteArrayOf(1))
        assertFalse(mayApply(listOf(passkey), signal) { false })
        assertTrue(mayApply(listOf(passkey), signal) { true })
    }

    // ---- The layout of a request ----

    /** Reads as android.os.Parcel does: past the end, zeros without moving. */
    private class Bytes(private val bytes: ByteArray) : ParcelCursor {
        override val size get() = bytes.size
        override var position = 0
        override fun readInt(): Int {
            if (size - position < 4) return 0
            return ByteBuffer.wrap(bytes, position, 4).order(ByteOrder.LITTLE_ENDIAN).int.also { position += 4 }
        }
    }

    private fun ints(vararg values: Int) = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach(::putInt) }.array()
    private fun header(id: Int, size: Int) = (size shl 16) or id
    private val obj = 0x4F45

    @Test fun findsTheFieldsOfAnObject() {
        // Field 1 of 8 bytes, an empty field 2, field 3 of 4 bytes with its size in an int of its own.
        val data = ints(header(obj, 32), header(1, 8), 11, 12, header(2, 0), header(3, 0xFFFF), 4, 13, 99)
        assertEquals(mapOf(1 to 8, 3 to 28), Bytes(data).objectFields())
        assertEquals(emptyMap<Int, Int>(), Bytes(ints(header(obj, 0))).objectFields())
    }

    @Test fun refusesWhatIsNotAWellFormedObject() {
        assertNull("nothing", Bytes(ByteArray(0)).objectFields())
        assertNull("another marker", Bytes(ints(header(0x1234, 4), 0)).objectFields())
        assertNull("longer than the data", Bytes(ints(header(obj, 12), header(1, 4), 5)).objectFields())
        assertNull("a field longer than its object", Bytes(ints(header(obj, 8), header(1, 8), 5, 6)).objectFields())
        assertNull("a negative size", Bytes(ints(header(obj, 0xFFFF), -8, 0, 0)).objectFields())
        assertNull("a negative field size", Bytes(ints(header(obj, 12), header(1, 0xFFFF), -4, 0)).objectFields())
        assertNull("a size cut off", Bytes(ints(header(obj, 0xFFFF))).objectFields())
    }

    /** Fewer than four bytes left read as zeros without moving: an endless run of empty fields, if not refused. */
    @Test(timeout = 2000) fun strayBytesAtTheEndDoNotLoopForever() {
        assertNull(Bytes(ints(header(obj, 2)) + byteArrayOf(0, 0)).objectFields())
        assertNull(Bytes(ints(header(obj, 6), header(1, 0)) + byteArrayOf(0, 0)).objectFields())
    }
}
