package one.aozora.darkhour.ui.export

import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.circadian.CircadianAnalyzer
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.core.periodogram.buildPeriodogramAnchors
import one.aozora.darkhour.core.periodogram.computePeriodogram
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.actogram.ActogramDisplayRow
import one.aozora.darkhour.ui.actogram.ActogramLayout
import one.aozora.darkhour.ui.actogram.ActogramLayoutEngine
import one.aozora.darkhour.ui.actogram.ActogramLegendItem
import one.aozora.darkhour.ui.actogram.ActogramTimeScale
import one.aozora.darkhour.ui.actogram.label
import one.aozora.darkhour.ui.actogram.rowsForDisplay
import one.aozora.darkhour.ui.actogramForecastDays
import one.aozora.darkhour.ui.actogramRowHours
import one.aozora.darkhour.ui.emptyCircadianAnalysis
import one.aozora.darkhour.ui.filteredByNapPreference
import one.aozora.darkhour.ui.stats.HourlySleepProfile
import one.aozora.darkhour.ui.stats.Metric
import one.aozora.darkhour.ui.stats.SleepDurationBreakdown
import one.aozora.darkhour.ui.stats.SleepPatternSummary
import one.aozora.darkhour.ui.stats.SleepStagesSummary
import one.aozora.darkhour.ui.stats.YearlyTauSeries
import one.aozora.darkhour.ui.stats.calculateBedtimeHourSleepDuration
import one.aozora.darkhour.ui.stats.calculateHourlySleepProfile
import one.aozora.darkhour.ui.stats.calculateMonthlySleepDuration
import one.aozora.darkhour.ui.stats.calculateSleepPatternSummary
import one.aozora.darkhour.ui.stats.calculateSleepStagesSummary
import one.aozora.darkhour.ui.stats.calculateStatsMetrics
import one.aozora.darkhour.ui.stats.calculateWeekdaySleepDuration
import one.aozora.darkhour.ui.stats.calculateYearlyTauSeries
import one.aozora.darkhour.ui.stats.signedDays
import one.aozora.darkhour.ui.stats.signedMinutes
import one.aozora.darkhour.ui.stats.statsCircadianOverrides
import one.aozora.darkhour.ui.withHiddenActogramForecastTail
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal data class ImageExportStatsSnapshot(
    val metrics: List<Metric>,
    val sleepStagesSummary: SleepStagesSummary?,
    val sleepPatternSummary: SleepPatternSummary?,
    val periodogram: PeriodogramResult,
    val yearlyTauSeries: List<YearlyTauSeries>,
    val weekdaySleepBreakdown: SleepDurationBreakdown,
    val monthlySleepBreakdown: SleepDurationBreakdown,
    val hourlySleepProfile: HourlySleepProfile,
    val bedtimeSleepBreakdown: SleepDurationBreakdown,
)

internal data class ImageExportContent(
    val request: ImageExportRequest,
    val effectiveStartDate: LocalDate,
    val effectiveEndDate: LocalDate,
    val recordCount: Int,
    val displayOptions: ActogramDisplayOptions,
    val actogramAnalysis: CircadianAnalysis,
    val actogramLayout: ActogramLayout,
    val displayedRows: List<ActogramDisplayRow>,
    val displayedLabels: List<String>,
    val scheduleLegendItems: List<ActogramLegendItem>,
    val hasForecastOverlays: Boolean,
    val headerDateRangeLabel: String,
    val headerMetaLabel: String,
    val headerTauLabel: String?,
    val stats: ImageExportStatsSnapshot?,
)

