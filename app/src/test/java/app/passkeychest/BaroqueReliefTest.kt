package app.passkeychest

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BaroqueReliefTest {
    /** After changing the carving, run with CARVE=1 in the environment to write the new file. */
    @Test fun shippedReliefMatchesTheCarving() {
        val file = File("src/main/res/raw/baroque_relief.bin")
        val carved = BaroqueCarving.relief()
        if (System.getenv("CARVE") == "1") file.writeBytes(carved)
        val shipped = file.readBytes()
        assertEquals(carved.size, shipped.size)
        val a = ByteBuffer.wrap(carved).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val b = ByteBuffer.wrap(shipped).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        // Sines may differ in the last bit between machines, so not byte for byte.
        for (i in 0 until a.limit()) {
            assertEquals("texel $i", java.lang.Float.float16ToFloat(a[i]), java.lang.Float.float16ToFloat(b[i]), 0.05f)
        }
    }
}
