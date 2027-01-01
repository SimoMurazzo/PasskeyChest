package app.passkeychest.ui

import android.graphics.RuntimeShader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.painterResource
import android.graphics.RenderEffect as AndroidRenderEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.graphics.shadow.Shadow as DropShadow
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin


@Immutable
data class WoodPalette(
    val plankLight: Color, val plankDark: Color,
    /** Text on wood (planks and the background behind them); also used for icons. */
    val text: Color, val textSecondary: Color,
    val brassHighlight: Color, val brass: Color, val brassShadow: Color, val brassEdge: Color,
    /** Light: a warm scorch halo (pyrography). Dark: a shadow below, like an engraved inlay. */
    val textShadow: Shadow,
    /** Dark version: polished-brass gradients for text; null means plain [text] colours. */
    val textBrush: Brush? = null,
    val textSecondaryBrush: Brush? = null,
    /** Switches: burnt (light version) or brass (dark version). */
    val switchOnTrack: Color, val switchOnThumb: Color,
    val switchOffTrack: Color, val switchOffThumb: Color, val switchBorder: Color,
    /** Metal parts (icons, switches, buttons) are brass; false means they are burnt in too. */
    val metalIsBrass: Boolean = false,
    /** Plank faces, lighter than the wood behind them (defaults: slightly brightened [plankLight]/[plankDark]). */
    val plankFaceLight: Color = plankLight.brighter(1.08f),
    val plankFaceDark: Color = plankDark.brighter(1.08f),
    /** Grain strength on plank faces; lower keeps grain lines from cutting through text. */
    val plankGrain: Float = 0.8f,
    /** Planks are cracked and worn, their nails rusty and the metal tarnished. */
    val aged: Boolean = false,
)

/**
 * Text "on the wood": burnt in (light version) or pale polished brass (dark version). Use it as a
 * Text's style without passing a colour, which would replace the brass gradient.
 */
fun WoodPalette.style(base: TextStyle, secondary: Boolean = false, alpha: Float = 1f): TextStyle {
    val brush = if (secondary) textSecondaryBrush else textBrush
    // Gradient text gets no TextStyle shadow: Android paints it with the gradient too, which gave a
    // pale glow. Its dark shadow comes from Modifier.woodTextRelief instead.
    return if (brush != null) base.copy(brush = brush, alpha = alpha, shadow = null)
    else base.copy(color = (if (secondary) textSecondary else text).copy(alpha = alpha), shadow = textShadow)
}

/** Old walnut. */
private val DarkWood = WoodPalette(
    plankLight = Color(0xFF6B4529), plankDark = Color(0xFF2A180C),
    // Pale polished brass: bright top and bottom, a slightly deeper band in the middle.
    text = Color(0xFFF4DE9C), textSecondary = Color(0xFFDCC07A),
    // Same pale polished brass as the text; the shadow and edge keep enough depth for relief.
    brassHighlight = Color(0xFFFFF6D6), brass = Color(0xFFF0D48A), brassShadow = Color(0xFFB8924A), brassEdge = Color(0xFF6E5220),
    // Raised brass letters: a firm drop shadow below, and a gradient with a deeper middle band so
    // each letter reads as rounded metal.
    textShadow = Shadow(Color.Black.copy(alpha = 0.92f), Offset(0f, 2.5f), 3f),
    textBrush = Brush.verticalGradient(listOf(Color(0xFFFFFBE8), Color(0xFFE9C66E), Color(0xFFFFF0C4))),
    textSecondaryBrush = Brush.verticalGradient(listOf(Color(0xFFF7EAC0), Color(0xFFD2AE5C), Color(0xFFEBD49A))),
    switchOnTrack = Color(0xFFF0D48A), switchOnThumb = Color(0xFF2A180C),
    switchOffTrack = Color(0x40000000), switchOffThumb = Color(0xFFF0D48A), switchBorder = Color(0xFFF0D48A),
    metalIsBrass = true,
    // Pale aged oak for the planks, so burnt text has a light base, set into the dark walnut.
    plankFaceLight = Color(0xFFD8AD74), plankFaceDark = Color(0xFF8A5A2E),
    plankGrain = 0.55f,
)

/** The wooden chest look: always the dark walnut version. */
fun woodPalette(): WoodPalette = DarkWood

/**
 * Text on the (brightened) walnut planks is pyrographed: burnt dark brown with a soft scorch halo.
 * Metal parts stay brass. Text on the darker background wood keeps the brass text, which is
 * readable there.
 */
private val DarkWoodPlankText = DarkWood.copy(
    text = Color(0xFF0E0501), textSecondary = Color(0xFF1E0C03),
    textShadow = Shadow(Color(0x80663008), Offset.Zero, 4f),
    textBrush = null, textSecondaryBrush = null,
)

/** Wood left out for a century: silver-grey boards and brass that was never polished. */
private val AgedWood = DarkWood.copy(
    plankFaceLight = Color(0xFFBDB2A0), plankFaceDark = Color(0xFF665B4E),
    plankGrain = 0.75f,
    brassHighlight = Color(0xFFBBA578), brass = Color(0xFF8C7446), brassShadow = Color(0xFF57452A), brassEdge = Color(0xFF35291A),
    aged = true,
)

/** Burnt text on the grey boards, with a fainter halo: a brown one looks like dirt there. */
private val AgedWoodPlankText = AgedWood.copy(
    text = Color(0xFF0B0502), textSecondary = Color(0xFF170D07),
    textShadow = Shadow(Color(0x59D8CDBA), Offset.Zero, 5f),
    textBrush = null, textSecondaryBrush = null,
)

/** The same look for things out of use: the passkeys their site no longer accepts. */
fun WoodPalette.aged(): WoodPalette = if (this == DarkWood) AgedWood else this

/** The palette for text and controls on a plank. */
fun WoodPalette.onPlank(): WoodPalette = when (this) {
    DarkWood -> DarkWoodPlankText
    AgedWood -> AgedWoodPlankText
    else -> this
}

/**
 * Procedural wood grain (AGSL). Coordinates are in "units" of [scale] px, so the grain looks the
 * same on every screen density. Growth rings run along x with slow fbm warping; fibres and pores
 * are noise stretched along the grain; an optional knot bends the rings around a dark core;
 * edges darken with a little irregular wear. With [age], the board is bleached in patches, split from
 * its ends, wormholed and stained by its rusty nails.
 */
