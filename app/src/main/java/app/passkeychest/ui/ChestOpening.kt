package app.passkeychest.ui

import android.graphics.Matrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** A heavy lid: slow to start moving, then swings and settles. */
private val LidEasing = CubicBezierEasing(0.55f, 0f, 0.35f, 1f)
private const val OPEN_MILLIS = 1000
/** Lets the biometric prompt leave the screen and the list load before the lid moves. */
private const val OPEN_DELAY_MILLIS = 200
/** How dark the lid gets as it turns away from the light. */
private const val LID_SHADE = 0.55f
/** How thick the lid's boards are, seen on the cut face along the split. */
private val LidThickness = 56.dp
/** How deep the logo's hollow goes into that thickness. */
private val RecessDepth = 9.dp
/** Straight pieces the hole's rim is drawn with. */
private const val ARC_STEPS = 48
/** Most a raised piece's face may shift, in thicknesses. */
private const val MAX_SHIFT = 3f
/** Angles (radians, about 40 and 20 degrees) from which raised pieces are seen in true perspective. */
private const val TRUE_VIEW_TOP = 0.7f
private const val TRUE_VIEW_BOTTOM = 0.35f

/**
 * What to draw of the lock screen: the lid's halves are cut from [Board], the [Logo] stays whole.
 * The others are the bare material: [Plain] as on the board, [CutUp] on cuts facing the light above
 * and [CutDown] on those facing away from it.
 */
internal enum class LidPart { All, Board, Logo, Plain, CutUp, CutDown }

/** Told where the logo's hollow is, because the split runs through it. */
private val LocalOnRecessPlaced = staticCompositionLocalOf<(Rect) -> Unit> { {} }

/**
 * Shows [content] and, each time the app goes from locked to unlocked, opens the [lid] (the lock
 * screen) over it like a chest: split across the middle, each half swings towards the viewer on a
 * hinge at the top or bottom edge, showing how thick the boards are. The logo isn't cut: it is fixed to the top half like a clasp and
 * overhangs the split. With system animations off, the lid just disappears.
 */
@Composable
internal fun ChestOpening(unlocked: Boolean, lid: @Composable (LidPart) -> Unit, content: @Composable () -> Unit) {
    // Starts open if already unlocked, so rotating the screen doesn't replay the animation.
    var closed by remember { mutableStateOf(!unlocked) }
    val progress = remember { Animatable(0f) }
    var recess by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(unlocked) {
        if (!unlocked) {
            progress.snapTo(0f)
            closed = true
        } else if (closed) {
            progress.animateTo(1f, tween(OPEN_MILLIS, OPEN_DELAY_MILLIS, LidEasing))
            closed = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        content()
        if (unlocked && closed) Box(
            Modifier
                .fillMaxSize()
                // Decoration only: hidden from screen readers, and taps don't reach the list yet.
                .clearAndSetSemantics {}
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
                // The inside of the chest is dark until light falls in.
                .drawBehind { drawRect(Color.Black.copy(alpha = 0.7f * (1f - progress.value))) },
        ) {
            // The top half goes last, because its logo hangs over the bottom one.
            CompositionLocalProvider(LocalOnRecessPlaced provides { recess = it }) {
                LidHalf(top = false, { progress.value }, lid)
                Hollow(floor = false, { progress.value }, { recess }) { lid(LidPart.CutUp) }
                Hollow(floor = true, { progress.value }, { recess }) { lid(LidPart.Plain) }
                LidHalf(top = true, { progress.value }, lid)
            }
        }
    }
}

@Composable
private fun LidHalf(top: Boolean, progress: () -> Float, lid: @Composable (LidPart) -> Unit) {
    CutFace(top, progress, lid)
    val lean = remember(top, progress) { { reliefLean(top, progress() * Math.PI.toFloat() / 2f) } }
    val matrix = remember { Matrix() }
    val values = remember { FloatArray(9) }
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                matrix.setValues(values.also { hinge(it, size, top, progress() * Math.PI.toFloat() / 2f, LidThickness.toPx()) })
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    val saved = canvas.save()
                    canvas.concat(matrix)
                    drawContent()
                    canvas.restoreToCount(saved)
                }
            },
    ) {
        Box(Modifier
            .fillMaxSize()
            // The half itself, shaded in its own flat plane; the matrix above then swings it.
            .drawWithContent {
                val p = progress()
                val seam = floor(size.height / 2f)
                clipRect(top = if (top) 0f else seam, bottom = if (top) seam else size.height) {
                    this@drawWithContent.drawContent()
                    // Turning away from the light.
                    drawRect(Color.Black.copy(alpha = LID_SHADE * p))
                }
            }
            // One layer, so the halves of what the split cuts match.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) { CompositionLocalProvider(LocalReliefLean provides lean) { lid(LidPart.Board) } }
        if (top) Box(Modifier
            .fillMaxSize()
            // Offscreen, so the shade darkens only the logo's own pixels.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Color.Black.copy(alpha = LID_SHADE * progress()), blendMode = BlendMode.SrcAtop)
            },
        ) { CompositionLocalProvider(LocalReliefLean provides lean) { lid(LidPart.Logo) } }
    }
}

