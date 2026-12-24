package app.passkeychest.ui

import android.Manifest
import android.graphics.RuntimeShader
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.passkeychest.R
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.hybrid.QrDecoder
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Reads the QR code a computer shows when a website offers "use a phone or tablet". Frames are
 * decoded on the device and never stored; the camera runs only while this screen is open.
 * [onLink] gets a validated `FIDO:/` code; anything else shows a hint and scanning continues.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QrScannerScreen(wood: WoodPalette?, onBack: () -> Unit, onLink: (String) -> Unit, onLeaveApp: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; askedOnce = true }
    LaunchedEffect(Unit) { if (!granted) request.launch(Manifest.permission.CAMERA) }

    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) { if (hint != null && !hint!!.startsWith("The camera")) { delay(3_000); hint = null } }

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle("Use on a computer", wood) },
                    navigationIcon = { IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, "Back", wood) } },
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Straight on the background, like the intro of the Credits screen. The column already
                // insets 10 dp, so 6 dp more lines the text up with titles at 16 dp.
                Text(
                    "Use this phone to sign in to a website on your computer, or to create a passkey there. " +
                        "On the computer, choose to use a phone, and the website shows a QR code. Point the " +
                        "camera below at it. When your phone asks, choose PasskeyChest.",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(horizontal = 6.dp).woodTextRelief(wood),
                )
                if (granted) {
                    ViewfinderFrame(wood, Modifier.fillMaxWidth().weight(1f)) {
                        CameraPreview(
                            Modifier.fillMaxSize(),
                            onError = { hint = "The camera couldn't be started on this device." },
                        ) { text ->
                            if (Hybrid.isFidoLink(text)) { onLink(text); true }
                            else { hint = "That isn't a passkey code. Scan the QR code shown by the website."; false }
                        }
                        ScanTarget(hint ?: "Fit the QR code inside the square")
                    }
                } else if (askedOnce) {
                    Panel(wood) {
                        PanelText("PasskeyChest needs the camera to read the code. It is used only on this screen; " +
                            "nothing is stored or sent.", wood)
                        val again = { request.launch(Manifest.permission.CAMERA) }
                        val settings = {
                            onLeaveApp()
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)))
                        }
                        if (wood != null) { WoodButton("Allow camera", wood, again); WoodButton("Open app settings", wood, settings) }
                        else { Button(onClick = again) { Text("Allow camera") }; Button(onClick = settings) { Text("Open app settings") } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Panel(wood: WoodPalette?, content: @Composable () -> Unit) {
    val inner = @Composable {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
    if (wood != null) Plank(seed = 61.3f, wood) { inner() }
    else Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) { inner() }
}

@Composable
private fun PanelText(text: String, wood: WoodPalette?) {
    val onPlank = wood?.onPlank()
    Text(
        text,
        style = onPlank?.style(MaterialTheme.typography.bodyMedium)
            ?: MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.woodTextRelief(onPlank),
    )
}

/** Back camera preview plus QR analysis. [onText] returns true to stop scanning (code accepted). */
@Composable
private fun CameraPreview(modifier: Modifier, onError: () -> Unit, onText: (String) -> Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // TextureView, not SurfaceView: the preview is clipped to the frame and has animated
            // marks drawn over it, which a separate SurfaceView layer handles poorly.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val done = AtomicBoolean(false)
        val lastRejected = AtomicReference<String?>(null)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = runCatching { providerFuture.get() }.getOrElse { onError(); return@addListener }
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { image ->
                image.use {
                    if (done.get()) return@use
                    val plane = it.planes[0]
                    val buffer = plane.buffer
                    val bytes = ByteArray(buffer.remaining()).also { b -> buffer.get(b) }
                    val text = QrDecoder.decode(bytes, plane.rowStride, it.width, it.height) ?: return@use
                    if (text == lastRejected.get()) return@use
                    ContextCompat.getMainExecutor(context).execute {
                        if (done.get()) return@execute
                        if (onText(text)) done.set(true) else lastRejected.set(text)
                    }
                }
            }
            // Back camera for a computer screen; a device with only a front camera still works.
            val selector = listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA)
                .firstOrNull { runCatching { provider.hasCamera(it) }.getOrDefault(false) }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, checkNotNull(selector) { "No camera" }, preview, analysis)
            }.onFailure { onError() }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
            executor.shutdown()
        }
    }
    AndroidView({ previewView }, modifier)
}

/**
 * Holds the camera preview, which is shown unaltered. Wooden look: a fabric-covered frame (see
 * [FabricFrame]). Material look: rounded corners and an outline.
 */
