package app.passkeychest.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import kotlin.math.cos
import kotlin.math.sin

/** Orbit half-axes, relative to half the size: the electrons, which stick out past them, still fit inside. */
private const val ORBIT_RX = 0.87f
private const val ORBIT_RY = 0.33f

/** The atom as a flat Material glyph, in the theme's primary colour. */
@Composable
fun MaterialAtom(size: Dp = 24.dp) =
    LineAtom(ink = MaterialTheme.colorScheme.primary, halo = Color.Transparent, size = size)

@Composable
private fun LineAtom(ink: Color, halo: Color, size: Dp) {
    val description = stringResource(R.string.settings_atom_post_quantum)
    Canvas(
        Modifier
            .size(size)
            .semantics { contentDescription = description },
    ) {
        val u = this.size.minDimension / 2f
        val rx = u * ORBIT_RX
        val ry = u * ORBIT_RY
        // A touch thinner than the chip's lines (MaterialChip, 0.11): the atom has more of them,
        // so at the same width it looks heavier than the chip.
        val w = u * 0.10f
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
            rotate(angle) { burntDot(Offset(center.x + rx * cos(t), center.y + ry * sin(t)), u * 0.125f, ink, halo) }
        }
        burntDot(center, u * 0.19f, ink, halo)
    }
}

private fun DrawScope.burntDot(c: Offset, r: Float, ink: Color, halo: Color) {
    drawCircle(halo.copy(alpha = halo.alpha * 0.35f), r * 1.9f, c)
    drawCircle(halo, r * 1.4f, c)
    // Charred at the rim, a touch less at the centre, as a hot tip leaves it.
    drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.8f), ink), center = c, radius = r), r, c)
}

internal val SilverHighlight = Color(0xFFFFFFFF)
internal val SilverLight = Color(0xFFE2E6EA)
internal val SilverMid = Color(0xFFA3AAB2)
internal val SilverDark = Color(0xFF6A7179)
internal val SilverWallTop = Color(0xFF646C75)
internal val SilverWallFoot = Color(0xFF373D44)

/** The atom's outline (orbits and balls) in one solid colour. */
private fun DrawScope.atomSilhouette(color: Color) {
    val u = size.minDimension / 2f
    val rx = u * ORBIT_RX
    val ry = u * ORBIT_RY
    // Thinner than the chip's lines (0.11): with the side wall, the atom's many crossing orbits
    // look heavier than the chip at the same width.
    val w = u * 0.08f
    for (angle in listOf(90f, 30f, -30f)) {
        rotate(angle) { drawOval(color, Offset(center.x - rx, center.y - ry), Size(rx * 2, ry * 2), style = Stroke(w)) }
    }
    for ((c, r) in atomBalls()) drawCircle(color, r, c)
}

/** Centre and radius of the three electrons and the nucleus, in unrotated canvas coordinates. */
private fun DrawScope.atomBalls(): List<Pair<Offset, Float>> {
    val u = size.minDimension / 2f
    val rx = u * ORBIT_RX
    val ry = u * ORBIT_RY
    val electrons = listOf(90f to 0.35f, 30f to 2.2f, -30f to 5.5f).map { (deg, t) ->
        val x = rx * cos(t)
        val y = ry * sin(t)
        val a = Math.toRadians(deg.toDouble())
        Offset(center.x + (x * cos(a) - y * sin(a)).toFloat(), center.y + (x * sin(a) + y * cos(a)).toFloat()) to u * 0.12f
    }
    return electrons + (center to u * 0.18f)
}

/**
 * The atom in polished silver, raised like the brass pieces: a two-layer cast shadow, a side
 * wall, a light-to-dark body with a sheen, and glossy balls lit from the upper left.
 */
@Composable
fun SilverAtom(size: Dp = 40.dp) =
    SilverRelief(size, stringResource(R.string.settings_atom_post_quantum), silhouette = { atomSilhouette(it) }) {
        for ((c, r) in atomBalls()) glossyBall(c, r)
    }

/** A microchip in the same polished silver: marks a passkey whose key is kept in the secure element. */
@Composable
fun SilverChip(size: Dp = 40.dp) =
    SilverRelief(size, stringResource(R.string.settings_chip_secure_element), silhouette = { chipSilhouette(it) }) {}

/** The chip as a flat Material glyph, in the theme's primary colour. */
@Composable
fun MaterialChip(size: Dp = 24.dp) {
    val ink = MaterialTheme.colorScheme.primary
    val description = stringResource(R.string.settings_chip_secure_element)
    Canvas(Modifier.size(size).semantics { contentDescription = description }) { chipSilhouette(ink) }
}

/**
 * A microchip in one solid colour: a square package with a die in its middle and three pins on
 * each side.
 */
private fun DrawScope.chipSilhouette(color: Color) {
    val u = size.minDimension / 2f
    val w = u * 0.11f
    val body = u * 0.54f
    for (side in 0 until 4) {
        rotate(side * 90f) {
            for (pin in -1..1) {
                val x = center.x + pin * u * 0.32f
                drawLine(color, Offset(x, center.y - body), Offset(x, center.y - u * 0.88f), strokeWidth = w, cap = StrokeCap.Round)
            }
        }
    }
    drawRoundRect(color, Offset(center.x - body, center.y - body), Size(body * 2, body * 2), CornerRadius(u * 0.13f), style = Stroke(w))
    val die = u * 0.22f
    drawRoundRect(color, Offset(center.x - die, center.y - die), Size(die * 2, die * 2), CornerRadius(u * 0.06f))
}

private fun DrawScope.glossyBall(c: Offset, r: Float) = drawCircle(
    Brush.radialGradient(
        listOf(SilverHighlight, SilverLight, SilverMid, SilverDark),
        center = Offset(c.x - r * 0.35f, c.y - r * 0.4f), radius = r * 1.5f,
    ),
    r, c,
)

/**
 * A [silhouette] in polished silver, raised like the brass pieces: a two-layer cast shadow, a
 * side wall and a light-to-dark body with a sheen. [gloss] draws on top of the body.
 */
@Composable
private fun SilverRelief(
    size: Dp,
    description: String,
    silhouette: DrawScope.(color: Color) -> Unit,
    gloss: DrawScope.() -> Unit,
) {
    val k = size.value / 40f
    val d = with(LocalDensity.current) { 1.dp.toPx() } * k
    val depth = d * ICON_DEPTH_DP
    // Raised 0.75 dp (at 40 dp) so the mark's middle sits on the centre line: the shadows below it made it look low.
    Box(Modifier.size(size).offset(y = -0.75.dp * k).semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            // Right at the foot of the side wall, so the mark stands on the wood instead of floating.
            translationX = d * 0.4f; translationY = d * 1.3f + depth / 2
            renderEffect = BlurEffect(d * 1.4f, d * 1.4f, TileMode.Decal)
        }) { silhouette(Color.Black.copy(alpha = 0.5f)) }
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            translationY = d * 0.4f + depth / 2
            renderEffect = BlurEffect(d * 0.5f, d * 0.5f, TileMode.Decal)
        }) { silhouette(Color.Black.copy(alpha = 0.8f)) }
        // The same thickness as the brass pieces, in a darker shade of the same metal.
        Canvas(Modifier.fillMaxSize()) {
            extrude(depth) { t -> silhouette(lerp(SilverWallTop, SilverWallFoot, t)) }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; translationY = -depth / 2 }) {
            silhouette(Color.White)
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
            gloss()
        }
    }
}