internal fun buildImageExportContent(
    displayRecords: List<SleepRecord>,
    analysisRecords: List<SleepRecord>,
    request: ImageExportRequest,
): ImageExportContent {
    val rangedDisplayRecords = displayRecords
        .filterByExportRange(request.range)
        .filteredByNapPreference(request.settings.includeNaps)
        .sortedBy(SleepRecord::startTime)
    val rangedAnalysisRecords = analysisRecords
        .filterByExportRange(request.range)
        .filteredByNapPreference(request.settings.includeNaps)
        .sortedBy(SleepRecord::startTime)

    val effectiveStartDate = resolveEffectiveExportStartDate(
        range = request.range,
        records = rangedDisplayRecords.ifEmpty { rangedAnalysisRecords },
    )
    val effectiveEndDate = request.range.endDate

    val algorithm = CircadianAlgorithmRegistry.algorithm(request.settings.circadianAlgorithmId)
    val requestedForecastDays = if (request.includeForecast) {
        request.settings.forecastDays.takeIf { it > 0 } ?: DEFAULT_EXPORT_FORECAST_DAYS
    } else {
        0
    }
    val extraForecastDays = actogramForecastDays(requestedForecastDays)

    val actogramAnalysis = if (rangedAnalysisRecords.isEmpty()) {
        emptyCircadianAnalysis(algorithm.id)
    } else {
        CircadianAnalyzer.analyze(
            records = rangedAnalysisRecords,
            extraDays = extraForecastDays,
            algorithmId = algorithm.id,
        )
    }

    val hideForecastTail = actogramAnalysis.days.count { it.isForecast } > requestedForecastDays
    val exportDisplayOptions = request.displayOptions.copy(
        showSchedule = request.includeSchedule,
    )
    val rowHours = actogramRowHours(exportDisplayOptions, actogramAnalysis.globalTau)
    val baseLayout = ActogramLayoutEngine.build(
        records = rangedDisplayRecords,
        circadianDays = actogramAnalysis.days,
        rowHours = rowHours,
        minimumRows = 1,
        referenceDate = effectiveEndDate,
    ).withHiddenActogramForecastTail(hideForecastTail)

    val actogramLayout = if (request.includeSchedule && request.scheduleEntries.isNotEmpty()) {
        ActogramLayoutEngine.withScheduleEntries(baseLayout, request.scheduleEntries)
    } else {
        baseLayout
    }

    val displayedRows = actogramLayout.rowsForDisplay(
        order = exportDisplayOptions.order,
        minimumRows = 1,
        includeLegend = false,
    )
    val displayedLabels = displayedRows.map { row ->
        row.label(
            rowHours = actogramLayout.rowHours,
            zoneOffset = actogramLayout.zoneOffset,
            use24HourTime = request.use24HourTime,
            useIsoDateTime = request.settings.useIsoDateTime,
        )
    }

    val scheduleLegendItems = if (request.includeSchedule) {
        actogramLayout.rows.asSequence()
            .flatMap { it.schedules.asSequence() }
            .map { block ->
                ActogramLegendItem(
                    label = block.selection.entry.label.ifBlank { "Schedule" },
                    color = block.color,
                )
            }
            .distinctBy { it.label to it.color }
            .toList()
    } else {
        emptyList()
    }
    val hasForecastOverlays = exportDisplayOptions.showCircadianOverlay &&
        actogramLayout.rows.any { row -> row.overlays.any { !it.isGap && it.isForecast } }

    val statsSnapshot = if (request.includeStats) {
        buildImageExportStatsSnapshot(
            records = rangedAnalysisRecords,
            algorithmId = algorithm.id,
        )
    } else {
        null
    }

    val dateRangeLabel = formatExportDateRange(
        startDate = effectiveStartDate,
        endDate = effectiveEndDate,
        useIsoDateTime = request.settings.useIsoDateTime,
    )
    val metaParts = buildList {
        val count = rangedDisplayRecords.size
        add(if (count == 1) "1 sleep" else "$count sleeps")
        add(algorithmDisplayLabel(algorithm.id))
        when (exportDisplayOptions.timeScale) {
            ActogramTimeScale.HOURS_24 -> add("24h")
            ActogramTimeScale.CIRCADIAN_TAU -> add("Tau %.2fh".format(actogramLayout.rowHours))
            ActogramTimeScale.CUSTOM -> add("Custom %.1fh".format(actogramLayout.rowHours))
        }
        if (exportDisplayOptions.doublePlot) add("Double plot")
        if (!request.settings.includeNaps) add("Main sleep only")
    }
    val tauLabel = if (rangedAnalysisRecords.isNotEmpty()) {
        val tau = actogramAnalysis.globalTau
        val driftMin = actogramAnalysis.globalDailyDrift * 60.0
        "Tau %.2f h (%s)".format(tau, signedMinutes(driftMin))
    } else {
        null
    }

    return ImageExportContent(
        request = request,
        effectiveStartDate = effectiveStartDate,
        effectiveEndDate = effectiveEndDate,
        recordCount = rangedDisplayRecords.size,
        displayOptions = exportDisplayOptions,
        actogramAnalysis = actogramAnalysis,
        actogramLayout = actogramLayout,
        displayedRows = displayedRows,
        displayedLabels = displayedLabels,
        scheduleLegendItems = scheduleLegendItems,
        hasForecastOverlays = hasForecastOverlays,
        headerDateRangeLabel = dateRangeLabel,
        headerMetaLabel = metaParts.joinToString(" · "),
        headerTauLabel = tauLabel,
        stats = statsSnapshot,
    )
}