@Composable
private fun ViewfinderFrame(wood: WoodPalette?, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    if (wood != null) {
        FabricFrame(modifier, content)
    } else {
        val shape = RoundedCornerShape(28.dp)
        Box(
            modifier.clip(shape).border(2.dp, MaterialTheme.colorScheme.outline, shape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** Corner brackets marking where to put the code, a sweeping scan line, and a hint below. */
@Composable
private fun ScanTarget(hint: String) {
    val sweep by rememberInfiniteTransition(label = "scan").animateFloat(
        0.08f, 0.92f, infiniteRepeatable(tween(1_800, easing = LinearEasing), RepeatMode.Reverse), label = "line",
    )
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.68f
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Canvas(Modifier.size(side)) {
                val stroke = 4.dp.toPx(); val arm = size.minDimension * 0.18f; val r = 10.dp.toPx()
                // White on a dark outline, so the marks show on light and dark scenes alike.
                val white = Color.White.copy(alpha = 0.95f)
                val outline = Color.Black.copy(alpha = 0.45f)
                val style = Stroke(stroke, cap = StrokeCap.Round)
                val outlineStyle = Stroke(stroke + 3.dp.toPx(), cap = StrokeCap.Round)
                val w = size.width; val h = size.height
                for ((cx, cy, dx, dy) in listOf(
                    listOf(0f, 0f, 1f, 1f), listOf(w, 0f, -1f, 1f), listOf(0f, h, 1f, -1f), listOf(w, h, -1f, -1f),
                )) {
                    val path = Path().apply {
                        moveTo(cx, cy + dy * arm)
                        lineTo(cx, cy + dy * r)
                        quadraticTo(cx, cy, cx + dx * r, cy)
                        lineTo(cx + dx * arm, cy)
                    }
                    drawPath(path, outline, style = outlineStyle)
                    drawPath(path, white, style = style)
                }
                // A red laser line: a spindle, thickest in the middle and tapering to a point at
                // each end, with a soft glow and a bright core.
                val y = h * sweep
                val x0 = w * 0.06f; val x1 = w * 0.94f; val mid = (x0 + x1) / 2
                fun spindle(half: Float) = Path().apply {
                    moveTo(x0, y)
                    quadraticTo(mid, y - 2 * half, x1, y)
                    quadraticTo(mid, y + 2 * half, x0, y)
                    close()
                }
                val red = Color(0xFFFF2D2D)
                drawPath(spindle(5.dp.toPx()), red.copy(alpha = 0.25f))
                drawPath(spindle(2.6.dp.toPx()), red.copy(alpha = 0.95f))
                drawPath(spindle(0.8.dp.toPx()), Color(0xFFFFC4C4))
            }
            Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.6f)) {
                Text(hint, color = Color.White, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.widthIn(max = side + 40.dp).padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
    }
}

/**
 * An upholstered frame around [content]: a colourful tartan woven in a 2/2 twill, pulled over
 * padding (lit from the top left), with mitred seams and a stitched line along each edge.
 */
@Composable
private fun FabricFrame(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val band = 22.dp
    Box(
        modifier.drawBehind {
            for ((dy, grow, alpha) in listOf(Triple(5f, 3f, 0.14f), Triple(3.5f, 1.5f, 0.24f), Triple(2f, 0f, 0.4f))) {
                val g = grow.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = alpha), Offset(-g, dy.dp.toPx() - g),
                    Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(6.dp.toPx() + g))
            }
        },
    ) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(6.dp)).weave(FABRIC_AGSL, threadDp = 1.1f))
        Box(Modifier.fillMaxSize().padding(band).clip(RectangleShape), contentAlignment = Alignment.Center, content = content)
        Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(6.dp)).drawBehind {
                val b = band.toPx(); val w = size.width; val h = size.height
                // Padding: the cloth bulges between the outer edge and the picture, so each side is
                // shaded across its width (dark where it folds round the edges, lit on the crown).
                fun padding(from: Offset, to: Offset) = Brush.linearGradient(
                    0.00f to Color.Black.copy(alpha = 0.45f), 0.18f to Color.Black.copy(alpha = 0.05f),
                    0.42f to Color.White.copy(alpha = 0.16f), 0.70f to Color.Transparent,
                    1.00f to Color.Black.copy(alpha = 0.40f), start = from, end = to,
                )
                fun side(pts: List<Offset>) = Path().apply {
                    moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close()
                }
                val top = side(listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w - b, b), Offset(b, b)))
                val left = side(listOf(Offset(0f, 0f), Offset(b, b), Offset(b, h - b), Offset(0f, h)))
                val right = side(listOf(Offset(w, 0f), Offset(w, h), Offset(w - b, h - b), Offset(w - b, b)))
                val bottom = side(listOf(Offset(0f, h), Offset(b, h - b), Offset(w - b, h - b), Offset(w, h)))
                drawPath(top, padding(Offset(0f, 0f), Offset(0f, b))); drawPath(top, Color.White.copy(alpha = 0.06f))
                drawPath(left, padding(Offset(0f, 0f), Offset(b, 0f)))
                drawPath(right, padding(Offset(w, 0f), Offset(w - b, 0f))); drawPath(right, Color.Black.copy(alpha = 0.10f))
                drawPath(bottom, padding(Offset(0f, h), Offset(0f, h - b))); drawPath(bottom, Color.Black.copy(alpha = 0.16f))
                // Mitred seams: a crease, darker on one side and lit on the other.
                val px = 1.dp.toPx()
                for ((o, i) in listOf(
                    Offset(0f, 0f) to Offset(b, b), Offset(w, 0f) to Offset(w - b, b),
                    Offset(0f, h) to Offset(b, h - b), Offset(w, h) to Offset(w - b, h - b),
                )) {
                    drawLine(Color.Black.copy(alpha = 0.45f), o, i, strokeWidth = 1.5f * px)
                    drawLine(Color.White.copy(alpha = 0.18f), o + Offset(px, 0f), i + Offset(px, 0f), strokeWidth = px)
                }
                // Stitches: cream thread sinking into the cloth, a short shadow under each one.
                val stitch = PathEffect.dashPathEffect(floatArrayOf(4f * px, 3f * px))
                for (inset in listOf(4.5f * px, b - 5.5f * px)) {
                    val tl = Offset(inset, inset); val sz = Size(w - 2 * inset, h - 2 * inset)
                    drawRect(Color.Black.copy(alpha = 0.35f), tl + Offset(0.6f * px, 0.8f * px), sz,
                        style = Stroke(1.4f * px, pathEffect = stitch))
                    drawRect(Color(0xFFF3E7CC), tl, sz, style = Stroke(1.2f * px, pathEffect = stitch))
                }
                drawRect(Color.Black.copy(alpha = 0.5f), Offset(b, b), Size(w - 2 * b, h - 2 * b), style = Stroke(px))
            },
        )
    }
}