private const val WOOD_AGSL = """
uniform float2 size;
uniform float scale;
uniform float seed;
uniform float4 light;
uniform float4 dark;
uniform float contrast;
uniform float edge;
uniform float knot;
uniform float age;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// Lattice points are wrapped to [0, 256) before hashing. With large coordinates the GPU's float
// precision made neighbouring cells hash the shared corner differently, which drew visible seams.
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * (3.0 - 2.0 * f);
    float2 i0 = mod(i, 256.0);
    float2 i1 = mod(i + 1.0, 256.0);
    float a = hash(i0);
    float b = hash(float2(i1.x, i0.y));
    float c = hash(float2(i0.x, i1.y));
    float d = hash(i1);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm4(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) { v += a * noise(p); p *= 2.03; a *= 0.5; }
    return v;
}

float fbm3(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) { v += a * noise(p); p *= 2.03; a *= 0.5; }
    return v;
}

// Splits run in from the ends and stay clear of the middle, where the text is.
float3 weather(float3 col, float2 fc, float2 off) {
    float2 q = fc / scale;
    float2 s = size / scale;
    float2 p = q + off;

    // Brown is left where the weather didn't reach, and grime in the pores.
    float patch1 = fbm3(p * float2(0.05, 0.16) + 31.0);
    col = mix(col, col * float3(0.98, 0.80, 0.60), smoothstep(0.46, 0.70, patch1) * 0.75);
    float dirt = fbm4(p * float2(0.10, 0.55) + 77.0);
    float side = max(1.0 - smoothstep(14.0, 22.0, q.x), smoothstep(s.x - 34.0, s.x - 22.0, q.x));
    col *= 1.0 - mix(0.13, 0.38, side) * smoothstep(0.50, 0.75, dirt);
    float hair = noise(p * float2(0.07, 4.5) + 13.0);
    col *= 1.0 - 0.30 * smoothstep(0.80, 0.93, hair);

    for (int i = 0; i < 6; i++) {
        float n = float(i);
        float h1 = hash(off + float2(n * 3.7, 1.3));
        float h2 = hash(off + float2(n * 5.1, 8.9));
        bool left = mod(n, 2.0) < 0.5;
        float x = left ? q.x : s.x - q.x;
        float len = left ? 7.0 + 13.0 * h2 : 9.0 + 20.0 * h2;
        float y = s.y * (0.14 + 0.72 * (floor(n / 2.0) + h1) / 3.0)
            + (noise(float2(p.x * 0.16, n * 9.0)) - 0.5) * 2.2 + (noise(float2(p.x * 1.1, n * 4.0)) - 0.5) * 0.35;
        float w = (0.16 + 0.34 * h1) * clamp(1.0 - x / len, 0.0, 1.0);
        float dy = q.y - y;
        float open = (1.0 - smoothstep(w * 0.6, w + 0.12, abs(dy))) * smoothstep(0.0, 0.12, w);
        float lip = (1.0 - smoothstep(0.0, 0.28, abs(dy - w - 0.22))) * smoothstep(0.02, 0.15, w);
        col = mix(col, col * 1.28, lip * 0.7);
        col = mix(col, float3(0.055, 0.040, 0.030), open * 0.94);
    }

    float2 cell = floor(p / 5.0);
    float2 hole = (cell + 0.25 + 0.5 * float2(hash(cell + 2.1), hash(cell + 6.4))) * 5.0;
    float isHole = step(0.87, hash(cell + 11.7)) * max(step(q.x, 20.0), step(s.x - 24.0, q.x));
    float hd = length(p - hole);
    float hr = 0.20 + 0.16 * hash(cell + 4.2);
    col = mix(col, float3(0.06, 0.04, 0.03), isHole * (1.0 - smoothstep(hr, hr + 0.14, hd)) * 0.9);

    // Rust from the nails, which are 7 dp from the sides and 9 dp from the top and bottom.
    float2 c = float2(min(q.x, s.x - q.x) - 1.75, min(q.y, s.y - q.y) - 2.25);
    float rust = exp(-(c.x * c.x * 0.16 + c.y * c.y * 0.75)) * (0.55 + 0.75 * noise(p * float2(0.5, 2.2)));
    return mix(col, float3(0.33, 0.14, 0.05), clamp(rust, 0.0, 0.85));
}

half4 main(float2 fc) {
    float2 off = float2(fract(seed * 0.1731), fract(seed * 0.3117)) * 500.0;
    float2 p = fc / scale + off;

    float2 k = float2(size.x / scale * (0.3 + 0.5 * fract(seed * 7.13)),
                      size.y / scale * (0.3 + 0.4 * fract(seed * 3.71))) + off;
    float2 d = (p - k) * float2(0.45, 1.0);
    float kd2 = dot(d, d);
    float bend = knot * 1.6 / (1.0 + kd2 * 0.35);

    float warp = fbm4(p * float2(0.012, 0.06)) * 3.2 + noise(p * float2(0.05, 0.4)) * 0.35;
    float r = fract(p.y * 0.30 + warp + bend);
    float late = smoothstep(0.70, 0.93, r) * (1.0 - smoothstep(0.93, 1.0, r));
    float fib = noise(p * float2(0.06, 7.0));
    float pores = noise(p * float2(0.35, 22.0));
    float tone = fbm3(p * float2(0.015, 0.1));
    float g = late * 0.6 + (fib - 0.5) * 0.5 + (pores - 0.5) * 0.18 + (tone - 0.5) * 0.5;
    float t = clamp(0.35 + g * contrast, 0.0, 1.0);
    t = clamp(t + knot * 0.9 * exp(-kd2 * 1.5), 0.0, 1.0);
    float3 col = mix(light.rgb, dark.rgb, t);

    if (age > 0.0) col = weather(col, fc, off);

    float2 e2 = min(fc, size - fc);
    float e = min(e2.x, e2.y * 1.6);
    float wear = noise(p * 0.15) * scale;
    float shade = mix(1.0 - edge, 1.0, smoothstep(0.0, scale * 1.2 + wear, e));
    return half4(half3(col * shade), 1.0);
}
"""

/**
 * Fills the element with wood. Rendered into its own cached layer, so scrolling moves a texture
 * instead of re-running the shader every frame.
 */
fun Modifier.wood(
    seed: Float,
    light: Color,
    dark: Color,
    contrast: Float,
    edge: Float = 0f,
    knot: Boolean = false,
    aged: Boolean = false,
    unitDp: Float = 4f,
): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val shader = RuntimeShader(WOOD_AGSL).apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("scale", unitDp.dp.toPx())
            setFloatUniform("seed", seed)
            setFloatUniform("light", light.red, light.green, light.blue, 1f)
            setFloatUniform("dark", dark.red, dark.green, dark.blue, 1f)
            setFloatUniform("contrast", contrast)
            setFloatUniform("edge", edge)
            setFloatUniform("knot", if (knot) 1f else 0f)
            setFloatUniform("age", if (aged) 1f else 0f)
        }
        val brush = ShaderBrush(shader)
        onDrawBehind { drawRect(brush) }
    }

/** The wood behind the planks: the same wood, slightly calmer grain. */
fun Modifier.chestInterior(p: WoodPalette) = wood(seed = 3f, light = p.plankLight, dark = p.plankDark, contrast = 0.65f)