/**
 * The thickness of a half along the split: a strip of the bare material, as tall as the board is
 * thick, that turns towards the viewer as the half swings. Closed, it is seen exactly edge-on.
 */
@Composable
private fun CutFace(top: Boolean, progress: () -> Float, lid: @Composable (LidPart) -> Unit) {
    val matrix = remember { Matrix() }
    val values = remember { FloatArray(9) }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            val p = progress()
            if (p <= 0f) return@drawWithContent
            val depth = LidThickness.toPx()
            val seam = floor(size.height / 2f)
            matrix.setValues(values.also { cutFace(it, size, top, p * Math.PI.toFloat() / 2f, depth, seam) })
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                val saved = canvas.save()
                // Its shadow must not fall on the other half while the two are still close.
                if (top) canvas.clipRect(0f, 0f, size.width, seam) else canvas.clipRect(0f, seam, size.width, size.height)
                canvas.concat(matrix)
                // A shadow on what lies behind, or the board's end is lost against the same wood.
                val reach = 36.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent), startY = depth, endY = depth + reach),
                    Offset(0f, depth), Size(size.width, reach),
                )
                drawContent()
                val strip = Size(size.width, depth)
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = if (top) 0.35f else 0.20f), endY = depth), size = strip)
                // The corner with the outer side is worn round, so it catches a soft light.
                val worn = 5.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (top) 0.10f else 0.25f), Color.Transparent), endY = worn),
                    size = Size(size.width, worn),
                )
                canvas.restoreToCount(saved)
            }
        },
    ) { Box(Modifier.fillMaxWidth().height(LidThickness)) { lid(if (top) LidPart.CutDown else LidPart.CutUp) } }
}

/**
 * The lower half's part of the round hole the logo sat in, cut through by the split: its curved wall,
 * and its floor [RecessDepth] below the board's surface, both in the same perspective as the board.
 * The upper half's part stays behind the logo. Drawn in two goes, as they differ in [material].
 */
@Composable
private fun Hollow(floor: Boolean, progress: () -> Float, recess: () -> Rect, material: @Composable () -> Unit) {
    val board = remember { Matrix() }
    val cut = remember { Matrix() }
    val bottom = remember { Matrix() }
    val values = remember { FloatArray(9) }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            val p = progress()
            val hole = recess()
            val r = hole.width / 2f
            val seam = kotlin.math.floor(size.height / 2f)
            val off = seam - hole.center.y
            if (p <= 0f || r <= abs(off)) return@drawWithContent
            val angle = p * Math.PI.toFloat() / 2f
            val thick = LidThickness.toPx()
            val deep = RecessDepth.toPx()
            board.setValues(values.also { hinge(it, size, top = false, angle, thick) })
            cut.setValues(values.also { cutFace(it, size, top = false, angle, thick, seam) })
            bottom.setValues(values.also { hinge(it, size, top = false, angle, thick, below = deep) })

            // The opening: the arc on the board's surface, then down the cut to the floor and across.
            val half = sqrt(r * r - off * off)
            val start = asin(off / r)
            val arc = FloatArray(2 * (ARC_STEPS + 1)) { i ->
                val a = start + (Math.PI.toFloat() - 2 * start) * (i / 2) / ARC_STEPS
                if (i % 2 == 0) hole.center.x + r * cos(a) else hole.center.y + r * sin(a)
            }
            board.mapPoints(arc)
            val ends = floatArrayOf(hole.center.x - half, deep, hole.center.x + half, deep)
            cut.mapPoints(ends)
            val opening = Path().apply {
                moveTo(arc[0], arc[1])
                for (i in 1..ARC_STEPS) lineTo(arc[2 * i], arc[2 * i + 1])
                lineTo(ends[0], ends[1]); lineTo(ends[2], ends[3]); close()
            }
            clipPath(opening) {
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    val saved = canvas.save()
                    if (!floor) {
                        // The wall faces up like the cut, so it is as bright; less where it curves up at the sides.
                        canvas.concat(board)
                        this@drawWithContent.drawContent()
                        val side = Color.Black.copy(alpha = 0.40f)
                        drawRect(Brush.horizontalGradient(
                            0f to side, 0.5f to Color.Transparent, 1f to side,
                            startX = hole.center.x - half, endX = hole.center.x + half,
                        ))
                    } else {
                        // The floor faces the same way as the board: the same light, a little less of it in the
                        // hole, and a soft shade in the corner with the wall.
                        canvas.concat(bottom)
                        clipPath(Path().apply { addOval(hole) }) {
                            this@drawWithContent.drawContent()
                            drawRect(Brush.radialGradient(
                                0f to Color.Black.copy(alpha = 0.25f), 0.88f to Color.Black.copy(alpha = 0.28f), 1f to Color.Black.copy(alpha = 0.50f),
                                center = hole.center, radius = r,
                            ))
                            drawRect(Color.Black.copy(alpha = LID_SHADE * p))
                        }
                    }
                    canvas.restoreToCount(saved)
                }
            }
        },
    ) { material() }
}

