package app.passkeychest.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Light oak planks, parchment surfaces and brass accents. */
private val LightChest = lightColorScheme(
    primary = Color(0xFF7A4E2D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF3D9BF),
    onPrimaryContainer = Color(0xFF2E1503),
    secondary = Color(0xFF6F5B40),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF9DEBC),
    onSecondaryContainer = Color(0xFF261904),
    tertiary = Color(0xFF8A6A1E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE08F),
    onTertiaryContainer = Color(0xFF2B2000),
    background = Color(0xFFE8D2B4),
    onBackground = Color(0xFF2B1D12),
    surface = Color(0xFFE8D2B4),
    onSurface = Color(0xFF2B1D12),
    surfaceVariant = Color(0xFFDCC3A3),
    onSurfaceVariant = Color(0xFF54412F),
    surfaceContainerLowest = Color(0xFFF6E7D3),
    surfaceContainerLow = Color(0xFFF0DFC8),
    surfaceContainer = Color(0xFFEBD8BE),
    surfaceContainerHigh = Color(0xFFF3E4CF),
    surfaceContainerHighest = Color(0xFFD6BC9C),
    outline = Color(0xFF86715D),
    outlineVariant = Color(0xFFC4AC8E),
)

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

@Composable
fun ChestTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkChest else LightChest, content = content)
}