/** Title bar drawn straight on the wood. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun woodTopBarColors(p: WoodPalette?): TopAppBarColors =
    if (p == null) TopAppBarDefaults.topAppBarColors()
    else TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        titleContentColor = p.text,
        navigationIconContentColor = p.text,
        actionIconContentColor = p.text,
    )

/**
 * A switch for the wooden look, drawn by hand because Material's switch only takes flat colours.
 * Dark version: a groove with a brass rim, filled with brass when on, and a raised brass knob.
 * Light version: pyrographed, a burnt outline that is burnt in when on, with a pale-wood knob.
 * Visual only (like a Switch with onCheckedChange = null): the row around it handles clicks.
 */
@Composable
fun WoodSwitch(checked: Boolean, p: WoodPalette, enabled: Boolean = true) {
    val t by animateFloatAsState(if (checked) 1f else 0f, label = "woodSwitch")
    val brass = p.metalIsBrass
    Canvas(Modifier.size(52.dp, 32.dp).fadedWithRelief(if (enabled) 1f else 0.38f)) {
        val w = size.width
        val h = size.height
        val r = h / 2
        val dp1 = 1.dp.toPx()
        if (brass) {
            raised(Offset.Zero, size, r, ICON_DEPTH_DP * dp1, p.brassWallTop, p.brassWallFoot) {
                drawRoundRect(Color.Black.copy(alpha = 0.55f), cornerRadius = CornerRadius(r))
                drawRoundRect(Brush.verticalGradient(listOf(p.brassShadow, p.brass, p.brassHighlight)), cornerRadius = CornerRadius(r), alpha = t)
                // Concave groove: shadow under the upper edge, a little light on the lower one.
                drawRoundRect(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.5f to Color.Transparent, 0.85f to Color.Transparent, 1f to Color.White.copy(alpha = 0.25f)),
                    cornerRadius = CornerRadius(r),
                )
                val sw = 2f * dp1
                drawRoundRect(
                    Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), Offset.Zero, Offset(w, h)),
                    topLeft = Offset(sw / 2, sw / 2), size = Size(w - sw, h - sw), cornerRadius = CornerRadius(r - sw / 2), style = Stroke(sw),
                )
            }
        } else {
            // Pyrography: a faint scorch inside, then (when on) the burnt-in fill, then the burnt
            // outline with a soft halo made of widening, fading strokes.
            val scorch = p.textShadow.color.copy(alpha = 1f)
            drawRoundRect(scorch.copy(alpha = 0.10f), cornerRadius = CornerRadius(r))
            drawRoundRect(
                Brush.verticalGradient(listOf(p.switchOnTrack.copy(alpha = 0.78f), p.switchOnTrack, p.switchOnTrack.copy(alpha = 0.78f))),
                cornerRadius = CornerRadius(r), alpha = t,
            )
            val core = 2f * dp1
            for ((width, alpha) in listOf(4.5f to 0.08f, 3f to 0.16f)) {
                val sw = width * dp1
                drawRoundRect(
                    scorch.copy(alpha = alpha), topLeft = Offset(core / 2, core / 2), size = Size(w - core, h - core),
                    cornerRadius = CornerRadius(r - core / 2), style = Stroke(sw),
                )
            }
            drawRoundRect(
                p.switchBorder, topLeft = Offset(core / 2, core / 2), size = Size(w - core, h - core),
                cornerRadius = CornerRadius(r - core / 2), style = Stroke(core),
            )
        }
        val tr = (8f + 4f * t) * dp1
        val c = Offset(r + (w - 2 * r) * t, h / 2)
        if (brass) {
            // Rises from the middle of the groove, up through the rim.
            raised(c - Offset(tr, tr), Size(2 * tr, 2 * tr), tr, ICON_DEPTH_DP * dp1, p.brassWallTop, p.brassWallFoot) {
                drawCircle(Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), c - Offset(tr, tr), c + Offset(tr, tr)), tr, c)
                drawCircle(
                    Brush.sweepGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent, Color.White.copy(alpha = 0.2f),
                            Color.Transparent, Color.White.copy(alpha = 0.3f), Color.Transparent),
                        c,
                    ),
                    tr, c,
                )
                // Domed: a soft highlight spot up-left, a darker lower rim.
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), center = c - Offset(tr * 0.35f, tr * 0.4f), radius = tr * 0.6f),
                    tr, c,
                )
                drawCircle(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f), startY = c.y - tr, endY = c.y + tr),
                    tr, c,
                )
            }
        } else {
            val scorch = p.textShadow.color.copy(alpha = 1f)
            // Halo around the knob, then the knob: a burnt dot when off; when on, a disc of pale,
            // unburnt wood whose edge is scorched toward a burnt outline.
            for ((extra, alpha) in listOf(1.5f to 0.1f, 0.75f to 0.18f)) drawCircle(scorch.copy(alpha = alpha), tr + extra * dp1, c)
            drawCircle(
                Brush.radialGradient(
                    0f to lerp(p.switchOffThumb, p.switchOnThumb, t),
                    0.6f to lerp(p.switchOffThumb, p.switchOnThumb, t),
                    1f to lerp(p.switchOffThumb, scorch, t),
                    center = c, radius = tr,
                ),
                tr, c,
            )
            drawCircle(p.switchBorder, tr - 0.6f * dp1, c, style = Stroke(1.2f * dp1))
        }
    }
}

/**
 * A button for the wooden look. Dark version: a raised brass plate like the frames, with the
 * label engraved into it. Light version: burnt in (solid burnt brown with pale-wood text).
 */
@Composable
fun WoodButton(label: String, p: WoodPalette, onClick: () -> Unit) {
    if (!p.metalIsBrass) {
        Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = p.switchOnTrack, contentColor = p.switchOnThumb)) {
            Text(label)
        }
        return
    }
    val shape = RoundedCornerShape(50)
    val lean = LocalReliefLean.current
    val depth = (ICON_DEPTH_DP * BUTTON_SCALE).dp
    Box(
        Modifier
            // Room for the side wall, which is below the plate.
            .padding(bottom = depth)
            .drawBehind {
                raised(
                    Offset.Zero, size, size.height / 2, depth.toPx(), p.brassWallTop, p.brassWallFoot,
                    unit = BUTTON_SCALE.dp.toPx(), lift = 0f, lean = lean(),
                )
            }
            .graphicsLayer { translationY = depth.toPx() * (1f - lean()) }
            .clip(shape)
            .drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), Offset.Zero, Offset(size.width, size.height)), cornerRadius = r)
                // Convex (pillow) shading: lit from above, darker underneath.
                drawRoundRect(
                    Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f)),
                    cornerRadius = r,
                )
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent, Color.White.copy(alpha = 0.15f), Color.Transparent),
                    ),
                    cornerRadius = r,
                )
                // The upper rim catches the light; below, the side wall is the dark edge.
                val bevel = 1.5.dp.toPx()
                drawRoundRect(
                    Brush.verticalGradient(0f to Color.White.copy(alpha = 0.75f), 0.5f to Color.Transparent),
                    topLeft = Offset(bevel / 2, bevel / 2), size = Size(size.width - bevel, size.height - bevel),
                    cornerRadius = CornerRadius(r.x - bevel / 2), style = Stroke(bevel),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            // The face is 40 dp tall with 24 dp beside the label, like Material's buttons.
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Engraved: dark letters with a light edge below.
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(
                color = p.brassEdge,
                shadow = Shadow(Color.White.copy(alpha = 0.6f), Offset(0f, 1.6f), 0.5f),
            ),
        )
    }
}