/**
 * Perspective matrix for the outer side of a board [depth] thick, hinged at the back of the top (or
 * bottom) screen edge and raised by [angle] radians. Unlike graphicsLayer's rotationX, whose
 * vanishing point is the hinge, this one looks at the middle of the screen, so the halves part from
 * the first frame instead of overlapping. The hinge being at the back, as on a real chest, the
 * board ends up entirely off the screen. [below] is how far under that side the plane lies, for the
 * floor of the hollow.
 */
internal fun hinge(out: FloatArray, size: Size, top: Boolean, angle: Float, depth: Float = 0f, below: Float = 0f) {
    val up = depth - below // From the hinge.
    val z0 = up * cos(angle) - depth
    if (top) project(out, size, -up * sin(angle), cos(angle), z0, sin(angle))
    else project(
        out, size, size.height * (1f - cos(angle)) + up * sin(angle), cos(angle),
        z0 + size.height * sin(angle), -sin(angle),
    )
}

/**
 * [LocalReliefLean] for pieces near the split on a board raised by [angle]. They stick out of the
 * board, so as it turns, perspective shifts their faces towards the hinge: the frame on the upper
 * half shows more of its lower side, the button on the lower half soon shows its upper side instead.
 */
internal fun reliefLean(top: Boolean, angle: Float): Float {
    // The way from the split to the eye, in screen heights, along the board and straight out of it.
    val dy = 0.5f - 0.5f * cos(angle)
    val dz = 1.5f - 0.5f * sin(angle)
    val along = dy * cos(angle) + dz * sin(angle)
    val out = dz * cos(angle) - dy * sin(angle)
    // Limited, as it grows without end when the board is seen edge-on, just before it is gone.
    val shift = if (out * MAX_SHIFT <= along) MAX_SHIFT else along / out
    // Closed, pieces are drawn as if seen from below, though the eye is in front of the middle. That
    // fades out as the boards start to turn, leaving the true perspective. More slowly on the upper
    // half, where both show the lower side, so its wall doesn't thin out and grow back.
    val t = (angle / if (top) TRUE_VIEW_TOP else TRUE_VIEW_BOTTOM).coerceAtMost(1f)
    val fromBelow = 1f - t * t * (3f - 2f * t)
    return if (top) fromBelow + shift else fromBelow - shift
}

/**
 * The same for the cut face of that board at [seam]: a strip whose y goes from 0 at the corner with
 * the outer side to [depth] at the inner one.
 */
internal fun cutFace(out: FloatArray, size: Size, top: Boolean, angle: Float, depth: Float, seam: Float) {
    val length = if (top) seam else size.height - seam
    // Distance from the hinge's edge of the screen, and height above it.
    val y = length * cos(angle) - depth * sin(angle)
    val z = length * sin(angle) + depth * (cos(angle) - 1f)
    if (top) project(out, size, y, sin(angle), z, -cos(angle))
    else project(out, size, size.height - y, -sin(angle), z, -cos(angle))
}

/** Matrix taking (x, v) on a plane at y = [y0] + [dy]·v, height [z0] + [dz]·v to the screen, seen from above its middle. */
private fun project(out: FloatArray, size: Size, y0: Float, dy: Float, z0: Float, dz: Float) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val eye = size.height * 1.5f
    val slope = -dz / eye
    val w0 = -z0 / eye // w = 1 + w0 + slope * v, which is 1 on the screen's plane
    out[0] = 1f; out[1] = cx * slope; out[2] = cx * w0
    out[3] = 0f; out[4] = dy + cy * slope; out[5] = y0 + cy * w0
    out[6] = 0f; out[7] = slope; out[8] = 1f + w0
}

/** Keeps the logo's place on the bare boards and reports it: the hole there is drawn by the animation. */
@Composable
internal fun LogoRecess(diameter: Dp) {
    val onPlaced = LocalOnRecessPlaced.current
    Box(Modifier.size(diameter).onPlaced { onPlaced(it.boundsInRoot()) })
}
