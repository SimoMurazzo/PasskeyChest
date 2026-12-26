package app.passkeychest.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import app.passkeychest.R
import java.nio.ByteBuffer
import kotlin.math.floor
import kotlin.math.roundToInt

/** Size of the carving: the mouldings are 23.5 units wide, so 19 dp, plus 3.5 dp for what overhangs them. */
private const val UNIT_DP = 0.8f

/** Width of the baroque frame in dp, from the outer edge of the element to the picture. */
internal const val BAROQUE_BAND = 28f * UNIT_DP

private const val RELIEF_SIDE = 288

/**
 * Draws a carved baroque picture frame along the edges of the element, clear in the middle. The
 * ornaments are a height map made beforehand (BaroqueCarving, in the tests); the shader fits them to
 * any size and does the light, shadows and gold paint on the GPU, once: the layer is cached.
 */
@Composable
internal fun Modifier.baroqueFrame(): Modifier {
    val resources = LocalResources.current
    val relief = remember(resources) {
        val bytes = resources.openRawResource(R.raw.baroque_relief).use { it.readBytes() }
        val bitmap = Bitmap.createBitmap(RELIEF_SIDE, RELIEF_SIDE, Bitmap.Config.RGBA_F16)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            // Whole numbers of scrolls and pearls between the ornaments. Scrolls, pearls and rope are
            // spaced about a third wider than the carving was drawn, so the pattern reads calmer.
            val unit = density * UNIT_DP
            val half = floatArrayOf(size.width / unit / 2f, size.height / unit / 2f)
            // An odd number of waves: the vine then meets the middle ornament with a leaf turned outwards.
            val waves = FloatArray(2) {
                val fit = (half[it] - 76f) / 35f
                if (fit < 0.6f) 0f else 2f * floor(fit / 2f) + 1f
            }
            val pearls = FloatArray(2) { half[it] / (half[it] / 6.3f).roundToInt().coerceAtLeast(1) }
            val shader = RuntimeShader(BAROQUE_AGSL).apply {
                setInputBuffer("relief", relief)
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("unit", unit)
                setFloatUniform("waves", waves)
                setFloatUniform("pearls", pearls)
            }
            val brush = ShaderBrush(shader)
            onDrawBehind { drawRect(brush) }
        }
}

