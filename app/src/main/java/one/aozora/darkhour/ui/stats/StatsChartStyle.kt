package one.aozora.darkhour.ui.stats

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.ui.theme.DarkHourColors
import one.aozora.darkhour.ui.theme.DarkHourTheme
import kotlin.math.roundToInt

@Immutable
internal data class StatsLegendItem(
    val label: String,
    val color: Color,
)

@Immutable
internal data class StatsChartPalette(
    val background: Color,
    val grid: Color,
    val label: Color,
    val activeLabel: Color,
    val reference: Color,
    val tauReference: Color,
    val seasonBand: Color,
    val seriesTeal: Color,
    val forecastAmber: Color,
    val threshold: Color,
    val peakDotOuter: Color,
    val sleepDeep: Color,
    val sleepRem: Color,
    val sleepLight: Color,
    val tooltipBackground: Color,
    val tooltipBorder: Color,
    val tooltipText: Color,
    val tauYearStops: List<Color>,
)

internal fun statsChartPalette(
    colorScheme: ColorScheme,
    colors: DarkHourColors,
): StatsChartPalette {
    val label = colorScheme.onSurfaceVariant
    return StatsChartPalette(
        background = colorScheme.surfaceContainer,
        grid = colorScheme.outline.copy(alpha = 0.2f),
        label = label,
        activeLabel = colorScheme.onSurface,
        reference = label.copy(alpha = 0.5f),
        tauReference = label.copy(alpha = 0.45f),
        seasonBand = colorScheme.surfaceContainerHigh,
        seriesTeal = colors.chartTeal,
        forecastAmber = colors.circadianForecast,
        threshold = colors.chartThreshold,
        peakDotOuter = colors.chartPeakDotOuter,
        sleepDeep = colors.sleepDeep,
        sleepRem = colors.sleepRem,
        sleepLight = colors.sleepLight,
        tooltipBackground = colors.chartTooltipBackground,
        tooltipBorder = colors.chartTooltipBorder,
        tooltipText = colors.chartTooltipText,
        tauYearStops = colors.tauYearStops,
    )
}

@Composable
internal fun rememberStatsChartPalette(): StatsChartPalette {
    val colorScheme = MaterialTheme.colorScheme
    val colors = DarkHourTheme.colors
    return remember(colorScheme, colors) { statsChartPalette(colorScheme, colors) }
}

internal class StatsChartDrawResources(
    useSansSerif: Boolean = false,
) {
    val primaryPath = Path()
    val primaryFillPath = Path()
    val secondaryPath = Path()
    val secondaryFillPath = Path()
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (useSansSerif) typeface = Typeface.SANS_SERIF
    }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (useSansSerif) {
            Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        } else {
            Typeface.DEFAULT_BOLD
        }
    }
    val dashed10 = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
    val dashed8 = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
}

internal fun periodogramLegendItems(colors: DarkHourColors): List<StatsLegendItem> = listOf(
    StatsLegendItem("Power", colors.chartTeal),
    StatsLegendItem("Peak", colors.circadianForecast),
    StatsLegendItem("p<0.01", colors.chartThreshold),
)

internal fun yearlyTauLegendItems(
    series: List<YearlyTauSeries>,
    colors: DarkHourColors,
    maxItems: Int = 6,
): List<StatsLegendItem> {
    val sorted = series.sortedByDescending { it.year }
    val minY = sorted.minOfOrNull { it.year } ?: 0
    val maxY = sorted.maxOfOrNull { it.year } ?: 0
    return sorted.take(maxItems).map { yearly ->
        StatsLegendItem(
            label = yearly.year.toString(),
            color = yearGradientColor(yearly.year, minY, maxY, colors.tauYearStops),
        )
    }
}

internal fun sleepDurationLegendItems(
    breakdown: SleepDurationBreakdown,
    colors: DarkHourColors,
): List<StatsLegendItem> {
    if (!breakdown.hasData) return emptyList()
    return buildList {
        if (breakdown.hasStages) {
            add(StatsLegendItem("Deep", colors.sleepDeep))
            add(StatsLegendItem("REM", colors.sleepRem))
            add(StatsLegendItem("Light", colors.sleepLight))
            if (breakdown.hasNaps) add(StatsLegendItem("Naps", colors.circadianForecast))
        } else if (breakdown.hasNaps) {
            add(StatsLegendItem("Main", colors.chartTeal))
            add(StatsLegendItem("Naps", colors.circadianForecast))
        }
    }
}

internal fun hourlySleepProfileLegendItems(
    profile: HourlySleepProfile,
    colors: DarkHourColors,
): List<StatsLegendItem> {
    if (!profile.hasData) return emptyList()
    return buildList {
        if (profile.weekdayDays > 0) add(StatsLegendItem("Weekdays", colors.chartTeal))
        if (profile.weekendDays > 0) add(StatsLegendItem("Weekends", colors.circadianForecast))
    }
}

internal fun buildStatsSummaryMetrics(
    tauHours: Double,
    dailyDriftHours: Double,
    periodogram: PeriodogramResult,
    metrics: StatsMetrics,
    patternSummary: SleepPatternSummary?,
): List<Metric> = listOf(
    Metric(
        label = "Tau",
        value = "%.2f h".format(tauHours),
        detail = signedMinutes(dailyDriftHours * 60.0),
    ),
    Metric(
        label = "Peak period",
        value = "%.2f h".format(periodogram.peakPeriod),
        detail = "Power %.2f".format(periodogram.peakPower),
    ),
    Metric(
        label = "Sleep per day",
        value = metrics.sleepHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
        detail = metrics.daySpan.takeIf { it > 0 }?.let { "Across $it days" } ?: "No data",
    ),
    Metric(
        label = "Time in bed per day",
        value = metrics.timeInBedHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
        detail = metrics.efficiencyPercent?.let { "$it% efficiency" } ?: "No efficiency",
    ),
    Metric(
        label = "Cumulative shift",
        value = metrics.cumulativeShiftDays?.let(::signedDays) ?: "—",
        detail = metrics.daySpan.takeIf { it > 0 }?.let { "Over $it days" } ?: "No data",
    ),
    shortSleepSummaryMetric(patternSummary),
)

private fun shortSleepSummaryMetric(pattern: SleepPatternSummary?): Metric {
    if (pattern == null) {
        return Metric(
            label = "Short sleep (<6h)",
            value = "—",
            detail = "No data",
        )
    }
    val detail = if (
        pattern.weekdayShortSleepPercent != null &&
        pattern.weekendShortSleepPercent != null
    ) {
        "${pattern.weekdayShortSleepPercent}% wkdy · ${pattern.weekendShortSleepPercent}% wknd"
    } else {
        "Across ${pattern.trackedDays} days"
    }
    return Metric(
        label = "Short sleep (<6h)",
        value = "${pattern.shortSleepPercent}%",
        detail = detail,
    )
}

internal fun formatStageDuration(minutes: Double): String {
    val totalMin = minutes.roundToInt().coerceAtLeast(0)
    return if (totalMin >= 90) {
        "%.1f h".format(minutes / 60.0)
    } else {
        "${totalMin}m"
    }
}

internal fun formatEpisodeDays(days: Int): String =
    if (days == 1) "1 day" else "$days days"
