package app.passkeychest

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Carves the ornaments of the QR scanner's baroque frame into res/raw/baroque_relief.bin, which the
 * app's shader (BaroqueFrame.kt) repeats, lights and grains. It lives with the tests because it is
 * far too slow to run on a phone; BaroqueReliefTest regenerates the file and checks it is current.
 *
 * Three square blocks of [SIDE] texels, each a height map in carving units, stored in the red, green and blue
 * channels: the corner (from the frame's corner), two waves of the frieze (repeating sideways), and
 * the cartouche (from the middle of a side). Down the block is away from the frame's outer edge.
 */
internal class BaroqueCarving private constructor(private val resX: Float, private val resY: Float = resX) {
    private val z = FloatArray(SIDE * SIDE)

    /** A wave of acanthus: a stem that swings from side to side, a scroll curling in each hollow. */
    private fun frieze() {
        // Six waves, of which the block shows the middle two: whatever overlaps its ends repeats.
        val along = true
        val pitch = PERIOD / 2f
        val from = -PERIOD
        val n = 6
        val c0 = 14.3f
        val amp = 6f
        fun p(s: Float, c: Float) = if (along) P(s, c) else P(c, s)
        val hand = if (along) 1f else -1f
        val stem = List(n * 12 + 1) { val a = it / 12f; p(from + a * pitch, c0 + amp * cos(a * PI.toFloat())) }
        tube(stem, 1.9f, 1.9f, 5.0f, 2.2f)
        for (i in 0 until n) {
            val side = if (i % 2 == 0) -1f else 1f // the hollow lies opposite the crest it leaves
            val mid = from + (i + 0.5f) * pitch
            // The scroll: leaves the stem and winds up around a berry.
            val c = P(mid + pitch * 0.06f, c0 + side * 2.6f)
            val start = if (side > 0) -2.5f else 2.5f
            val scroll = spiral(c, min(8.2f, pitch * 0.34f), start, side * 1.0f, 1.45f).map { p(it.x, it.y) }
            tube(scroll, 2.1f, 1.0f, 5.4f, 2.4f)
            val eye = p(c.x, c.y)
            ball(eye, 2.6f, 6.0f, 2.6f)
            // Leaves breaking away from the stem on its outer side, and small ones filling the hollow.
            val out = -side
            for ((k, len) in listOf(0.08f to 13f, 0.45f to 11f, 0.8f to 11f)) {
                val a = i + k
                val s = from + a * pitch
                val cc = c0 + amp * cos(a * PI.toFloat())
                val lean = if (k < 0.3f) 0.35f else if (k < 0.6f) 0.75f else 1.0f
                val q = p(s, cc)
                val dir = axis(along, lean * out * (if (k < 0.3f) -1f else 1f))
                leaf(q, dir, len, 4.4f, hand * out * -0.5f, 4.4f)
            }
            leaf(p(c.x + 5f, c.y + side * 5f), axis(along, side * 0.5f), 12f, 4.2f, -hand * side * 1.1f, 4.4f)
            leaf(p(c.x - 4f, c.y + side * 5f), axis(along, side * 2.4f), 11f, 4.0f, hand * side * 1.1f, 4.2f)
        }
    }

    /** An oval boss in a rolled border, held by two C-scrolls, with a palmette above and below. */
    private fun cartouche() {
        val along = true
        val half = SIDE / resX
        fun p(s: Float, c: Float) = P(half - s, c)
        val hand = if (along) 1f else -1f
        val c0 = 23f
        // Palmettes: towards the outer edge and, hanging over the picture, the inner one.
        for ((dir, count, len) in listOf(Triple(-1f, 3, 17.5f), Triple(1f, 3, 27f))) {
            for (k in count downTo 0) {
                val a = k * 0.42f
                val ang = if (along) atan2(dir * cos(a), -sin(a)) else atan2(-sin(a), dir * cos(a))
                petal(p(k * 2.2f, c0 + dir * 4f), ang, len * (1f - 0.09f * k), 4.4f, 4.6f + 0.5f * (count - k))
            }
        }
        // C-scrolls on either side, curling outwards at both ends.
        for (dir in listOf(-1f, 1f)) {
            val c = P(19f, c0 + dir * 7.5f)
            tube(spiral(c, 8f, if (dir < 0) 2.7f else -2.7f, dir * 1f, 1.5f).map { p(it.x, it.y) }, 2.2f, 1.1f, 6.2f, 2.6f)
            ball(p(c.x, c.y), 2.6f, 6.6f, 2.4f)
            leaf(p(23f, c0 + dir * 1f), axis(along, 0f) + PI.toFloat() + hand * dir * -0.25f, 13f, 3.6f, hand * dir * 0.8f, 5.2f)
        }
        val rim = List(37) { val a = it / 36f * 2f * PI.toFloat(); p(12.5f * cos(a), c0 + 9.5f * sin(a)) }
        tube(rim, 2.3f, 2.3f, 7.2f, 2.6f)
        ellipse(p(0f, c0), if (along) 10.5f else 7.5f, if (along) 7.5f else 10.5f, 6.4f, 4.2f)
        for (k in 0..12) { // little beads around the boss
            val a = k / 12f * PI.toFloat() * 2f
            ball(p(12.5f * cos(a), c0 + 9.5f * sin(a)), 1.1f, 9.4f, 1.2f)
        }
    }

    /** A scallop shell fanned over the mitre, on a bed of leaves, between two big volutes. */
    private fun corner() {
        val quarter = PI.toFloat() / 4f
        for (m in listOf(1f, -1f)) {
            fun p(a: Float, b: Float) = if (m > 0) P(a, b) else P(b, a)
            fun ang(a: Float) = if (m > 0) a else PI.toFloat() / 2f - a
            // Long leaves running from the corner along each side, and one reaching over the picture.
            leaf(p(36f, 20f), ang(-0.12f), 27f, 5.2f, m * 0.7f, 5.2f)
            leaf(p(36f, 27f), ang(0.35f), 25f, 4.6f, m * -1.0f, 5.0f)
            leaf(p(36f, 13f), ang(-0.35f), 22f, 4.4f, m * 1.0f, 5.0f)
            leaf(p(34f, 34f), ang(0.42f), 19f, 4.2f, m * -0.9f, 5.0f)
            // Volutes.
            val c = P(39f, 15.5f)
            tube(spiral(c, 10.5f, 2.6f, -1f, 1.7f).map { p(it.x, it.y) }, 2.7f, 1.2f, 6.8f, 3f)
            ball(p(c.x, c.y), 3f, 7.2f, 2.8f)
        }
        leaf(P(33f, 33f), quarter, 24f, 5.4f, 0f, 6f)
        // The shell: ribs from a hinge near the inner corner, opening towards the outer one.
        val hinge = P(32f, 32f)
        for (k in 5 downTo 0) for (m in if (k == 0) listOf(1f) else listOf(1f, -1f)) {
            val a = PI.toFloat() + quarter + m * k * 0.215f
            val len = 27.6f + 6f * exp(-k * k / 4f) // round, but covering the corner of the mouldings
            rib(hinge, a, len, 4.0f, 7.4f + 0.12f * (5 - k))
        }
        ball(hinge, 6.4f, 8f, 4.4f)
        for (k in 0 until 10) {
            val a = k / 10f * 2f * PI.toFloat()
            ball(P(hinge.x + 7.2f * cos(a), hinge.y + 7.2f * sin(a)), 1.5f, 8f, 1.7f)
        }
    }

    // ---------------- Chisels ----------------

    private class P(val x: Float, val y: Float)

    /** Direction along a side towards its middle, turned [turn] radians towards the picture. */
    private fun axis(along: Boolean, turn: Float) = if (along) turn else PI.toFloat() / 2f - turn

    private fun dome(q: Float) = sqrt(max(0f, 1f - q * q))

    private fun spiral(c: P, radius: Float, start: Float, dir: Float, turns: Float) = List(41) {
        val t = it / 40f
        val a = start + dir * t * turns * 2f * PI.toFloat()
        val r = radius * (1f - 0.80f * t.pow(0.85f))
        P(c.x + r * cos(a), c.y + r * sin(a))
    }

    private fun ball(c: P, r: Float, base: Float, rise: Float) = ellipse(c, r, r, base, rise)

    private fun ellipse(c: P, rx: Float, ry: Float, base: Float, rise: Float) =
        carve(c.x - rx, c.y - ry, c.x + rx, c.y + ry) { x, y ->
            val q = hypot((x - c.x) / rx, (y - c.y) / ry)
            if (q >= 1f) 0f else base + rise * dome(q)
        }

    /** A round rod along [pts], tapering from [r0] to [r1], with a fine groove down its back. */
    private fun tube(pts: List<P>, r0: Float, r1: Float, base: Float, rise: Float) =
        stroke(pts, { t -> r0 + (r1 - r0) * t }) { _, s -> base + rise * dome(s) - 0.7f * exp(-(s * s) / 0.03f) }

    /** A shell rib: narrow at the hinge, broad and rolled up at the lip. */
    private fun rib(from: P, angle: Float, length: Float, width: Float, base: Float) {
        val pts = List(9) { val t = it / 8f; P(from.x + length * t * cos(angle), from.y + length * t * sin(angle)) }
        stroke(pts, { t -> width * (0.22f + 0.78f * t) }) { t, s ->
            base + 2.6f * dome(s) * (0.5f + 0.5f * t) + 1.6f * max(0f, t - 0.7f) / 0.3f - 1.5f * exp(-((t - 0.72f) / 0.05f).pow(2))
        }
    }

    /** A smooth palmette petal: hollowed along the middle, with a raised, rounded tip. */
    private fun petal(from: P, angle: Float, length: Float, width: Float, base: Float) {
        val pts = List(13) { val t = it / 12f; P(from.x + length * t * cos(angle), from.y + length * t * sin(angle)) }
        stroke(pts, { t -> width * (0.35f + 0.65f * sin(PI.toFloat() * 0.5f * min(1f, t / 0.7f))) * sqrt(max(0.01f, 1f - max(0f, (t - 0.7f) / 0.3f).pow(2))) }) { t, s ->
            base + 2.4f * dome(s) - 1.5f * exp(-(s * s) / 0.16f) * (1f - t) + 1.8f * t * t
        }
    }

    /**
     * An acanthus leaf: bends by [bend] radians along its length, with a deep vein, slanting ribs, a
     * lobed edge and a tip that lifts off the ground.
     */
    private fun leaf(from: P, angle: Float, length: Float, width: Float, bend: Float, base: Float) {
        val pts = ArrayList<P>()
        var x = from.x
        var y = from.y
        for (i in 0..16) {
            pts += P(x, y)
            val a = angle + bend * (i / 16f).pow(1.3f) * 1.4f
            x += length / 16f * cos(a)
            y += length / 16f * sin(a)
        }
        stroke(pts, { t ->
            val body = sin(PI.toFloat() * (0.12f + 0.88f * t).pow(0.8f)).coerceAtLeast(0.04f)
            width * body * (0.80f + 0.32f * abs(sin(t * 4.5f * PI.toFloat())))
        }) { t, s ->
            val ribs = 0.5f + 0.5f * cos((t * 4.5f - abs(s) * 0.55f) * 2f * PI.toFloat())
            base + 2.3f * dome(s) * (0.75f + 0.25f * t) + 1.5f * t * t -
                1.3f * exp(-(s * s) / 0.025f) * (1f - t) - 0.7f * ribs * abs(s)
        }
    }

    /** Raises everything within [half] of the line [pts] to [height], given (position 0..1, side -1..1). */
    private inline fun stroke(pts: List<P>, half: (Float) -> Float, height: (Float, Float) -> Float) {
        val n = pts.size - 1
        val widths = FloatArray(pts.size) { half(it / n.toFloat()) }
        val m = widths.max()
        carve(pts.minOf { it.x } - m, pts.minOf { it.y } - m, pts.maxOf { it.x } + m, pts.maxOf { it.y } + m) { x, y ->
            var best = 1f
            var at = 0f
            var sign = 1f
            for (i in 0 until n) {
                val a = pts[i]
                val b = pts[i + 1]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val px = x - a.x
                val py = y - a.y
                val f = ((px * dx + py * dy) / (dx * dx + dy * dy + 1e-6f)).coerceIn(0f, 1f)
                val ex = px - f * dx
                val ey = py - f * dy
                val wide = widths[i] + (widths[i + 1] - widths[i]) * f
                val q = (ex * ex + ey * ey) / (wide * wide)
                if (q < best) {
                    best = q
                    at = (i + f) / n
                    sign = if (dx * py - dy * px < 0) -1f else 1f
                }
            }
            if (best >= 1f) 0f else height(at, sign * sqrt(best))
        }
    }

    /** Raises the relief to [height] inside a box; what is already higher stays. */
    private inline fun carve(x0: Float, y0: Float, x1: Float, y1: Float, height: (Float, Float) -> Float) {
        for (y in max(0, floor(y0 * resY).toInt())..min(SIDE - 1, ceil(y1 * resY).toInt())) {
            for (x in max(0, floor(x0 * resX).toInt())..min(SIDE - 1, ceil(x1 * resX).toInt())) {
                val v = height((x + 0.5f) / resX, (y + 0.5f) / resY)
                if (v > z[y * SIDE + x]) z[y * SIDE + x] = v
            }
        }
    }

    /** Takes the steps off the cuts: a light 3x3 blur, wrapping sideways if the block repeats. */
    private fun smoothed(wrap: Boolean, height: Float = 1f) = FloatArray(SIDE * SIDE) { n ->
        val x = n % SIDE
        val y = n / SIDE
        var sum = 0f
        for (j in -1..1) for (i in -1..1) {
            val xx = if (wrap) (x + i + SIDE) % SIDE else (x + i).coerceIn(0, SIDE - 1)
            sum += z[(y + j).coerceIn(0, SIDE - 1) * SIDE + xx] * (2 - abs(i)) * (2 - abs(j)) / 16f
        }
        // In steps of 1/256 unit: finer than the eye can see in the shading, and it compresses better.
        Math.round(sum * height * 256f) / 256f
    }

    companion object {
        /** Texels per carving unit, and per side of a block (so 72 units). */
        const val RES = 4f
        const val SIDE = 288
        /** Two waves of the frieze in carving units, which fill the width of its block. */
        const val PERIOD = 52f

        /** The corner and the cartouche are drawn in larger units, and shrunk by this to suit the band. */
        const val ORNAMENT = 0.8f

        /** The file: RGBA half floats, little-endian, as Android's RGBA_F16 bitmaps hold them. */
        fun relief(): ByteArray {
            val corner = BaroqueCarving(RES * ORNAMENT).run { corner(); smoothed(false, ORNAMENT) }
            val frieze = BaroqueCarving(SIDE / PERIOD, RES).run { frieze(); smoothed(true) }
            val cartouche = BaroqueCarving(RES * ORNAMENT).run { cartouche(); smoothed(false, ORNAMENT) }
            val out = ByteBuffer.allocate(SIDE * SIDE * 8).order(ByteOrder.LITTLE_ENDIAN)
            for (y in 0 until SIDE) for (x in 0 until SIDE) {
                out.putShort(java.lang.Float.floatToFloat16(corner[y * SIDE + x]))
                out.putShort(java.lang.Float.floatToFloat16(frieze[y * SIDE + x]))
                // Carved with the middle of the side on the right; stored from the middle outwards.
                out.putShort(java.lang.Float.floatToFloat16(cartouche[y * SIDE + SIDE - 1 - x]))
                out.putShort(java.lang.Float.floatToFloat16(1f))
            }
            return out.array()
        }
    }
}
