package app.passkeychest

import androidx.compose.ui.geometry.Size
import app.passkeychest.ui.cutFace
import app.passkeychest.ui.hinge
import app.passkeychest.ui.reliefLean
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

    /** Screen y of the outer corner, inner corner of the cut, and the outer side's end, for a thick board. */
    private fun slab(top: Boolean, degrees: Double): Triple<Float, Float, Float> {
        val a = Math.toRadians(degrees).toFloat()
        val f = FloatArray(9).also { hinge(it, size, top, a, 147f) }
        val c = FloatArray(9).also { cutFace(it, size, top, a, 147f, 1200f) }
        fun at(m: FloatArray, y: Float) = (m[4] * y + m[5]) / (m[7] * y + m[8])
        return Triple(at(c, 0f), at(c, 147f), at(f, 1200f))
    }

    @Test fun cutFaceJoinsTheBoardAndShowsItsThickness() {
        val (outer0, inner0, _) = slab(true, 0.0)
        assertEquals("edge-on when closed", outer0, inner0, 0.5f)
        for (deg in 0..90 step 5) {
            val (outer, inner, face) = slab(true, deg.toDouble())
            assertEquals("no gap at $deg", face, outer, 0.5f)
            val (outerB, innerB, faceB) = slab(false, deg.toDouble())
            assertEquals("no gap below at $deg", faceB, outerB, 0.5f)
            assertEquals("mirrored at $deg", 2400f - inner, innerB, 1f)
            if (deg in 10..60) assertTrue("thickness visible at $deg", inner - outer > 10f)
        }
        val (outer, inner, _) = slab(true, 90.0)
        assertTrue("all off the screen when open", outer <= 0f && inner <= 0f)
    }

    @Test fun raisedPiecesLeanAsTheirHeightAboveTheBoardWould() {
        assertEquals(1f, reliefLean(true, 0f), 0.001f)
        assertEquals(1f, reliefLean(false, 0f), 0.001f)
        val height = 8f
        fun at(m: FloatArray, y: Float) = (m[4] * y + m[5]) / (m[7] * y + m[8])
        for (top in listOf(true, false)) for (deg in (if (top) 45 else 25)..55 step 5) {
            val a = Math.toRadians(deg.toDouble()).toFloat()
            // A point that high above the board is where the lean puts it on the board.
            val high = FloatArray(9).also { hinge(it, size, top, a, below = -height) }
            val flat = FloatArray(9).also { hinge(it, size, top, a) }
            assertEquals("top=$top at $deg", at(high, 1200f), at(flat, 1200f - height * reliefLean(top, a)), 0.2f)
        }
    }
}
