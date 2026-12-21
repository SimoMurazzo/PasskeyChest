package app.passkeychest.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private val Orbit = Color(0xFF2F86CF)
private val OrbitGlow = Color(0xFF8FD0FF)
private val Deep = Color(0xFF155C9E)

/**
 * The atom from the app icon, redrawn as vector art for a white disc: three orbits with an
 * electron each and a glossy nucleus, in the icon's blues. Marks post-quantum (ML-DSA) passkeys.
 */
@Composable
fun AtomMark(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.White)
            .semantics { contentDescription = "Post-quantum passkey" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
            val u = size.minDimension / 2f
            val rx = u * 0.95f
            val ry = u * 0.36f
            val w = u * 0.075f
            // Orbits: a soft light halo under a crisp blue line, like the icon's glowing rings.
            for (angle in listOf(90f, 30f, -30f)) {
                rotate(angle) {
                    val tl = Offset(center.x - rx, center.y - ry)
                    val s = Size(rx * 2, ry * 2)
                    drawOval(OrbitGlow.copy(alpha = 0.55f), tl, s, style = Stroke(w * 2.6f))
                    drawOval(Orbit, tl, s, style = Stroke(w))
                }
            }
            // One electron per orbit, placed so they do not line up.
            for ((angle, t) in listOf(90f to 0.35f, 30f to 2.2f, -30f to 4.1f)) {
                rotate(angle) { electron(Offset(center.x + rx * cos(t), center.y + ry * sin(t)), u * 0.11f) }
            }
            sphere(center, u * 0.24f)
        }
    }
}

private fun DrawScope.electron(c: Offset, r: Float) = sphere(c, r)

/** A glossy blue ball: lit from the upper left, deep blue at the rim. */
private fun DrawScope.sphere(c: Offset, r: Float) {
    drawCircle(OrbitGlow.copy(alpha = 0.5f), r * 1.35f, c)
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFEFFBFF), Color(0xFF6FC0F5), Orbit, Deep),
            center = Offset(c.x - r * 0.35f, c.y - r * 0.4f), radius = r * 1.6f,
        ),
        r, c,
    )
}

/**
 * The same atom burnt into the plank, like the pyrographed text: a soft scorch halo under thin
 * charred lines, solid burnt dots for the electrons and a nucleus darkened at its rim.
 */
@Composable
fun PyroAtom(p: WoodPalette, size: Dp = 46.dp) =
    LineAtom(ink = p.text, halo = p.textShadow?.color ?: p.text.copy(alpha = 0.3f), size = size)

/** The atom as a flat Material glyph, in the theme's primary colour. */
@Composable
fun MaterialAtom(size: Dp = 24.dp) =
    LineAtom(ink = MaterialTheme.colorScheme.primary, halo = Color.Transparent, size = size)

@Composable
private fun LineAtom(ink: Color, halo: Color, size: Dp) {
    Canvas(
        Modifier
            .size(size)
            .semantics { contentDescription = "Post-quantum passkey" },
    ) {
        val u = this.size.minDimension / 2f
        val rx = u * 0.95f
        val ry = u * 0.36f
        val w = u * 0.07f
        for (angle in listOf(90f, 30f, -30f)) {
            rotate(angle) {
                val tl = Offset(center.x - rx, center.y - ry)
                val s = Size(rx * 2, ry * 2)
                drawOval(halo.copy(alpha = halo.alpha * 0.35f), tl, s, style = Stroke(w * 4f))
                drawOval(halo, tl, s, style = Stroke(w * 2.2f))
                drawOval(ink, tl, s, style = Stroke(w))
            }
        }
        for ((angle, t) in listOf(90f to 0.35f, 30f to 2.2f, -30f to 5.5f)) {
            rotate(angle) { burntDot(Offset(center.x + rx * cos(t), center.y + ry * sin(t)), u * 0.1f, ink, halo) }
        }
        burntDot(center, u * 0.16f, ink, halo)
    }
}

private fun DrawScope.burntDot(c: Offset, r: Float, ink: Color, halo: Color) {
    drawCircle(halo.copy(alpha = halo.alpha * 0.35f), r * 1.9f, c)
    drawCircle(halo, r * 1.4f, c)
    // Charred at the rim, a touch less at the centre, as a hot tip leaves it.
    drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.8f), ink), center = c, radius = r), r, c)
}
