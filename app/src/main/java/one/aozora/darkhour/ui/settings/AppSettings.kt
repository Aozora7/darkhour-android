package one.aozora.darkhour.ui.settings

import androidx.compose.runtime.Immutable
import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import java.time.DayOfWeek
import java.time.YearMonth

const val DEFAULT_DAY_HIGHLIGHT_COLOR: Long = 0xFF20E0B8L
const val MAX_FORECAST_DAYS: Int = 30
const val MIN_IMAGE_EXPORT_ROW_HEIGHT_DP: Float = 8f
const val MAX_IMAGE_EXPORT_ROW_HEIGHT_DP: Float = 40f
const val DEFAULT_IMAGE_EXPORT_ROW_HEIGHT_DP: Float = 16f

enum class ImageExportWidth(
    val widthDp: Float,
    val label: String,
) {
    NARROW(600f, "Narrow"),
    STANDARD(800f, "Standard"),
    WIDE(1000f, "Wide"),
}

@Immutable
data class ImageExportSettings(
    val rowHeightDp: Float = DEFAULT_IMAGE_EXPORT_ROW_HEIGHT_DP,
    val width: ImageExportWidth = ImageExportWidth.STANDARD,
    val includeStats: Boolean = false,
    val includeForecast: Boolean? = null,
    val includeSchedule: Boolean? = null,
    val doublePlot: Boolean? = null,
)

val DefaultCustomDayHighlightColors: Map<DayOfWeek, Long> = mapOf(
    DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
    DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
)

enum class DayOfWeekHighlightMode {
    WEEKENDS,
    NONE,
    CUSTOM,
}

@Immutable
data class DayOfWeekHighlightSettings(
    val mode: DayOfWeekHighlightMode = DayOfWeekHighlightMode.WEEKENDS,
    val customColors: Map<DayOfWeek, Long> = DefaultCustomDayHighlightColors,
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    fun isDarkTheme(systemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> systemInDarkTheme
        LIGHT -> false
        DARK -> true
    }
}

@Immutable
data class PeriodogramRangeSelection(
    /** Null keeps this endpoint attached to the current-month tick. */
    val newestMonth: YearMonth? = null,
    /** Null keeps this endpoint attached to the oldest-available tick. */
    val oldestMonth: YearMonth? = null,
)

@Immutable
data class AppSettings(
    val circadianAlgorithmId: String = CircadianAlgorithmRegistry.defaultAlgorithm.id,
    val includeNaps: Boolean = true,
    val forecastDays: Int = 2,
    val useIsoDateTime: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val historyAccessCalloutDismissed: Boolean = false,
    val statsUseAllData: Boolean = false,
    val selectedTauYears: Set<Int>? = null,
    val periodogramRange: PeriodogramRangeSelection = PeriodogramRangeSelection(),
    val dayHighlights: DayOfWeekHighlightSettings = DayOfWeekHighlightSettings(),
    val imageExport: ImageExportSettings = ImageExportSettings(),
)
