package one.aozora.darkhour.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = DarkHourPrimary,
    onPrimary = Color(0xFF23005C),
    primaryContainer = Color(0xFF3E2672),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = DarkHourSecondary,
    onSecondary = Color(0xFF0E1D59),
    secondaryContainer = Color(0xFF29356D),
    onSecondaryContainer = Color(0xFFDDE1FF),
    tertiary = DarkHourTertiary,
    onTertiary = Color(0xFF5E0B33),
    background = SurfaceDark,
    onBackground = Color(0xFFE2E2E6),
    surface = SurfaceDark,
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF24242B),
    onSurfaceVariant = Color(0xFFC7C7D1),
    outline = Color(0xFF474751),
    outlineVariant = Color(0xFF32323B),
    surfaceContainerLowest = Color(0xFF0A0A0D),
    surfaceContainerLow = Color(0xFF15151A),
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
)

private val LightColorScheme = lightColorScheme(
    primary = DarkHourPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = DarkHourSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFE4FF),
    onSecondaryContainer = Color(0xFF0D1B5C),
    tertiary = DarkHourTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E6),
    onTertiaryContainer = Color(0xFF3E001E),
    background = SurfaceLight,
    onBackground = Color(0xFF18181D),
    surface = SurfaceLight,
    onSurface = Color(0xFF18181D),
    surfaceVariant = Color(0xFFE6E6EE),
    onSurfaceVariant = Color(0xFF484854),
    outline = Color(0xFF777785),
    outlineVariant = Color(0xFFC8C8D4),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F2F7),
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
)

val LocalDarkHourColors = staticCompositionLocalOf { DarkHourDarkColors }

object DarkHourTheme {
    val colors: DarkHourColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDarkHourColors.current
}

internal fun darkHourColorScheme(darkTheme: Boolean) =
    if (darkTheme) DarkColorScheme else LightColorScheme

internal fun darkHourColors(darkTheme: Boolean): DarkHourColors =
    if (darkTheme) DarkHourDarkColors else DarkHourLightColors

@Composable
fun DarkHourTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = darkHourColorScheme(darkTheme)
    val darkHourColors = darkHourColors(darkTheme)
    CompositionLocalProvider(LocalDarkHourColors provides darkHourColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