/** The most icons and the pictures in a passkey row (site avatar, its frame, the atom or chip) grow with the phone's text size. */
internal const val PICTURE_MAX_SCALE = 1.5f

/**
 * How much icons and the pictures in a passkey row are enlarged: along with the phone's text size,
 * up to [PICTURE_MAX_SCALE], so they stay in proportion to the text without taking its width.
 */
@Composable
internal fun pictureScale(): Float = LocalDensity.current.fontScale.coerceIn(1f, PICTURE_MAX_SCALE)

/**
 * An icon in a top bar, drawn larger than the standard 24 dp inside the same 48 dp button so the
 * bar keeps its height: 28 dp for the settings cog and the back arrows alike. With a larger text
 * size it is as big as the other icons once they pass 28 dp, so it stays inside the button's
 * round clip.
 */
@Composable
fun TopBarIcon(@DrawableRes id: Int, contentDescription: String?, p: WoodPalette?) {
    val scale = (28f / (24f * pictureScale())).coerceAtLeast(1f)
    Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
        // Enlarging it would thicken the wall as well.
        WoodIcon(id, contentDescription, p, depthDp = ICON_DEPTH_DP / scale)
    }
}

/**
 * An icon for the wooden look: burnt in with a scorch halo (light version), or a raised brass
 * piece like the frames (dark version). Plain [Icon] when [p] is null. It grows with the phone's
 * text size ([pictureScale]); its brass wall and shadows keep their thickness.
 */
@Composable
fun WoodIcon(@DrawableRes id: Int, contentDescription: String?, p: WoodPalette?, secondary: Boolean = false, alpha: Float = 1f, depthDp: Float = ICON_DEPTH_DP) {
    val painter = painterResource(id)
    val iconSize = Modifier.size(24.dp * pictureScale())
    if (p == null) {
        Icon(painter, contentDescription, tint = LocalContentColor.current.copy(alpha = alpha), modifier = iconSize)
        return
    }
    if (!p.metalIsBrass) {
        // Pyrography: burnt in, with the same scorch halo as the text.
        val shadow = p.textShadow
        Box(Modifier.alpha(alpha)) {
            Icon(
                painter, null, tint = shadow.color,
                modifier = iconSize.graphicsLayer {
                    renderEffect = BlurEffect(shadow.blurRadius, shadow.blurRadius, TileMode.Decal)
                },
            )
            Icon(painter, contentDescription, tint = if (secondary) p.textSecondary else p.text, modifier = iconSize)
        }
        return
    }
    // Brass in relief the same way as the frames and switch knobs: shading only *inside* the
    // silhouette (gradient, sheen, a highlight spot and a darker lower part) plus a two-layer
    // shadow beneath. No bevel bands, which distorted the edges at 24 dp. The thickness is a side wall
    // below the face, in darker brass, and the shadows start right at its foot: any gap or offset
    // there makes the icon float above the wood instead of standing on it; half of it is above the middle, so the icon stays centred.
    val d = with(LocalDensity.current) { 1.dp.toPx() }
    val depth = d * depthDp
    Box(Modifier.alpha(alpha)) {
        Icon(
            painter, null, tint = Color.Black.copy(alpha = 0.5f),
            modifier = iconSize.graphicsLayer {
                translationX = d * 0.4f
                translationY = d * 1.3f + depth / 2
                renderEffect = BlurEffect(d * 1.4f, d * 1.4f, TileMode.Decal)
            },
        )
        Icon(
            painter, null, tint = Color.Black.copy(alpha = 0.8f),
            modifier = iconSize.graphicsLayer {
                translationY = d * 0.4f + depth / 2
                renderEffect = BlurEffect(d * 0.5f, d * 0.5f, TileMode.Decal)
            },
        )
        Box(Modifier.matchParentSize().drawBehind {
            extrude(depth) { t ->
                with(painter) { draw(this@drawBehind.size, colorFilter = ColorFilter.tint(lerp(p.brassWallTop, p.brassWallFoot, t))) }
            }
        })
        Icon(
            painter, contentDescription, tint = Color.White,
            modifier = iconSize
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; translationY = -depth / 2 }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), Offset.Zero, Offset(size.width, size.height)),
                        blendMode = BlendMode.SrcIn,
                    )
                    drawRect(
                        Brush.sweepGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent, Color.White.copy(alpha = 0.2f),
                                Color.Transparent, Color.White.copy(alpha = 0.3f), Color.Transparent),
                            center,
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                    // Domed, like the switch knobs: highlight spot up-left, darker lower part.
                    drawRect(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.85f), Color.Transparent),
                            center = Offset(size.width * 0.3f, size.height * 0.25f), radius = size.minDimension * 0.55f,
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                    drawRect(
                        Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.15f)),
                        blendMode = BlendMode.SrcAtop,
                    )
                },
        )
    }
}

/** How thick the metal pieces (icons, frames, switches) are. */
internal const val ICON_DEPTH_DP = 2.9f
private const val PLANK_DEPTH_DP = 3f
/** Buttons are as thick as the lock screen's big frame: this many times the other pieces, shadow included. */
private const val BUTTON_SCALE = 1.9f
/** Thinner than the metal pieces: a thicker wall would fill the gaps in small letters. */
private const val TEXT_DEPTH_DP = 1f

/** Side wall of brass pieces, from just under the face down to the foot. */
private val WoodPalette.brassWallTop get() = lerp(brassShadow, brassEdge, 0.80f)
private val WoodPalette.brassWallFoot get() = lerp(brassEdge, Color.Black, 0.45f)

/**
 * How far a raised piece's face sits above its foot on the screen, relative to its thickness: 1 as
 * seen normally. The opening chest changes it as its boards turn, down to negative values, where the
 * upper side of the piece is seen instead of the lower one. Read while drawing.
 */
internal val LocalReliefLean = staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * Side wall of a metal shape [depth] px thick, centred on its place: [silhouette] drawn from the foot
 * (1) up to the face (0) in half-pixel steps, close enough to leave a smooth wall without ridges.
 * [lean]: see [LocalReliefLean].
 */