/** Fills the element with a woven-cloth shader; [threadDp] is the width of one thread. */
private fun Modifier.weave(source: String, threadDp: Float): Modifier = drawWithCache {
    val shader = RuntimeShader(source).apply { setFloatUniform("thread", threadDp.dp.toPx()) }
    val brush = ShaderBrush(shader)
    onDrawBehind { drawRect(brush) }
}

/** A tartan in a 2/2 twill: red, navy, green with a mustard and a cream line, the same sett both ways. */
private const val FABRIC_AGSL = """
uniform float thread;

half3 sett(float t) {
    float m = mod(t, 64.0);
    if (m < 16.0) return half3(0.70, 0.15, 0.18);   // red
    if (m < 22.0) return half3(0.12, 0.23, 0.37);   // navy
    if (m < 26.0) return half3(0.70, 0.15, 0.18);
    if (m < 38.0) return half3(0.18, 0.42, 0.25);   // green
    if (m < 40.0) return half3(0.88, 0.65, 0.15);   // mustard
    if (m < 52.0) return half3(0.18, 0.42, 0.25);
    if (m < 56.0) return half3(0.70, 0.15, 0.18);
    if (m < 62.0) return half3(0.12, 0.23, 0.37);
    return half3(0.95, 0.91, 0.80);                 // cream
}

half4 main(float2 p) {
    float2 q = p / thread;
    float2 i = floor(q);
    float2 f = fract(q);
    // 2/2 twill: the warp (vertical threads) lies on top in diagonal runs of two.
    bool warpUp = mod(i.x + i.y, 4.0) < 2.0;
    half3 c = warpUp ? sett(i.x) : sett(i.y);
    float across = warpUp ? f.x : f.y;
    float along = warpUp ? f.y : f.x;
    // Round threads: lighter on the crown, dark in the gaps; each float dips where it crosses under.
    float shade = 0.62 + 0.45 * sin(3.14159 * across);
    shade *= 0.88 + 0.12 * sin(3.14159 * along);
    float fuzz = fract(sin(dot(i, float2(12.9898, 78.233))) * 43758.5453);
    shade *= 0.93 + 0.10 * fuzz;
    return half4(c * shade, 1.0);
}
"""