/** Lengths are in carving units (UNIT_DP). The frame is symmetric, so everything is looked up in its top left quarter. */
private const val BAROQUE_AGSL = """
uniform shader relief;   // heights: r corner, g frieze, b cartouche; repeats sideways, for the frieze
uniform float2 size;     // px
uniform float unit;      // px per carving unit
uniform float2 waves;    // frieze waves per half side: along the top, along the left
uniform float2 pearls;   // pearl spacing, likewise

float dome(float q) { return sqrt(max(0.0, 1.0 - q * q)); }

// The straight mouldings at distance d from the outer edge, m from the middle of the side.
float moulding(float d, float m, float pitch) {
    if (d < 4.5 || d > 28.0) return 0.0;
    if (d < 8.0) return 2.0 + dome((d - 6.25) / 1.75) * 2.0 * (0.72 + 0.28 * sqrt(abs(sin(m * 0.55 + (d - 6.0) * 0.7)))); // rope
    if (d < 21.0) return 1.6 + 1.8 * dome((d - 14.3) / 7.0);   // frieze ground
    if (d < 25.6) {                                            // pearls in a hollow
        float a = (fract(m / pitch) - 0.5) * pitch;
        return 1.2 + 3.2 * dome(length(float2(a, d - 23.3)) / 2.2);
    }
    if (d < 26.6) return 2.8;
    return 2.8 - 1.8 * (d - 26.6) / 1.4;
}

// Frieze and cartouche of one side: s from the corner, c from the outer edge.
float side(float s, float c, float half_, float n) {
    if (c > 71.0) return 0.0;
    float h = 0.0;
    float m = half_ - s;
    if (m < 71.0) h = relief.eval(max(float2(m, c) * 4.0, 0.5)).b;
    if (n > 0.0) {
        float a = (s - 48.0) / (half_ - 76.0) * n;             // in waves
        // At both ends the scrolls sink into the ground, under the neighbouring ornaments.
        float sunk = smoothstep(-0.30, 0.0, a) * smoothstep(-0.34, -0.06, n - a);
        if (sunk > 0.0) h = max(h, relief.eval(float2((a + 2.0) * 144.0, c * 4.0)).g * sunk);
    }
    return h;
}

float ornament(float2 q) {
    float h = max(side(q.x, q.y, size.x / unit / 2.0, waves.x), side(q.y, q.x, size.y / unit / 2.0, waves.y));
    if (max(q.x, q.y) < 71.0) h = max(h, relief.eval(max(q * 4.0, 0.5)).r);
    return h;
}

float2 fold(float2 p) { return min(p, size - p) / unit; }

float height(float2 p) {
    float2 q = fold(p);
    if (min(q.x, q.y) < 0.0) return 0.0;
    float2 m = size / unit / 2.0 - q;
    float base = q.y < q.x ? moulding(q.y, m.x, pearls.x) : moulding(q.x, m.y, pearls.y);
    return max(base, ornament(q));
}

// How much of a pixel is wood; ornaments stand at least 4 units tall, so their cut edges are steep.
float cover(float2 p) {
    float2 q = fold(p);
    float d = min(q.x, q.y);
    if (d < 0.0) return 0.0;
    float rail = clamp((d - 4.5) * unit + 0.5, 0.0, 1.0) * clamp((28.0 - d) * unit + 0.5, 0.0, 1.0);
    if (rail >= 1.0) return 1.0;
    return max(rail, smoothstep(0.8, 3.6, ornament(q)));
}

// Lattice wrapped at 256 cells: larger coordinates lose precision and show seams on some GPUs.
float hash(float2 p) {
    float3 q = fract(float3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    float2 a = mod(i, 256.0);
    float2 b = mod(i + 1.0, 256.0);
    return mix(mix(hash(a), hash(float2(b.x, a.y)), f.x), mix(hash(float2(a.x, b.y)), hash(b), f.x), f.y);
}

// Wood tone 0..1. Height shifts the growth rings, so they draw contours around the carving.
float grain(float2 at, float h) {
    float warp = noise(at * float2(0.018, 0.06)) * 9.0;
    float ring = 0.5 + 0.5 * sin((at.y + h * 0.9 + warp) * 0.95);
    float fibre = noise(at * float2(0.10, 2.6));
    float pore = noise(at * float2(0.32, 5.2));
    return clamp(0.35 + 0.34 * ring * ring + 0.34 * fibre - 0.30 * max(0.0, pore - 0.72) / 0.28, 0.0, 1.0);
}

half4 shade(float2 p) {
    float2 q = fold(p);

    float wood = cover(p);
    float behind = 0.0;
    if (wood < 1.0) {
        // The frame's own soft shadow on what lies behind it, below and right of the carving.
        for (int i = 0; i < 16; i++) {
            float a = float(i) * 2.39996;
            behind += cover(p - (float2(1.8, 4.5) + 3.6 * sqrt((float(i) + 0.5) / 16.0) * float2(cos(a), sin(a))) * unit);
        }
        behind *= 0.62 / 16.0;
    }
    if (wood <= 0.0) return half4(0.0, 0.0, 0.0, behind);

    float here = height(p);
    float2 slope = unit * float2(height(p + float2(0.5, 0.0)) - height(p - float2(0.5, 0.0)),
                                 height(p + float2(0.0, 0.5)) - height(p - float2(0.0, 0.5)));
    float3 n = normalize(float3(-slope, 1.0));
    float3 light = float3(-0.50, -0.62, 0.60);
    float diffuse = max(0.0, dot(n, light));
    float gloss = pow(max(0.0, dot(n, normalize(light + float3(0.0, 0.0, 1.0)))), 28.0);

    // Shadows thrown by higher carving, and dimness deep in the hollows.
    float shadow = 1.0;
    for (int k = 1; k <= 8; k++) {
        float step_ = float(k) * 0.75;
        float over = height(p + light.xy * step_ * 1.25 * unit) - here - step_ * 0.9;
        shadow = min(shadow, 1.0 - 0.55 * clamp(over / 1.2, 0.0, 1.0));
    }
    float around = 0.0;
    for (int k = 0; k < 12; k++) {
        float a = float(k) * 2.39996;
        around += height(p + 2.4 * sqrt((float(k) + 0.5) / 12.0) * float2(cos(a), sin(a)) * unit);
    }
    float hollow = clamp(1.0 - 0.24 * (around / 12.0 - here), 0.30, 1.12);
    float lit = (0.30 + 0.95 * diffuse * shadow) * hollow;

    float2 at = p / unit;
    float g = grain(q.y < q.x ? at : float2(at.y + 300.0, at.x + 170.0), here);
    // Gold paint: metal changes hue with the light, from red-brown in the hollows to pale yellow on
    // the crests. The grain only just shows through the coat.
    float tone = lit * (0.90 + 0.16 * g);
    float3 c = mix(float3(0.13, 0.06, 0.015), float3(0.52, 0.32, 0.09), smoothstep(0.15, 0.68, tone));
    c = mix(c, float3(0.88, 0.66, 0.27), smoothstep(0.55, 1.10, tone));
    c = mix(c, float3(1.00, 0.88, 0.55), smoothstep(0.98, 1.35, tone));
    c += float3(0.55, 0.50, 0.34) * gloss * shadow;
    // Premultiplied: wood over its shadow.
    return half4(half3(clamp(c, 0.0, 1.0) * wood), wood + (1.0 - wood) * behind);
}

half4 main(float2 p) {
    float2 q = fold(p);
    if (min(q.x, q.y) > 71.0) return half4(0.0);
    // Four samples per pixel: the carving is finer than the pixels and would look jagged.
    return (shade(p + float2(-0.25, -0.25)) + shade(p + float2(0.25, -0.25)) +
            shade(p + float2(-0.25, 0.25)) + shade(p + float2(0.25, 0.25))) * 0.25;
}
"""