internal fun List<SleepRecord>.filterByExportRange(range: SleepExportRange): List<SleepRecord> {
    val startInstant = range.startInstant
    val endExclusive = range.endExclusiveInstant
    return filter { record ->
        record.endTime.isAfter(startInstant) && record.startTime.isBefore(endExclusive)
    }
}

private fun resolveEffectiveExportStartDate(
    range: SleepExportRange,
    records: List<SleepRecord>,
): LocalDate {
    if (range.startDate != LocalDate.ofEpochDay(0)) return range.startDate
    val oldest = records.minOfOrNull(SleepRecord::startTime) ?: return range.endDate
    val oldestDate = oldest.atZone(range.zoneId).toLocalDate()
    return if (oldestDate.isAfter(range.endDate)) range.endDate else oldestDate
}

private fun buildImageExportStatsSnapshot(
    records: List<SleepRecord>,
    algorithmId: String,
): ImageExportStatsSnapshot {
    val statsAnalysis = if (records.isEmpty()) {
        emptyCircadianAnalysis(algorithmId)
    } else {
        CircadianAnalyzer.analyze(
            records = records,
            extraDays = 0,
            algorithmId = algorithmId,
            overrides = statsCircadianOverrides(),
        )
    }
    val periodogram = if (records.isEmpty()) {
        PeriodogramResult.Empty
    } else {
        computePeriodogram(buildPeriodogramAnchors(records))
    }
    val metrics = calculateStatsMetrics(records, statsAnalysis.globalDailyDrift)
    val stagesSummary = calculateSleepStagesSummary(records)
    val patternSummary = calculateSleepPatternSummary(records)
    val yearlyTauSeries = calculateYearlyTauSeries(statsAnalysis.days)
    val weekdayBreakdown = calculateWeekdaySleepDuration(records)
    val monthlyBreakdown = calculateMonthlySleepDuration(records)
    val hourlyProfile = calculateHourlySleepProfile(records)
    val bedtimeBreakdown = calculateBedtimeHourSleepDuration(records)

    val metricCards = listOf(
        Metric(
            label = "Tau",
            value = "%.2f h".format(statsAnalysis.globalTau),
            detail = signedMinutes(statsAnalysis.globalDailyDrift * 60.0),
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
        exportShortSleepMetric(patternSummary),
    )

    return ImageExportStatsSnapshot(
        metrics = metricCards,
        sleepStagesSummary = stagesSummary,
        sleepPatternSummary = patternSummary,
        periodogram = periodogram,
        yearlyTauSeries = yearlyTauSeries,
        weekdaySleepBreakdown = weekdayBreakdown,
        monthlySleepBreakdown = monthlyBreakdown,
        hourlySleepProfile = hourlyProfile,
        bedtimeSleepBreakdown = bedtimeBreakdown,
    )
}

private fun exportShortSleepMetric(pattern: SleepPatternSummary?): Metric {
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

private fun formatExportDateRange(
    startDate: LocalDate,
    endDate: LocalDate,
    useIsoDateTime: Boolean,
): String {
    if (useIsoDateTime) {
        return if (startDate == endDate) {
            startDate.toString()
        } else {
            "$startDate – $endDate"
        }
    }
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    val formattedStart = startDate.format(formatter)
    val formattedEnd = endDate.format(formatter)
    return if (startDate == endDate) {
        formattedStart
    } else {
        "$formattedStart – $formattedEnd"
    }
}

private fun algorithmDisplayLabel(algorithmId: String): String = when (algorithmId) {
    CircadianAlgorithmRegistry.CIRCULAR_SSM_ID -> "Experimental model"
    else -> "Classic model"
}
