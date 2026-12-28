package app.passkeychest.ui

import android.Manifest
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.res.stringResource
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

    var hint by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(hint) { if (hint != null && hint != R.string.settings_qr_camera_failed) { delay(3_000); hint = null } }

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(R.string.settings_qr_title), wood) },
                    navigationIcon = { IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood) } },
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
                    stringResource(R.string.settings_qr_intro),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(horizontal = 6.dp).woodTextRelief(wood),
                )
                if (granted) {
                    ViewfinderFrame(wood, Modifier.fillMaxWidth().weight(1f)) {
                        CameraPreview(
                            Modifier.fillMaxSize(),
                            onError = { hint = R.string.settings_qr_camera_failed },
                        ) { text ->
                            if (Hybrid.isFidoLink(text)) { onLink(text); true }
                            else { hint = R.string.settings_qr_not_passkey; false }
                        }
                        ScanTarget(stringResource(hint ?: R.string.settings_qr_fit))
                    }
                } else if (askedOnce) {
                    Panel(wood) {
                        PanelText(stringResource(R.string.settings_qr_permission), wood)
                        val again = { request.launch(Manifest.permission.CAMERA) }
                        val settings = {
                            onLeaveApp()
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)))
                        }
                        val allow = stringResource(R.string.settings_qr_allow_camera)
                        val openSettings = stringResource(R.string.settings_qr_open_app_settings)
                        // Side by side, onto a second line only when they don't fit.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (wood != null) { WoodButton(allow, wood, again); WoodButton(openSettings, wood, settings) }
                            else {
                                FilledTonalButton(onClick = again, colors = deeperTonalColors()) { Text(allow) }
                                FilledTonalButton(onClick = settings, colors = deeperTonalColors()) { Text(openSettings) }
                            }
                        }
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
 * Holds the camera preview, which is shown unaltered. Wooden look: a carved baroque frame (see
 * [CarvedFrame]). Material look: rounded corners and an outline.
 */
@Composable
private fun ViewfinderFrame(wood: WoodPalette?, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    if (wood != null) {
        CarvedFrame(modifier, content)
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

/** A carved baroque frame around [content]; its ornaments hang a little over the picture. */
@Composable
private fun CarvedFrame(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        Box(Modifier.fillMaxSize().padding((BAROQUE_BAND - 1f).dp).clip(RectangleShape),
            contentAlignment = Alignment.Center, content = content)
        Box(Modifier.matchParentSize().baroqueFrame())
    }
}
