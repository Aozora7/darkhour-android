package one.aozora.darkhour.ui.settings

import androidx.compose.runtime.Immutable
import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import java.time.DayOfWeek
import java.time.LocalDate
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

enum class ImageExportRangePreset {
    DAYS_30,
    CUSTOM_APP_RANGE,
    DAYS_180,
    ONE_YEAR,
    ALL_AVAILABLE,
    ;

    fun resolveStartDate(today: LocalDate, customDays: Int): LocalDate = when (this) {
        DAYS_30 -> today.minusDays(29)
        CUSTOM_APP_RANGE -> today.minusDays(customDays.coerceAtLeast(1).toLong() - 1)
        DAYS_180 -> today.minusDays(179)
        ONE_YEAR -> today.minusYears(1).plusDays(1)
        ALL_AVAILABLE -> LocalDate.ofEpochDay(0)
    }
}

internal fun resolveMatchingImageExportPreset(
    startDate: LocalDate,
    endDate: LocalDate,
    today: LocalDate,
    customDays: Int,
): ImageExportRangePreset? {
    if (endDate != today) return null
    return when (startDate) {
        ImageExportRangePreset.DAYS_30.resolveStartDate(today, customDays) ->
            ImageExportRangePreset.DAYS_30
        ImageExportRangePreset.DAYS_180.resolveStartDate(today, customDays) ->
            ImageExportRangePreset.DAYS_180
        ImageExportRangePreset.ONE_YEAR.resolveStartDate(today, customDays) ->
            ImageExportRangePreset.ONE_YEAR
        ImageExportRangePreset.ALL_AVAILABLE.resolveStartDate(today, customDays) ->
            ImageExportRangePreset.ALL_AVAILABLE
        ImageExportRangePreset.CUSTOM_APP_RANGE.resolveStartDate(today, customDays) ->
            ImageExportRangePreset.CUSTOM_APP_RANGE
        else -> null
    }
}

@Immutable
data class ImageExportSettings(
    val rowHeightDp: Float = DEFAULT_IMAGE_EXPORT_ROW_HEIGHT_DP,
    val width: ImageExportWidth = ImageExportWidth.STANDARD,
    val rangePreset: ImageExportRangePreset = ImageExportRangePreset.DAYS_180,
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