internal inline fun DrawScope.extrude(depth: Float, lean: Float = 1f, silhouette: DrawScope.(Float) -> Unit) {
    val steps = kotlin.math.ceil(depth * 2f * kotlin.math.abs(lean)).toInt().coerceAtLeast(1)
    for (i in steps downTo 0) {
        val t = i / steps.toFloat()
        translate(top = depth / 2 - depth * (1f - t) * lean) { silhouette(t) }
    }
}

/**
 * A solid piece standing on the surface, the one relief used everywhere: a side wall [depth] px
 * high, a tight and a soft shadow that start right at its foot, and [face] on top. The shape is a
 * rounded rectangle, or a disc when [corner] is half its size. [lift] is how much of the wall goes
 * above the shape's place: 0.5 keeps the piece centred, 0 leaves the face exactly there. [unit] is
 * the shadow's scale, 1 dp for a normal piece. [lean]: see [LocalReliefLean]; the foot stays in place.
 */
internal fun DrawScope.raised(
    topLeft: Offset, size: Size, corner: Float, depth: Float, wallTop: Color, wallFoot: Color,
    unit: Float = 1.dp.toPx(), lift: Float = 0.5f, lean: Float = 1f, face: DrawScope.() -> Unit = {},
) = translate(top = depth * (0.5f - lift)) {
    blurredShape(0.5f, topLeft + Offset(unit * 0.4f, unit * 1.3f + depth / 2), size, corner, unit * 1.4f)
    blurredShape(0.8f, topLeft + Offset(0f, unit * 0.4f + depth / 2), size, corner, unit * 0.5f)
    // An upper side faces the light: the same colours, brighter.
    val light = if (lean < 0f) 1.7f else 1f
    fun lit(c: Color) = Color((c.red * light).coerceAtMost(1f), (c.green * light).coerceAtMost(1f), (c.blue * light).coerceAtMost(1f))
    val top = lit(wallTop)
    val foot = lit(wallFoot)
    extrude(depth, lean) { t -> drawRoundRect(lerp(top, foot, t), topLeft, size, CornerRadius(corner)) }
    translate(top = depth / 2 - depth * lean) { face() }
}

private fun DrawScope.blurredShape(alpha: Float, topLeft: Offset, size: Size, corner: Float, blur: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.Black.copy(alpha = alpha).toArgb()
        maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    drawContext.canvas.nativeCanvas.drawRoundRect(
        topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height, corner, corner, paint,
    )
}

/** More contrast and less blue: the shaded parts of silver go dark first, the raised ones stay worn bright. */
private val TARNISH = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    1.22f, 0f, 0f, 0f, -92f,
    0f, 1.21f, 0f, 0f, -95f,
    0f, 0f, 1.17f, 0f, -96f,
    0f, 0f, 0f, 1f, 0f,
)))

private data class Spot(val x: Float, val y: Float, val radius: Float, val color: Color)

/** Places and sizes are fractions of the mark. */
private val TARNISH_SPOTS = listOf(
    Spot(0.18f, 0.36f, 0.16f, Color(0x99302218)), Spot(0.80f, 0.30f, 0.13f, Color(0x8C4A3218)), Spot(0.58f, 0.86f, 0.17f, Color(0x99281D16)),
    Spot(0.46f, 0.60f, 0.10f, Color(0x73382818)), Spot(0.88f, 0.60f, 0.12f, Color(0x80262A30)), Spot(0.34f, 0.12f, 0.10f, Color(0x804A3218)),
)

/** Tarnishes the silver marks on an aged board, their side wall outside the element's bounds included. */
internal fun Modifier.tarnished(aged: Boolean): Modifier =
    if (!aged) this
    else drawWithContent {
        val m = 8.dp.toPx()
        val area = Rect(-m, -m, size.width + m, size.height + m)
        drawContext.canvas.saveLayer(area, Paint())
        drawContext.canvas.saveLayer(area, Paint().apply { colorFilter = TARNISH })
        drawContent()
        drawContext.canvas.restore()
        // A yellowish grey to brown film, thin in some places, bluish in one.
        drawRect(
            Brush.linearGradient(
                0f to Color(0xFFF2EEE6), 0.24f to Color(0xFFB3A48E), 0.44f to Color(0xFFEFECE6), 0.60f to Color(0xFF978B7E),
                0.78f to Color(0xFFBCC6D0), 1f to Color(0xFF988A78), start = Offset.Zero, end = Offset(size.width, size.height),
            ),
            area.topLeft, area.size, blendMode = BlendMode.Modulate,
        )
        for ((x, y, r, color) in TARNISH_SPOTS) {
            val at = Offset(size.width * x, size.height * y)
            val radius = size.minDimension * r
            drawCircle(
                Brush.radialGradient(0f to color, 0.55f to color.copy(alpha = color.alpha * 0.8f), 1f to color.copy(alpha = 0f), center = at, radius = radius),
                radius, at, blendMode = BlendMode.SrcAtop,
            )
        }
        drawContext.canvas.restore()
    }

/** Like Modifier.alpha, which would cut off the wall and shadow outside the element's bounds. */
private fun Modifier.fadedWithRelief(alpha: Float): Modifier =
    if (alpha == 1f) this
    else drawWithContent {
        val m = 8.dp.toPx()
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(-m, -m, size.width + m, size.height + m), Paint().apply { this.alpha = alpha })
        drawContent()
        canvas.restore()
    }

/**
 * The raised look for brass text: a low side wall and a shadow at its foot, made of copies of the content
 * as a layer effect. Nothing for burnt text (its halo is an ordinary text shadow) or without the look.
 */
@Composable
fun Modifier.woodTextRelief(p: WoodPalette?): Modifier {
    if (p?.textBrush == null) return this
    val reliefLean = LocalReliefLean.current
    return graphicsLayer {
        val lean = reliefLean()
        val depth = TEXT_DEPTH_DP.dp.roundToPx().coerceAtLeast(1)
        val blur = 1.dp.toPx()
        fun copy(color: Color, dy: Float) = AndroidRenderEffect.createOffsetEffect(
            0f, dy,
            AndroidRenderEffect.createColorFilterEffect(
                android.graphics.PorterDuffColorFilter(color.toArgb(), android.graphics.PorterDuff.Mode.SRC_IN),
            ),
        )
        fun over(below: AndroidRenderEffect, above: AndroidRenderEffect) =
            AndroidRenderEffect.createBlendModeEffect(below, above, android.graphics.BlendMode.SRC_OVER)
        var stack = AndroidRenderEffect.createBlurEffect(
            blur, blur, copy(Color.Black.copy(alpha = 0.95f), depth * lean + 0.6.dp.toPx()), android.graphics.Shader.TileMode.DECAL,
        )
        for (i in depth downTo 1) stack = over(stack, copy(lerp(p.brassWallTop, p.brassWallFoot, i / depth.toFloat()), i * lean))
        renderEffect = over(stack, AndroidRenderEffect.createOffsetEffect(0f, 0f)).asComposeRenderEffect()
    }
}

