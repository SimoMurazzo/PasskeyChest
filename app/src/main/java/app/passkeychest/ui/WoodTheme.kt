package app.passkeychest.ui

import android.content.Context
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.painterResource
import android.graphics.ColorMatrixColorFilter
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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

/**
 * Weathered oak with pyrography text. Not selectable at the moment (the chest is always dark
 * walnut); kept so a light version can come back without redoing the tuning.
 */
@Suppress("unused")
private val LightWood = WoodPalette(
    plankLight = Color(0xFFD9AE72), plankDark = Color(0xFF7E4F27),
    // Pyrography: a crisp near-black core with a wide, warm scorched halo. The halo is lighter
    // than the core, so the letters keep their contrast.
    text = Color(0xFF0E0501), textSecondary = Color(0xFF1E0C03),
    brassHighlight = Color(0xFFF6E08F), brass = Color(0xFFC89A3E), brassShadow = Color(0xFF7A5418), brassEdge = Color(0xFF4B3210),
    textShadow = Shadow(Color(0x80663008), Offset.Zero, 4f),
    switchOnTrack = Color(0xFF1A0A02), switchOnThumb = Color(0xFFF1D7A8),
    switchOffTrack = Color(0x4D4A1E06), switchOffThumb = Color(0xFF1A0A02), switchBorder = Color(0xFF1A0A02),
)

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

/** The palette for text and controls on a plank. */
fun WoodPalette.onPlank(): WoodPalette = if (this == DarkWood) DarkWoodPlankText else this

/**
 * Procedural wood grain (AGSL). Coordinates are in "units" of [scale] px, so the grain looks the
 * same on every screen density. Growth rings run along x with slow fbm warping; fibres and pores
 * are noise stretched along the grain; an optional knot bends the rings around a dark core;
 * edges darken with a little irregular wear.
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
    Canvas(Modifier.size(52.dp, 32.dp).alpha(if (enabled) 1f else 0.38f)) {
        val w = size.width
        val h = size.height
        val r = h / 2
        val dp1 = 1.dp.toPx()
        if (brass) {
            // The whole switch casts a shadow onto the plank.
            drawRoundRect(Color.Black.copy(alpha = 0.22f), topLeft = Offset(-dp1, 3.5f * dp1), size = Size(w + 2 * dp1, h + dp1), cornerRadius = CornerRadius(r + dp1))
            drawRoundRect(Color.Black.copy(alpha = 0.4f), topLeft = Offset(0f, 2f * dp1), size = size, cornerRadius = CornerRadius(r))
            drawRoundRect(Color.Black.copy(alpha = 0.55f), cornerRadius = CornerRadius(r))
            drawRoundRect(Brush.verticalGradient(listOf(p.brassShadow, p.brass, p.brassHighlight)), cornerRadius = CornerRadius(r), alpha = t)
            // The groove's upper edge is in shadow.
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
            drawRoundRect(p.brassEdge, topLeft = Offset(0.5f * dp1, 0.5f * dp1), size = Size(w - dp1, h - dp1), cornerRadius = CornerRadius(r - 0.5f * dp1), style = Stroke(dp1))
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
            drawCircle(Color.Black.copy(alpha = 0.35f), tr + 1.5f * dp1, c + Offset(0f, 3.5f * dp1))
            drawCircle(Color.Black.copy(alpha = 0.7f), tr, c + Offset(0f, 2.5f * dp1))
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
            drawCircle(p.brassEdge, tr - 0.5f * dp1, c, style = Stroke(dp1))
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
    Box(
        Modifier
            .drawBehind {
                // A soft, deep cast shadow (stacked, widening layers) so the plate stands off the wood.
                val r = CornerRadius(size.height / 2)
                for ((dy, grow, alpha) in listOf(Triple(4f, 2f, 0.18f), Triple(3f, 1f, 0.25f), Triple(2f, 0f, 0.35f))) {
                    val g = grow.dp.toPx()
                    drawRoundRect(
                        Color.Black.copy(alpha = alpha), topLeft = Offset(-g, dy.dp.toPx() - g),
                        size = Size(size.width + 2 * g, size.height + 2 * g), cornerRadius = CornerRadius(r.x + g),
                    )
                }
            }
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
                // Bevel: bright upper rim, dark lower rim, then the outer edge.
                val bevel = 2.dp.toPx()
                val inset = Size(size.width - bevel, size.height - bevel)
                drawRoundRect(
                    Brush.verticalGradient(0f to Color.White.copy(alpha = 0.75f), 0.5f to Color.Transparent),
                    topLeft = Offset(bevel / 2, bevel / 2), size = inset, cornerRadius = CornerRadius(r.x - bevel / 2), style = Stroke(bevel),
                )
                drawRoundRect(
                    Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)),
                    topLeft = Offset(bevel / 2, bevel / 2), size = inset, cornerRadius = CornerRadius(r.x - bevel / 2), style = Stroke(bevel),
                )
                val sw = 1.dp.toPx()
                drawRoundRect(
                    p.brassEdge, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw),
                    cornerRadius = CornerRadius(r.x - sw / 2), style = Stroke(sw),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 32.dp, vertical = 13.dp),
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

/**
 * An icon for the wooden look: burnt in with a scorch halo (light version), or a raised brass
 * piece like the frames (dark version). Plain [Icon] when [p] is null.
 */
