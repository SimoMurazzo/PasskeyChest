package app.passkeychest.ui

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** Dark walnut planks with brass accents. */
private val DarkChest = darkColorScheme(
    primary = Color(0xFFEDB98B),
    onPrimary = Color(0xFF4A2810),
    primaryContainer = Color(0xFF643C1E),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFDDC2A0),
    onSecondary = Color(0xFF3E2D16),
    secondaryContainer = Color(0xFF56432A),
    onSecondaryContainer = Color(0xFFFADEBB),
    tertiary = Color(0xFFE6C26B),
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5A4300),
    onTertiaryContainer = Color(0xFFFFE08F),
    background = Color(0xFF2A1C12),
    onBackground = Color(0xFFEDDFD2),
    surface = Color(0xFF2A1C12),
    onSurface = Color(0xFFEDDFD2),
    surfaceVariant = Color(0xFF4E3B2C),
    onSurfaceVariant = Color(0xFFD5C2B0),
    surfaceContainerLowest = Color(0xFF1F140C),
    surfaceContainerLow = Color(0xFF2F2016),
    surfaceContainer = Color(0xFF352519),
    surfaceContainerHigh = Color(0xFF40301F),
    surfaceContainerHighest = Color(0xFF4B3A29),
    outline = Color(0xFF9E8B79),
    outlineVariant = Color(0xFF52402F),
)

/**
 * The wooden chest look (always the dark walnut version) unless the user chose "Use Material
 * theme": then Material You dynamic colours, following the phone's light/dark setting.
 */
@Composable
fun ChestTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = when {
        !AppTheme.material -> DarkChest
        else -> softened(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
    }
    // Dark status/navigation bar icons only on a light Material theme; the chest is always dark.
    val view = LocalView.current
    val lightBars = AppTheme.material && !dark
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * Material You dynamic colours whatever look the app uses, for what is shown over other apps
 * (the question where to keep a new passkey): a wooden plank looks out of place there.
 */
@Composable
fun OverOtherAppsTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = softened(scheme), content = content)
}

/**
 * Material You's base surface is near-white (light) or near-black (dark). Use the tinted "surface
 * container low" tone instead: two steps from the list tiles and cards (surface container highest),
 * so they stand out clearly. Tonal buttons and inset panels (secondary container) are a shade
 * deeper than standard, so they stand out from the screen and from dialogs.
 */
private fun softened(s: ColorScheme) = s.copy(
    background = s.surfaceContainerLow,
    surface = s.surfaceContainerLow,
    secondaryContainer = s.onSecondaryContainer.copy(alpha = 0.07f).compositeOver(s.secondaryContainer),
)

/** Which look the app uses: the wooden chest (default) or Material You dynamic colours. */
object AppTheme {
    private const val FILE = "ui"
    private const val KEY = "material_theme"

    var material by mutableStateOf(false)
        private set

    fun load(context: Context) {
        material = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun setMaterial(context: Context, on: Boolean) {
        material = on
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY, on) }
    }
}

/**
 * The Material look's buttons for opening something or going ahead (Open settings, Unlock, I
 * understand, Allow camera), so the same meaning gets the same colour. Tonal, a step deeper than
 * Material's default, which is pale against the cards and page:
 * the container with 10% of its content colour over it (Material's pressed tint), so it follows
 * the wallpaper's colours.
 */
@Composable
internal fun deeperTonalColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ButtonDefaults.filledTonalButtonColors(
        containerColor = scheme.onSecondaryContainer.copy(alpha = 0.10f).compositeOver(scheme.secondaryContainer),
    )
}