/** A title bar title, in wood text when the wooden look is on. */
@Composable
fun WoodTitle(text: String, p: WoodPalette?) {
    val base = LocalTextStyle.current
    Text(text, style = p?.style(base) ?: base, modifier = Modifier.woodTextRelief(p))
}

/**
 * A soft shadow on all sides, 2 dp lower than the element, as if lit from just above the screen.
 * For things floating over the screen (the QR button, menus). The platform elevation shadow falls
 * mostly below instead. Stronger on the dark wood, where a light one disappears.
 */
fun Modifier.floatingShadow(shape: Shape, alpha: Float = 0.22f): Modifier =
    dropShadow(shape, DropShadow(radius = 10.dp, color = Color.Black.copy(alpha = alpha), offset = DpOffset(0.dp, 2.dp)))

/** The outline of an aged board: ends broken off unevenly, long sides worn, with a chip here and there. */
private class WornShape(private val seed: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rnd = kotlin.random.Random(seed.toBits())
        val dp1 = density.density
        fun upTo(dp: Float) = rnd.nextFloat() * dp * dp1
        val path = Path()
        val corner = 3 * dp1
        // Clockwise from the top left. Nails need about 4 dp of wood left around them.
        fun side(length: Float, point: (along: Float, into: Float) -> Unit) {
            var x = corner
            while (x < length - corner) {
                if (rnd.nextFloat() < 0.10f && x + 9 * dp1 < length - corner) {
                    val deep = dp1 + upTo(1.5f)
                    point(x, 0f); point(x + 2 * dp1, deep); point(x + 6 * dp1, deep * 0.7f); x += 9 * dp1
                } else point(x, upTo(0.6f))
                x += 5 * dp1 + upTo(12f)
            }
        }
        fun end(length: Float, point: (along: Float, into: Float) -> Unit) {
            var y = corner
            while (y < length - corner) {
                point(y, upTo(3.2f))
                y += 1.2f * dp1 + upTo(4f)
            }
        }
        path.moveTo(upTo(2f) + dp1, upTo(1f))
        side(size.width) { a, i -> path.lineTo(a, i) }
        end(size.height) { a, i -> path.lineTo(size.width - i, a) }
        side(size.width) { a, i -> path.lineTo(size.width - a, size.height - i) }
        end(size.height) { a, i -> path.lineTo(i, size.height - a) }
        path.close()
        return Outline.Generic(path)
    }
}

/** What [raised] does, for the outline of a [WornShape]: shadows at the foot and a side wall below the face. */
private fun Modifier.raisedWorn(shape: Shape, wallTop: Color, wallFoot: Color, castShadow: Boolean) = drawWithCache {
    val path = (shape.createOutline(size, layoutDirection, this) as Outline.Generic).path
    val depth = PLANK_DEPTH_DP.dp.toPx()
    val unit = 1.5.dp.toPx()
    fun shadow(alpha: Float, blur: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.Black.copy(alpha = alpha).toArgb()
        maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    val soft = shadow(0.5f, unit * 1.4f)
    val tight = shadow(0.8f, unit * 0.5f)
    onDrawBehind {
        if (castShadow) {
            translate(unit * 0.4f, unit * 1.3f + depth) { drawContext.canvas.nativeCanvas.drawPath(path.asAndroidPath(), soft) }
            translate(0f, unit * 0.4f + depth) { drawContext.canvas.nativeCanvas.drawPath(path.asAndroidPath(), tight) }
        }
        translate(top = depth / 2) { extrude(depth) { t -> drawPath(path, lerp(wallTop, wallFoot, t)) } }
    }
}

/** A raised wooden board: its own grain (sometimes a knot), worn ends, relief and nails. */
@Composable
fun Plank(
    seed: Float, p: WoodPalette, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    castShadow: Boolean = true, content: @Composable () -> Unit,
) {
    val shape = if (p.aged) remember(seed) { WornShape(seed) } else RoundedCornerShape(4.dp)
    val wallTop = lerp(p.plankFaceDark, Color.Black, 0.50f)
    val wallFoot = lerp(p.plankFaceDark, Color.Black, 0.75f)
    Box(
        modifier.fillMaxWidth()
            .then(if (p.aged) Modifier.raisedWorn(shape, wallTop, wallFoot, castShadow) else Modifier.drawBehind {
                // The thickness is below the face, so the content keeps its place.
                val depth = PLANK_DEPTH_DP.dp.toPx()
                val corner = 4.dp.toPx()
                if (castShadow) raised(Offset.Zero, size, corner, depth, wallTop, wallFoot, unit = 1.5.dp.toPx(), lift = 0f)
                else translate(top = depth / 2) {
                    extrude(depth) { t -> drawRoundRect(lerp(wallTop, wallFoot, t), cornerRadius = CornerRadius(corner)) }
                }
            })
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(Modifier.matchParentSize().wood(seed, p.plankFaceLight, p.plankFaceDark, contrast = p.plankGrain, edge = 0.45f, knot = seed % 1f < 0.3f, aged = p.aged))
        Box(Modifier.matchParentSize().then(if (p.aged) Modifier.wornDetails(seed, shape) else Modifier.plankDetails()))
        content()
    }
}

/** Plank relief: a light top edge and four iron nail heads. */
fun Modifier.plankDetails() = drawBehind {
    val px = 1.dp.toPx()
    drawRect(Color.White.copy(alpha = 0.28f), size = size.copy(height = 1.5f * px))
    val inset = 7.dp.toPx()
    for (x in listOf(inset, size.width - inset)) for (y in listOf(inset + 2 * px, size.height - inset - 2 * px)) nail(Offset(x, y))
}

/** The same for an aged board: light on its worn outline, rusty nails, and on most boards one that fell out. */
private fun Modifier.wornDetails(seed: Float, shape: Shape) = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val px = 1.dp.toPx()
    val inset = 7.dp.toPx()
    val missing = (seed * 7).toInt() % 5 // 4: none
    val light = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 0.3f to Color.White.copy(alpha = 0.08f), 1f to Color.Black.copy(alpha = 0.35f))
    onDrawBehind {
        drawOutline(outline, light, style = Stroke(2.5f * px))
        var i = 0
        for (x in listOf(inset, size.width - inset)) for (y in listOf(inset + 2 * px, size.height - inset - 2 * px)) {
            val c = Offset(x, y)
            if (i++ != missing) nail(c, rusty = true)
            else {
                drawCircle(Color.White.copy(alpha = 0.25f), 1.7f * px, c + Offset(0f, 0.6f * px))
                drawCircle(Color(0xFF0D0805), 1.6f * px, c)
            }
        }
    }
}