/**
 * An icon in a top bar, drawn larger than the standard 24 dp inside the same 48 dp button so the
 * bar keeps its height: 28 dp for the settings cog and the back arrows alike.
 */
@Composable
fun TopBarIcon(@DrawableRes id: Int, contentDescription: String?, p: WoodPalette?) {
    val scale = 28f / 24f
    Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { WoodIcon(id, contentDescription, p) }
}

@Composable
fun WoodIcon(@DrawableRes id: Int, contentDescription: String?, p: WoodPalette?, secondary: Boolean = false, alpha: Float = 1f) {
    val painter = painterResource(id)
    if (p == null) {
        Icon(painter, contentDescription, tint = LocalContentColor.current.copy(alpha = alpha))
        return
    }
    if (!p.metalIsBrass) {
        // Pyrography: burnt in, with the same scorch halo as the text.
        val shadow = p.textShadow
        Box(Modifier.alpha(alpha)) {
            Icon(
                painter, null, tint = shadow.color,
                modifier = Modifier.graphicsLayer {
                    renderEffect = BlurEffect(shadow.blurRadius, shadow.blurRadius, TileMode.Decal)
                },
            )
            Icon(painter, contentDescription, tint = if (secondary) p.textSecondary else p.text)
        }
        return
    }
    // Brass in relief the same way as the frames and switch knobs: shading only *inside* the
    // silhouette (gradient, sheen, a highlight spot and a darker lower part) plus a two-layer
    // shadow beneath. No bevel bands, which distorted the edges at 24 dp.
    val d = with(LocalDensity.current) { 1.dp.toPx() }
    Box(Modifier.alpha(alpha)) {
        Icon(
            painter, null, tint = Color.Black.copy(alpha = 0.5f),
            modifier = Modifier.graphicsLayer {
                translationX = d * 1f
                translationY = d * 4.5f
                renderEffect = BlurEffect(d * 2.2f, d * 2.2f, TileMode.Decal)
            },
        )
        Icon(
            painter, null, tint = Color.Black.copy(alpha = 0.8f),
            modifier = Modifier.graphicsLayer {
                translationX = d * 0.4f
                translationY = d * 2.2f
                renderEffect = BlurEffect(d * 0.7f, d * 0.7f, TileMode.Decal)
            },
        )
        Icon(
            painter, contentDescription, tint = Color.White,
            modifier = Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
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

/**
 * The raised look for brass text: a real black, blurred copy of the content drawn below it as a
 * layer effect. Nothing for burnt text (its halo is an ordinary text shadow) or without the look.
 */
fun Modifier.woodTextRelief(p: WoodPalette?): Modifier =
    if (p?.textBrush == null) this
    else graphicsLayer {
        val dy = 2.dp.toPx()
        val blur = 1.75.dp.toPx()
        val toBlack = ColorMatrixColorFilter(
            floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0.95f, 0f),
        )
        val shadow = android.graphics.RenderEffect.createOffsetEffect(
            0f, dy,
            android.graphics.RenderEffect.createBlurEffect(
                blur, blur, android.graphics.RenderEffect.createColorFilterEffect(toBlack), android.graphics.Shader.TileMode.DECAL,
            ),
        )
        renderEffect = android.graphics.RenderEffect.createBlendModeEffect(
            shadow, android.graphics.RenderEffect.createOffsetEffect(0f, 0f), android.graphics.BlendMode.SRC_OVER,
        ).asComposeRenderEffect()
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

/** A raised wooden board: its own grain (sometimes a knot), worn ends, relief and nails. */
@Composable
fun Plank(
    seed: Float, p: WoodPalette, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    castShadow: Boolean = true, content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier.fillMaxWidth()
            .drawBehind {
                if (!castShadow) return@drawBehind
                // A deep cast shadow (stacked, widening, fading layers); the platform elevation
                // shadow is too faint to lift a plank off the wood behind it.
                val corner = 4.dp.toPx()
                for ((dy, grow, alpha) in listOf(Triple(5f, 3f, 0.14f), Triple(3.5f, 1.5f, 0.24f), Triple(2f, 0f, 0.4f))) {
                    val g = grow.dp.toPx()
                    drawRoundRect(
                        Color.Black.copy(alpha = alpha), topLeft = Offset(-g, dy.dp.toPx() - g),
                        size = Size(size.width + 2 * g, size.height + 2 * g), cornerRadius = CornerRadius(corner + g),
                    )
                }
            }
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(Modifier.matchParentSize().wood(seed, p.plankFaceLight, p.plankFaceDark, contrast = p.plankGrain, edge = 0.45f, knot = seed % 1f < 0.3f))
        Box(Modifier.matchParentSize().plankDetails())
        content()
    }
}

/** Plank relief: a light top edge, a dark bottom edge, and four iron nail heads. */
fun Modifier.plankDetails() = drawBehind {
    val px = 1.dp.toPx()
    drawRect(Color.White.copy(alpha = 0.28f), size = size.copy(height = 1.5f * px))
    drawRect(Color.Black.copy(alpha = 0.5f), topLeft = Offset(0f, size.height - 2f * px), size = size.copy(height = 2f * px))
    val inset = 7.dp.toPx()
    for (x in listOf(inset, size.width - inset)) for (y in listOf(inset + 2 * px, size.height - inset - 2 * px)) nail(Offset(x, y))
}

private fun DrawScope.nail(c: Offset) {
    val r = 2.4.dp.toPx()
    drawCircle(Color.Black.copy(alpha = 0.6f), r * 1.2f, c + Offset(0f, r * 0.55f))
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFB5ADA0), Color(0xFF5D554C), Color(0xFF2A2420)), center = c - Offset(r * 0.35f, r * 0.35f), radius = r * 1.4f),
        r, c,
    )
}

