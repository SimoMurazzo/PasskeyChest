package app.passkeychest.ui

import android.graphics.Matrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A heavy lid: slow to start moving, then swings and settles. */
private val LidEasing = CubicBezierEasing(0.55f, 0f, 0.35f, 1f)
private const val OPEN_MILLIS = 1000
/** Lets the biometric prompt leave the screen and the list load before the lid moves. */
private const val OPEN_DELAY_MILLIS = 200
/** How dark the lid gets as it turns away from the light. */
private const val LID_SHADE = 0.55f

/** What to draw of the lock screen: the lid's halves are cut from [Board], the [Logo] stays whole. */
internal enum class LidPart { All, Board, Logo }

/**
 * Shows [content] and, each time the app goes from locked to unlocked, opens the [lid] (the lock
 * screen) over it like a chest: split across the middle, each half swings towards the viewer on a
 * hinge at the top or bottom edge. The logo isn't cut: it is fixed to the top half like a clasp and
 * overhangs the split. With system animations off, the lid just disappears.
 */
@Composable
internal fun ChestOpening(unlocked: Boolean, lid: @Composable (LidPart) -> Unit, content: @Composable () -> Unit) {
    // Starts open if already unlocked, so rotating the screen doesn't replay the animation.
    var closed by remember { mutableStateOf(!unlocked) }
    val progress = remember { Animatable(0f) }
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
            LidHalf(top = false, { progress.value }, lid)
            LidHalf(top = true, { progress.value }, lid)
        }
    }
}

@Composable
private fun LidHalf(top: Boolean, progress: () -> Float, lid: @Composable (LidPart) -> Unit) {
    val matrix = remember { Matrix() }
    val values = remember { FloatArray(9) }
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                matrix.setValues(values.also { hinge(it, size, top, progress() * Math.PI.toFloat() / 2f) })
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
                    // Turning away from the light, then the board's dark edge along the split.
                    drawRect(Color.Black.copy(alpha = LID_SHADE * p))
                    val edge = 14.dp.toPx()
                    val from = if (top) seam - edge else seam + edge
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f * (p * 8f).coerceAtMost(1f))),
                            startY = from, endY = seam,
                        ),
                        topLeft = Offset(0f, minOf(from, seam)), size = Size(size.width, edge),
                    )
                }
            }
            // Drawn once and reused: only the matrix and the shading change per frame.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) { lid(LidPart.Board) }
        if (top) Box(Modifier
            .fillMaxSize()
            // Offscreen, so the shade darkens only the logo's own pixels.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Color.Black.copy(alpha = LID_SHADE * progress()), blendMode = BlendMode.SrcAtop)
            },
        ) { lid(LidPart.Logo) }
    }
}

/**
 * Perspective matrix for a board hinged at the top (or bottom) screen edge and raised by [angle]
 * radians. Unlike graphicsLayer's rotationX, whose vanishing point is the hinge, this one looks at
 * the middle of the screen, so the halves part from the first frame instead of overlapping.
 */
internal fun hinge(out: FloatArray, size: Size, top: Boolean, angle: Float) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val y0 = if (top) 0f else size.height
    val eye = size.height * 1.5f
    val slope = (if (top) -1f else 1f) * sin(angle) / eye
    val w0 = -slope * y0 // w = 1 + w0 + slope * y, which is 1 at the hinge
    out[0] = 1f; out[1] = cx * slope; out[2] = cx * w0
    out[3] = 0f; out[4] = cy * slope + cos(angle); out[5] = cy * w0 + y0 * (1f - cos(angle))
    out[6] = 0f; out[7] = slope; out[8] = 1f + w0
}

/** A round hollow carved into the boards, [diameter] wide like the logo that covers it. */
@Composable
internal fun LogoRecess(diameter: Dp) {
    Box(Modifier.size(diameter).drawBehind {
        // A hair smaller than the logo, so nothing peeks out around it while the chest is closed.
        val r = size.minDimension / 2f - 1.dp.toPx()
        // The floor lies deeper, so darker, most of all against the wall; the grain shows through.
        drawCircle(
            Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.4f), 0.85f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.8f),
                center = center, radius = r,
            ),
            r,
        )
        // Lit from above: the lower rim catches the light.
        val rim = 1.5.dp.toPx()
        drawCircle(
            Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.White.copy(alpha = 0.45f), startY = center.y - r, endY = center.y + r),
            r - rim / 2f, style = Stroke(rim),
        )
    })
}
