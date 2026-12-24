package app.passkeychest

import androidx.compose.ui.geometry.Size
import app.passkeychest.ui.hinge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChestOpeningTest {
    private val size = Size(1080f, 2400f)

    private fun y(top: Boolean, degrees: Double, y: Float): Float {
        val m = FloatArray(9).also { hinge(it, size, top, Math.toRadians(degrees).toFloat()) }
        return (m[4] * y + m[5]) / (m[7] * y + m[8])
    }

    @Test fun halvesPartFromTheMiddleAndLeaveTheScreen() {
        assertEquals(1200f, y(true, 0.0, 1200f), 0.5f)
        assertEquals(1200f, y(false, 0.0, 1200f), 0.5f)
        var last = 1200f
        for (deg in 5..90 step 5) {
            val upper = y(true, deg.toDouble(), 1200f)
            assertTrue("upper edge keeps rising at $deg", upper < last)
            assertEquals("mirrored at $deg", 2400f - upper, y(false, deg.toDouble(), 1200f), 1f)
            assertEquals("hinge fixed at $deg", 0f, y(true, deg.toDouble(), 0f), 0.5f)
            last = upper
        }
        assertTrue(last < 0f)
    }
}