private fun DrawScope.nail(c: Offset, rusty: Boolean = false) {
    val r = 2.4.dp.toPx()
    val colors = if (rusty) listOf(Color(0xFFB06A3C), Color(0xFF6E3518), Color(0xFF32170B)) else listOf(Color(0xFFB5ADA0), Color(0xFF5D554C), Color(0xFF2A2420))
    raised(c - Offset(r, r), Size(2 * r, 2 * r), r, r * 0.4f, Color(0xFF2A2420), Color(0xFF14100D), unit = r * 0.2f) {
        drawCircle(
            Brush.radialGradient(colors, center = c - Offset(r * 0.35f, r * 0.35f), radius = r * 1.4f),
            r, c,
        )
    }
}

/**
 * A brass ring with four rivets around [content] (a 40 dp circle). The ring is lit from the top
 * left; the inner lip and a soft inner shadow make the content look set into the metal. An aged frame
 * is tarnished and its glass is cracked, differently for each [seed].
 */
@Composable
fun BrassFrame(p: WoodPalette, frameSize: Dp = 54.dp, innerSize: Dp = 40.dp, seed: Float = 0f, content: @Composable () -> Unit) {
    // Details scale with the frame; big frames (the lock screen) get eight rivets instead of four.
    val k = frameSize / 54.dp
    val rivets = if (frameSize >= 100.dp) 8 else 4
    val reliefLean = LocalReliefLean.current
    Box(
        Modifier.size(frameSize).drawWithContent {
            val c = center
            val outer = size.minDimension / 2
            val inner = innerSize.toPx() / 2
            // A big frame is thicker, but not in proportion: it would look like a drum.
            val unit = 1.dp.toPx() * (1f + (k - 1f) / 2)
            val lean = reliefLean()
            raised(c - Offset(outer, outer), Size(2 * outer, 2 * outer), outer, unit * ICON_DEPTH_DP, p.brassWallTop, p.brassWallFoot, unit, lean = lean) {
                drawCircle(Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), Offset.Zero, Offset(size.width, size.height)), outer, c)
                drawCircle(
                    Brush.sweepGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.30f), Color.Transparent, Color.White.copy(alpha = 0.18f),
                            Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent),
                        c,
                    ),
                    outer, c, alpha = if (p.aged) 0.4f else 1f,
                )
                if (p.aged) {
                    // Brass gone brown and black in places, then verdigris, thicker here and there.
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color(0x992A1C10), 0.14f to Color(0x332A1C10), 0.30f to Color(0xCC1E150E), 0.42f to Color(0x4D2A1C10),
                            0.60f to Color(0xB31E150E), 0.78f to Color(0x262A1C10), 0.90f to Color(0xBF1E150E), 1f to Color(0x992A1C10), center = c,
                        ),
                        outer, c,
                    )
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color(0x00548A78), 0.10f to Color(0xCC5B9683), 0.19f to Color(0x1A548A78), 0.45f to Color(0xB3639C89),
                            0.53f to Color(0x00548A78), 0.70f to Color(0xBF4C8272), 0.80f to Color(0x1A548A78), 1f to Color(0x00548A78), center = c,
                        ),
                        outer, c,
                    )
                }
                this@drawWithContent.drawContent()
                drawCircle(Brush.radialGradient(0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f), center = c, radius = inner), inner, c)
                drawCircle(
                    Brush.linearGradient(listOf(p.brassEdge, p.brassShadow, p.brassHighlight), Offset.Zero, Offset(size.width, size.height)),
                    inner + 0.75.dp.toPx() * k, c, style = Stroke(1.5.dp.toPx() * k),
                )
                val rr = 1.4.dp.toPx() * k.coerceAtMost(2f)
                val rivetRadius = (inner + outer) / 2 + 0.3.dp.toPx() * k
                for (i in 0 until rivets) {
                    val a = Math.toRadians(45.0 + i * 360.0 / rivets)
                    val pos = c + Offset((cos(a) * rivetRadius).toFloat(), (sin(a) * rivetRadius).toFloat())
                    raised(pos - Offset(rr, rr), Size(2 * rr, 2 * rr), rr, rr * 0.5f, p.brassWallTop, p.brassWallFoot, unit = rr * 0.25f, lean = lean) {
                        drawCircle(Brush.radialGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), center = pos - Offset(rr * 0.4f, rr * 0.4f), radius = rr * 1.5f), rr, pos)
                    }
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(innerSize).clip(CircleShape).then(if (p.aged) Modifier.crackedGlass(seed) else Modifier),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** Cracked glass over a round picture: hit near the rim, with fine cracks, so the picture stays easy to see. */
private fun Modifier.crackedGlass(seed: Float) = drawWithCache {
    val rnd = kotlin.random.Random(seed.toBits())
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val dp1 = 1.dp.toPx()
    val hitAngle = rnd.nextFloat() * 6.283f
    val hit = c + Offset(cos(hitAngle), sin(hitAngle)) * (r * 0.68f)
    // Cracks from the hit out past the rim, slightly bent on the way.
    val count = 8
    val rays = List(count) { i ->
        val angle = hitAngle + (i + 0.25f + 0.5f * rnd.nextFloat()) * 6.283f / count
        val along = Offset(cos(angle), sin(angle))
        val across = Offset(-along.y, along.x)
        listOf(0f, 0.18f, 0.42f, 0.75f, 1.15f, 1.8f).mapIndexed { k, t ->
            hit + along * (r * t) + across * (if (k == 0) 0f else (rnd.nextFloat() - 0.5f) * r * 0.13f)
        }
    }
    val cracks = Path()
    for (ray in rays) {
        cracks.moveTo(hit.x, hit.y)
        ray.drop(1).forEach { cracks.lineTo(it.x, it.y) }
    }
    // Shorter ones across, from one crack to the next.
    for (i in 0 until count) for (k in 1..2) if (k == 1 || rnd.nextFloat() < 0.4f) {
        val a = rays[i][k]
        val b = rays[(i + 1) % count][k]
        cracks.moveTo(a.x, a.y)
        cracks.lineTo(b.x, b.y)
    }
    // The pieces no longer lie flat, so each catches the light differently.
    val pieces = List(count) { i ->
        val next = rays[(i + 1) % count]
        val piece = Path().apply {
            moveTo(hit.x, hit.y)
            rays[i].drop(1).forEach { lineTo(it.x, it.y) }
            next.drop(1).asReversed().forEach { lineTo(it.x, it.y) }
            close()
        }
        piece to if (i % 2 == 0) Color.White.copy(alpha = 0.04f + 0.12f * rnd.nextFloat()) else Color.Black.copy(alpha = 0.12f * rnd.nextFloat())
    }
    onDrawWithContent {
        drawContent()
        for ((piece, tint) in pieces) drawPath(piece, tint)
        translate(0.5f * dp1, 0.6f * dp1) { drawPath(cracks, Color.Black.copy(alpha = 0.45f), style = Stroke(0.7f * dp1)) }
        // A dark edge on each side of the bright line, so the cracks also show over a light site icon.
        drawPath(cracks, Color.Black.copy(alpha = 0.5f), style = Stroke(1.2f * dp1))
        drawPath(cracks, Color.White.copy(alpha = 0.72f), style = Stroke(0.5f * dp1))
        drawCircle(Color.White.copy(alpha = 0.65f), 1.1f * dp1, hit)
    }
}

