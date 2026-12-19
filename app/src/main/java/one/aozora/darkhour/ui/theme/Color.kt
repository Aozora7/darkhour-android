package one.aozora.darkhour.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

val DarkHourPrimary = Color(0xFFB794FF)
val DarkHourSecondary = Color(0xFF8FA2FF)
val DarkHourTertiary = Color(0xFFFF6FAE)

val DarkHourPrimaryLight = Color(0xFF6439CC)
val DarkHourSecondaryLight = Color(0xFF4459B8)
val DarkHourTertiaryLight = Color(0xFFB82E6B)

val SleepDeep = Color(0xFF294CC7)
val SleepLight = Color(0xFF3FA9F5)
val SleepRem = Color(0xFFDE5BE8)
val SleepWake = Color(0xFFFF6659)

val CircadianObserved = Color(0xFFA855F7)
val CircadianForecast = Color(0xFFFFC533)
val ChartSelection = Color(0xFFFFD54A)
val ChartTeal = Color(0xFF20E0B8)
val ChartSleepSolid = Color(0xFF3FA9F5)

val SurfaceDark = Color(0xFF0F0F12)
val SurfaceContainerDark = Color(0xFF1B1B21)
val SurfaceContainerHighDark = Color(0xFF25252D)
val SurfaceContainerHighestDark = Color(0xFF2F2F38)

val SurfaceLight = Color(0xFFF7F7FA)
val SurfaceContainerLight = Color(0xFFECECF2)
val SurfaceContainerHighLight = Color(0xFFE4E4EE)
val SurfaceContainerHighestLight = Color(0xFFDCDCE8)

/**
 * Semantic analytical and chart colors that adapt cleanly between dark and light themes while
 * preserving Dark Hour's established visual encodings.
 */
@Immutable
data class DarkHourColors(
    val sleepDeep: Color,
    val sleepLight: Color,
    val sleepRem: Color,
    val sleepWake: Color,
    val sleepSolid: Color,
    val sleepFallback: Color,
    val napSolid: Color,
    val sleepOutline: Color,
    val sleepDetailAccent: Color,
    val sleepScoreLow: Color,
    val sleepScoreHigh: Color,
    val isDark: Boolean,
    val circadianObserved: Color,
    val circadianForecast: Color,
    val chartSelection: Color,
    val chartTeal: Color,
    val chartThreshold: Color,
    val chartPeakDotOuter: Color,
    val chartTooltipBackground: Color,
    val chartTooltipBorder: Color,
    val chartTooltipText: Color,
    val tauYearStops: List<Color>,
    val actogramBackground: Color,
    val actogramRowEven: Color,
    val actogramRowOdd: Color,
    val actogramRowDivider: Color,
    val actogramGridMajor: Color,
    val actogramGridMinor: Color,
    val actogramAxisText: Color,
    val actogramLabelText: Color,
    val actogramCurrentTimeIndicator: Color,
    val actogramCurrentTimeRowHighlight: Color,
    val actogramWeekendHighlight: Color,
    val actogramDayHighlightAlpha: Float,
    val actogramOverlayObservedAlpha: Float,
    val actogramOverlayForecastAlpha: Float,
    val actogramOverlayConfidenceAlphaScale: Float,
    val actogramScheduleAlpha: Float,
    val actogramScheduleSelectedAlpha: Float,
    val developerFabContainer: Color,
    val developerFabContent: Color,
)

