package app.passkeychest.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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

private val SilverHighlight = Color(0xFFFFFFFF)
private val SilverLight = Color(0xFFE2E6EA)
private val SilverMid = Color(0xFFA3AAB2)
private val SilverDark = Color(0xFF6A7179)
private val SilverEdge = Color(0xFF3A4046)

/** The atom's outline (orbits and balls) in one solid colour; [grow] widens it for an edge. */
private fun DrawScope.atomSilhouette(color: Color, grow: Float = 0f) {
    val u = size.minDimension / 2f
    val rx = u * 0.95f
    val ry = u * 0.36f
    val w = u * 0.1f + grow
    for (angle in listOf(90f, 30f, -30f)) {
        rotate(angle) { drawOval(color, Offset(center.x - rx, center.y - ry), Size(rx * 2, ry * 2), style = Stroke(w)) }
    }
    for ((c, r) in atomBalls()) drawCircle(color, r + grow / 2, c)
}

/** Centre and radius of the three electrons and the nucleus, in unrotated canvas coordinates. */
private fun DrawScope.atomBalls(): List<Pair<Offset, Float>> {
    val u = size.minDimension / 2f
    val rx = u * 0.95f
    val ry = u * 0.36f
    val electrons = listOf(90f to 0.35f, 30f to 2.2f, -30f to 5.5f).map { (deg, t) ->
        val x = rx * cos(t)
        val y = ry * sin(t)
        val a = Math.toRadians(deg.toDouble())
        Offset(center.x + (x * cos(a) - y * sin(a)).toFloat(), center.y + (x * sin(a) + y * cos(a)).toFloat()) to u * 0.12f
    }
    return electrons + (center to u * 0.18f)
}

/**
 * The atom in polished silver, raised like the brass frames: a two-layer cast shadow, a dark
 * edge, a light-to-dark body with a sheen, and glossy balls lit from the upper left.
 */
@Composable
fun SilverAtom(size: Dp = 40.dp) {
    val k = size.value / 40f
    val d = with(LocalDensity.current) { 1.dp.toPx() } * k
    // Raised 0.75 dp (at 40 dp) so the nucleus sits on the centre line: the shadows below it made it look low.
    Box(Modifier.size(size).offset(y = -0.75.dp * k).semantics { contentDescription = "Post-quantum passkey" }) {
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            translationX = d; translationY = d * 3.5f
            renderEffect = BlurEffect(d * 2f, d * 2f, TileMode.Decal)
        }) { atomSilhouette(Color.Black.copy(alpha = 0.45f)) }
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            translationY = d * 1.6f
            renderEffect = BlurEffect(d * 0.6f, d * 0.6f, TileMode.Decal)
        }) { atomSilhouette(Color.Black.copy(alpha = 0.6f)) }
        Canvas(Modifier.fillMaxSize()) { atomSilhouette(SilverEdge, grow = d * 1.2f) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            atomSilhouette(Color.White)
            drawRect(
                Brush.linearGradient(listOf(SilverHighlight, SilverLight, SilverMid, SilverDark), Offset.Zero, Offset(size.toPx(), size.toPx())),
                blendMode = BlendMode.SrcIn,
            )
            drawRect(
                Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent, Color.White.copy(alpha = 0.3f),
                        Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent),
                    center,
                ),
                blendMode = BlendMode.SrcAtop,
            )
            for ((c, r) in atomBalls()) {
                drawCircle(
                    Brush.radialGradient(
                        listOf(SilverHighlight, SilverLight, SilverMid, SilverDark),
                        center = Offset(c.x - r * 0.35f, c.y - r * 0.4f), radius = r * 1.5f,
                    ),
                    r, c,
                )
            }
        }
    }
}