/**
 * An AlertDialog that, with the wooden look, is a plank: title in wood text, body and buttons
 * in solid wood colours (so explicit colours such as red Delete stay as they are).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChestDialog(
    wood: WoodPalette?,
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    if (wood == null) {
        // Material's surface, colours and shape, with the wooden dialog's spacing: Material's own
        // layout leaves about 32 dp under the buttons against 24 dp above the title. A button is
        // 48 dp tall around a 20 dp label, so 16 dp above and below the row leaves about 30 dp
        // of visible space on each side of the label.
        BasicAlertDialog(onDismissRequest = onDismissRequest) {
            Surface(
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
                    if (title != null) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall.copy(color = AlertDialogDefaults.titleContentColor)) { title() }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (text != null) {
                        CompositionLocalProvider(LocalContentColor provides AlertDialogDefaults.textContentColor) {
                            ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                                Box(Modifier.weight(1f, fill = false)) { text() }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
        return
    }
    val base = MaterialTheme.colorScheme
    val t = wood.onPlank()
    // A light burnt tint for inset panels (the passphrase box) keeps burnt text readable.
    val overlay = if (t.textBrush == null) Color(0x303A1D0A) else Color(0x4D000000)
    val scheme = base.copy(
        primary = t.text, onPrimary = t.switchOnThumb,
        onSurface = t.text, onSurfaceVariant = t.textSecondary,
        outline = t.textSecondary, outlineVariant = t.textSecondary.copy(alpha = 0.5f),
        secondaryContainer = overlay, onSecondaryContainer = t.text,
        surfaceContainerHighest = overlay,
        // Destructive actions (Delete, Erase) in a dark, burnt red that reads on the pale plank.
        error = if (t.textBrush == null) Color(0xFF8A160C) else base.error,
    )
    BasicAlertDialog(onDismissRequest = onDismissRequest) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
            Plank(seed = 57.6f, p = wood) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
                    if (title != null) {
                        ProvideTextStyle(t.style(MaterialTheme.typography.headlineSmall)) {
                            Box(Modifier.woodTextRelief(t)) { title() }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (text != null) {
                        CompositionLocalProvider(LocalContentColor provides t.text) {
                            ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(shadow = t.textShadow)) {
                                Box(Modifier.weight(1f, fill = false)) { text() }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
    }
}

/** The same hue, brightened by the factor [f]. */
private fun Color.brighter(f: Float) =
    Color((red * f).coerceAtMost(1f), (green * f).coerceAtMost(1f), (blue * f).coerceAtMost(1f), alpha)

/**
 * The app's snackbars: with the wooden look ([wooden]) a brushed-silver plate with engraved text,
 * which stands out from the planks it covers; otherwise the standard Material snackbar.
 */
@Composable
fun ChestSnackbarHost(state: SnackbarHostState, wooden: Boolean) {
    SnackbarHost(state) { data ->
        if (!wooden) Snackbar(data)
        else Box(Modifier.padding(12.dp).fillMaxWidth().brushedSteelPlate()) {
            Text(
                data.visuals.message,
                // Engraved: dark letters with a light rim below, where the cut catches the light.
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = Color(0xFF23282E),
                    shadow = Shadow(Color.White.copy(alpha = 0.55f), Offset(0f, 1.2f), 0.5f),
                ),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 17.dp),
            )
        }
    }
}

/**
 * A raised plate of brushed silver, the metal of the atom and chip marks: the same depth and cast
 * shadow as a plank, fine horizontal brush lines and a soft sheen, a bevelled rim and four screws.
 */
private fun Modifier.brushedSteelPlate() = drawBehind {
    val px = 1.dp.toPx()
    val corner = 5.dp.toPx()
    val depth = PLANK_DEPTH_DP.dp.toPx()
    raised(Offset.Zero, size, corner, depth, SilverWallTop, SilverWallFoot, unit = 1.5.dp.toPx(), lift = 0f) {
        val face = RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner))
        clipPath(Path().apply { addRoundRect(face) }) {
            drawRect(Brush.verticalGradient(listOf(SilverHighlight, SilverLight, SilverMid)))
            // Brush lines: thin horizontal streaks of varying shade and length, from a fixed seed
            // so the plate looks the same every time.
            val rnd = java.util.Random(7)
            var y = 0f
            while (y < size.height) {
                val light = rnd.nextBoolean()
                val a = 0.05f + rnd.nextFloat() * 0.10f
                val x0 = -size.width * 0.2f + rnd.nextFloat() * size.width * 0.4f
                drawLine(if (light) Color.White.copy(alpha = a) else Color.Black.copy(alpha = a * 0.7f),
                    Offset(x0, y), Offset(x0 + size.width * (0.6f + rnd.nextFloat()), y), strokeWidth = px * 0.6f)
                y += px * (0.6f + rnd.nextFloat() * 0.9f)
            }
            // A broad, soft sheen across the brushing.
            drawRect(Brush.horizontalGradient(
                0f to Color.Transparent, 0.35f to Color.White.copy(alpha = 0.22f), 0.5f to Color.White.copy(alpha = 0.32f),
                0.65f to Color.White.copy(alpha = 0.18f), 1f to Color.Transparent,
            ))
        }
        // Bevelled rim: lit along the top, darker along the bottom.
        drawRoundRect(Brush.verticalGradient(listOf(SilverHighlight.copy(alpha = 0.85f), SilverDark)),
            cornerRadius = CornerRadius(corner), style = Stroke(px * 1.2f))
        val inset = 8.dp.toPx()
        for (x in listOf(inset, size.width - inset)) for (y in listOf(inset, size.height - inset)) screw(Offset(x, y))
    }
}

/** A small countersunk silver screw head with its slot, lit from the upper left. */
private fun DrawScope.screw(c: Offset) {
    val r = 2.6.dp.toPx()
    drawCircle(Color.Black.copy(alpha = 0.25f), r * 1.15f, c + Offset(0f, r * 0.25f))
    drawCircle(Brush.radialGradient(listOf(SilverHighlight, SilverMid, SilverDark),
        center = c - Offset(r * 0.35f, r * 0.35f), radius = r * 1.5f), r, c)
    rotate(-35f, c) {
        drawLine(Color(0xFF3E444B), c - Offset(r * 0.7f, 0f), c + Offset(r * 0.7f, 0f), strokeWidth = r * 0.32f)
    }
}