internal val DarkHourDarkColors = DarkHourColors(
    sleepDeep = SleepDeep,
    sleepLight = SleepLight,
    sleepRem = SleepRem,
    sleepWake = SleepWake,
    sleepSolid = ChartSleepSolid,
    sleepFallback = Color(0xFF7D8B92),
    napSolid = Color(0xFF9FA8AD),
    sleepOutline = Color.White.copy(alpha = 0.18f),
    sleepDetailAccent = SleepLight,
    sleepScoreLow = Color(0xFFFF544D),
    sleepScoreHigh = Color(0xFF21D6A6),
    isDark = true,
    circadianObserved = CircadianObserved,
    circadianForecast = CircadianForecast,
    chartSelection = ChartSelection,
    chartTeal = ChartTeal,
    chartThreshold = Color(0xFFE57373),
    chartPeakDotOuter = Color.White,
    chartTooltipBackground = Color(0xFF202126),
    chartTooltipBorder = Color(0xFF474751).copy(alpha = 0.45f),
    chartTooltipText = Color(0xFFF1F3F4),
    tauYearStops = listOf(
        ChartTeal,
        CircadianForecast,
        ChartSelection,
        Color(0xFFE57373),
        Color(0xFFBA68C8),
    ),
    actogramBackground = Color(0xFF111116),
    actogramRowEven = Color(0xFF16161C),
    actogramRowOdd = Color(0xFF121218),
    actogramRowDivider = Color(0xFF292933),
    actogramGridMajor = Color(0xFF5F6373),
    actogramGridMinor = Color(0xFF2D303B),
    actogramAxisText = Color(0xFFB4B8C4),
    actogramLabelText = Color(0xFFC2C6D1),
    actogramCurrentTimeIndicator = Color(0xFFFF5A5F),
    actogramCurrentTimeRowHighlight = Color(0xFFFF5A5F).copy(alpha = 0.15f),
    actogramWeekendHighlight = ChartTeal.copy(alpha = 0.12f),
    actogramDayHighlightAlpha = 0.14f,
    actogramOverlayObservedAlpha = 0.10f,
    actogramOverlayForecastAlpha = 0.12f,
    actogramOverlayConfidenceAlphaScale = 0.25f,
    actogramScheduleAlpha = 0.22f,
    actogramScheduleSelectedAlpha = 0.36f,
    developerFabContainer = CircadianForecast,
    developerFabContent = SurfaceDark,
)

internal val DarkHourLightColors = DarkHourColors(
    sleepDeep = Color(0xFF3D51A3),
    sleepLight = Color(0xFF5B9CD6),
    sleepRem = Color(0xFFBA68C8),
    sleepWake = Color(0xFFE07368),
    sleepSolid = Color(0xFF5B9CD6),
    sleepFallback = Color(0xFF929FA8),
    napSolid = Color(0xFF99A5B0),
    sleepOutline = Color(0xFF2B2D3A).copy(alpha = 0.12f),
    sleepDetailAccent = Color(0xFF2D72B2),
    sleepScoreLow = Color(0xFFE07368),
    sleepScoreHigh = Color(0xFF39A389),
    isDark = false,
    circadianObserved = Color(0xFF8338EC),
    circadianForecast = Color(0xFFC77F00),
    chartSelection = Color(0xFFD98700),
    chartTeal = Color(0xFF009678),
    chartThreshold = Color(0xFFD32F2F),
    chartPeakDotOuter = Color(0xFF18181D),
    chartTooltipBackground = Color(0xFFFFFFFF),
    chartTooltipBorder = Color(0xFFC8C8D4),
    chartTooltipText = Color(0xFF18181D),
    tauYearStops = listOf(
        Color(0xFF009678),
        Color(0xFFC77F00),
        Color(0xFFD97706),
        Color(0xFFD33F49),
        Color(0xFF9B3DC4),
    ),
    actogramBackground = Color(0xFFF3F3F8),
    actogramRowEven = Color(0xFFFFFFFF),
    actogramRowOdd = Color(0xFFF6F6FB),
    actogramRowDivider = Color(0xFFE0E0EA),
    actogramGridMajor = Color(0xFF9696A8),
    actogramGridMinor = Color(0xFFDDDDE8),
    actogramAxisText = Color(0xFF4B4B59),
    actogramLabelText = Color(0xFF3C3C4A),
    actogramCurrentTimeIndicator = Color(0xFFD93025),
    actogramCurrentTimeRowHighlight = Color(0xFFD93025).copy(alpha = 0.10f),
    actogramWeekendHighlight = Color(0xFF009678).copy(alpha = 0.10f),
    actogramDayHighlightAlpha = 0.16f,
    actogramOverlayObservedAlpha = 0.10f,
    actogramOverlayForecastAlpha = 0.14f,
    actogramOverlayConfidenceAlphaScale = 0.22f,
    actogramScheduleAlpha = 0.20f,
    actogramScheduleSelectedAlpha = 0.34f,
    developerFabContainer = Color(0xFFE09F1F),
    developerFabContent = Color(0xFF18181D),
)