/**
 * A brass ring with four rivets around [content] (a 40 dp circle). The ring is lit from the top
 * left; the inner lip and a soft inner shadow make the content look set into the metal.
 */
@Composable
fun BrassFrame(p: WoodPalette, frameSize: Dp = 54.dp, innerSize: Dp = 40.dp, content: @Composable () -> Unit) {
    // Details scale with the frame; big frames (the lock screen) get eight rivets instead of four.
    val k = frameSize / 54.dp
    val rivets = if (frameSize >= 100.dp) 8 else 4
    Box(
        Modifier.size(frameSize).drawWithContent {
            val c = center
            val outer = size.minDimension / 2
            val inner = innerSize.toPx() / 2
            drawCircle(Color.Black.copy(alpha = 0.25f), outer + 1.dp.toPx() * k, c + Offset(0f, 3.5.dp.toPx() * k))
            drawCircle(Color.Black.copy(alpha = 0.55f), outer, c + Offset(0f, 2.dp.toPx() * k))
            drawCircle(Brush.linearGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), Offset.Zero, Offset(size.width, size.height)), outer, c)
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.30f), Color.Transparent, Color.White.copy(alpha = 0.18f),
                        Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent),
                    c,
                ),
                outer, c,
            )
            drawCircle(p.brassEdge, outer - 0.5.dp.toPx() * k, c, style = Stroke(1.dp.toPx() * k))
            drawContent()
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
                drawCircle(Color.Black.copy(alpha = 0.6f), rr * 1.15f, pos + Offset(0f, rr * 0.6f))
                drawCircle(Brush.radialGradient(listOf(p.brassHighlight, p.brass, p.brassShadow), center = pos - Offset(rr * 0.4f, rr * 0.4f), radius = rr * 1.5f), rr, pos)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(innerSize).clip(CircleShape), contentAlignment = Alignment.Center) { content() }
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
        AlertDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton, dismissButton = dismissButton, title = title, text = text)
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
                        Spacer(Modifier.height(20.dp))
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
