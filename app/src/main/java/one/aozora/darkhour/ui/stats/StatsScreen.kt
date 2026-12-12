package one.aozora.darkhour.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import one.aozora.darkhour.core.circadian.CircadianAnalyzer
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.core.periodogram.buildPeriodogramAnchors
import one.aozora.darkhour.core.periodogram.computePeriodogram
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.ui.LocalAppSettings
import one.aozora.darkhour.ui.LocalHealthConnectState
import one.aozora.darkhour.ui.LocalSleepAnalysis
import one.aozora.darkhour.ui.LocalDeveloperCircadian
import one.aozora.darkhour.ui.emptyCircadianAnalysis
import java.time.YearMonth

@Composable
fun StatsScreen(
    modifier: Modifier = Modifier,
    onPagerScrollBlockedChange: (Boolean) -> Unit = {},
) {
    val selectedAnalysis = LocalSleepAnalysis.current
    val developerCircadian = LocalDeveloperCircadian.current
    val statsOverrides = remember(developerCircadian.activeOverrides) {
        statsCircadianOverrides(developerCircadian.activeOverrides)
    }
    val (settings, onSettingsChange) = LocalAppSettings.current
    val healthConnect = LocalHealthConnectState.current
    val statsAllRecords = healthConnect.statsAllRecords
    val showDataScopeToggle = healthConnect.dataRange != HealthDataRange.ENTIRE_HISTORY
    val providerAvailable = healthConnect.access.providerAvailable
    val dataScope = if (showDataScopeToggle && providerAvailable && settings.statsUseAllData) {
        StatsDataScope.AllAvailable
    } else {
        StatsDataScope.SelectedPeriod
    }
    LaunchedEffect(
        dataScope,
        showDataScopeToggle,
        providerAvailable,
        healthConnect.historyPermissionState,
        statsAllRecords,
        healthConnect.isStatsAllDataRefreshing,
    ) {
        if (
            showDataScopeToggle &&
            providerAvailable &&
            dataScope == StatsDataScope.AllAvailable &&
            statsAllRecords == null &&
            !healthConnect.isStatsAllDataRefreshing
        ) {
            healthConnect.onRequestStatsAllData()
        }
    }

    val allDataRecords = remember(statsAllRecords, settings.includeNaps) {
        statsAllRecords
            ?.let { records -> if (settings.includeNaps) records else records.filter { it.isMainSleep } }
    }
    val records = when (dataScope) {
        StatsDataScope.SelectedPeriod -> selectedAnalysis.records
        StatsDataScope.AllAvailable -> allDataRecords.orEmpty()
    }
    var analysis by remember {
        mutableStateOf(emptyCircadianAnalysis(developerCircadian.algorithmId))
    }
    LaunchedEffect(
        records,
        developerCircadian.algorithmId,
        statsOverrides,
    ) {
        analysis = if (records.isEmpty()) {
            emptyCircadianAnalysis(developerCircadian.algorithmId)
        } else {
            withContext(Dispatchers.Default) {
                CircadianAnalyzer.analyze(
                    records,
                    extraDays = 0,
                    algorithmId = developerCircadian.algorithmId,
                    overrides = statsOverrides,
                )
            }
        }
    }
    val showAllDataStats = dataScope == StatsDataScope.AllAvailable || !showDataScopeToggle
    val currentMonth = remember { YearMonth.now() }
    val periodogramBounds = remember(records, currentMonth) {
        periodogramMonthBounds(records, currentMonth)
    }
    val resolvedPeriodogramRange = remember(settings.periodogramRange, periodogramBounds) {
        resolvePeriodogramMonthRange(settings.periodogramRange, periodogramBounds)
    }
    val rangedPeriodogramRecords = remember(showAllDataStats, records, resolvedPeriodogramRange) {
        if (showAllDataStats) {
            filterPeriodogramRecords(records, resolvedPeriodogramRange)
        } else {
            emptyList()
        }
    }
    val reuseSelectedPeriodogram = !showAllDataStats || (
        dataScope == StatsDataScope.SelectedPeriod &&
            rangedPeriodogramRecords.size == selectedAnalysis.records.size
        )
    var computedPeriodogram by remember { mutableStateOf(selectedAnalysis.periodogram) }
    LaunchedEffect(reuseSelectedPeriodogram, selectedAnalysis.periodogram) {
        if (reuseSelectedPeriodogram) {
            computedPeriodogram = selectedAnalysis.periodogram
        }
    }
    LaunchedEffect(reuseSelectedPeriodogram, rangedPeriodogramRecords) {
        if (reuseSelectedPeriodogram) return@LaunchedEffect
        computedPeriodogram = if (rangedPeriodogramRecords.isEmpty()) {
            PeriodogramResult.Empty
        } else {
            withContext(Dispatchers.Default) {
                computePeriodogram(buildPeriodogramAnchors(rangedPeriodogramRecords))
            }
        }
    }
    val periodogram = if (reuseSelectedPeriodogram) {
        selectedAnalysis.periodogram
    } else {
        computedPeriodogram
    }
    val yearlyTauSeries = remember(analysis.days, showAllDataStats) {
        if (showAllDataStats) {
            calculateYearlyTauSeries(analysis.days)
        } else {
            emptyList()
        }
    }
    val durationChartRecords = remember(showAllDataStats, records, resolvedPeriodogramRange) {
        if (showAllDataStats) {
            filterSleepRecordsByEndMonth(records, resolvedPeriodogramRange)
        } else {
            records
        }
    }
    val weekdaySleepBreakdown = remember(durationChartRecords) {
        calculateWeekdaySleepDuration(durationChartRecords)
    }
    val monthlySleepBreakdown = remember(durationChartRecords) {
        calculateMonthlySleepDuration(durationChartRecords)
    }
    val hourlySleepProfile = remember(durationChartRecords) {
        calculateHourlySleepProfile(durationChartRecords)
    }
    val bedtimeSleepBreakdown = remember(durationChartRecords) {
        calculateBedtimeHourSleepDuration(durationChartRecords)
    }
    val phaseDriftBreakdown = remember(durationChartRecords) {
        calculatePhaseDriftBreakdown(durationChartRecords)
    }
    val sleepStagesSummary = remember(durationChartRecords) {
        calculateSleepStagesSummary(durationChartRecords)
    }
    val sleepPatternSummary = remember(durationChartRecords) {
        calculateSleepPatternSummary(durationChartRecords)
    }
    val mainSleepsCount = remember(records) { records.count { it.isMainSleep } }
    val metrics = remember(records, analysis.globalDailyDrift) {
        calculateStatsMetrics(records, analysis.globalDailyDrift)
    }
    val scopeSummary = statsScopeSummary(
        dataScope = dataScope,
        dataRange = healthConnect.dataRange,
        includeNaps = settings.includeNaps,
        recordCount = records.size,
        mainSleepsCount = mainSleepsCount,
    )
    val statusMessage = when {
        dataScope == StatsDataScope.AllAvailable && healthConnect.isStatsAllDataRefreshing ->
            "Loading all available data..."
        dataScope == StatsDataScope.AllAvailable && healthConnect.statsAllDataError != null ->
            healthConnect.statsAllDataError
        dataScope == StatsDataScope.AllAvailable &&
            healthConnect.historyPermissionState != HistoryPermissionState.GRANTED ->
            "Includes all Dark Hour imports and other data Health Connect currently allows."
        else -> null
    }
    val isAllDataLoading =
        dataScope == StatsDataScope.AllAvailable &&
            statsAllRecords == null &&
            healthConnect.statsAllDataError == null
    fun selectDataScope(scope: StatsDataScope) {
        if (scope == StatsDataScope.AllAvailable && !providerAvailable) return
        onSettingsChange(settings.copy(statsUseAllData = scope == StatsDataScope.AllAvailable))
        if (scope == StatsDataScope.AllAvailable) {
            if (statsAllRecords == null && !healthConnect.isStatsAllDataRefreshing) {
                healthConnect.onRequestStatsAllData()
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.2f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    HeaderText(
                        scopeSummary = scopeSummary,
                        dataScope = dataScope,
                        showDataScopeToggle = showDataScopeToggle,
                        allAvailableEnabled = providerAvailable,
                        statusMessage = statusMessage,
                        onDataScopeChange = ::selectDataScope,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (showAllDataStats && records.isNotEmpty()) {
                        PeriodogramRangeControl(
                            selection = settings.periodogramRange,
                            bounds = periodogramBounds,
                            useIsoDateTime = settings.useIsoDateTime,
                            onSelectionChange = {
                                onSettingsChange(settings.copy(periodogramRange = it))
                            },
                            onDraggingChange = onPagerScrollBlockedChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (isAllDataLoading) {
                        StatsLoadingIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                        )
                    } else {
                        PeriodogramChart(
                            result = periodogram,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                        )
                    }
                    if (showAllDataStats && !isAllDataLoading) {
                        Spacer(Modifier.height(16.dp))
                        YearlyTauSection(
                            series = yearlyTauSeries,
                            selectedYears = selectedTauYears(yearlyTauSeries, settings.selectedTauYears),
                            onSelectedYearsChange = {
                                onSettingsChange(settings.copy(selectedTauYears = it))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!isAllDataLoading) {
                        Spacer(Modifier.height(16.dp))
                        WeekdaySleepChartSection(
                            breakdown = weekdaySleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        MonthlySleepChartSection(
                            breakdown = monthlySleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        HourlySleepProfileSection(
                            profile = hourlySleepProfile,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        BedtimeSleepChartSection(
                            breakdown = bedtimeSleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (phaseDriftBreakdown.hasEnoughPhaseCoverage) {
                            Spacer(Modifier.height(16.dp))
                            PhaseDriftChartSection(
                                breakdown = phaseDriftBreakdown,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricCard(
                        Metric("Tau", "%.2f h".format(analysis.globalTau), signedMinutes(analysis.globalDailyDrift * 60.0)),
                        Modifier.fillMaxWidth()
                    )
                    MetricCard(
                        Metric("Peak period", "%.2f h".format(periodogram.peakPeriod), "Power %.2f".format(periodogram.peakPower)),
                        Modifier.fillMaxWidth()
                    )
                    MetricCard(
                        Metric(
                            "Sleep per day",
                            metrics.sleepHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
                            metrics.daySpan.takeIf { it > 0 }?.let { "Across $it days" } ?: "No data",
                        ),
                        Modifier.fillMaxWidth()
                    )
                    MetricCard(
                        Metric(
                            "Time in bed per day",
                            metrics.timeInBedHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
                            metrics.efficiencyPercent?.let { "$it% efficiency" } ?: "No efficiency",
                        ),
                        Modifier.fillMaxWidth()
                    )
                    MetricCard(
                        metric = Metric(
                            "Cumulative shift",
                            metrics.cumulativeShiftDays?.let(::signedDays) ?: "—",
                            metrics.daySpan.takeIf { it > 0 }?.let { "Over $it days" } ?: "No data",
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!isAllDataLoading) {
                        sleepPatternSummary?.let { pattern ->
                            MetricCard(splitSleepMetric(pattern), Modifier.fillMaxWidth())
                            MetricCard(shortSleepMetric(pattern), Modifier.fillMaxWidth())
                        }
                        sleepStagesSummary?.let { stages ->
                            SleepStagesCard(stages, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("stats_screen")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HeaderText(
                    scopeSummary = scopeSummary,
                    dataScope = dataScope,
                    showDataScopeToggle = showDataScopeToggle,
                    allAvailableEnabled = providerAvailable,
                    statusMessage = statusMessage,
                    onDataScopeChange = ::selectDataScope,
                )

                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    if (showAllDataStats && records.isNotEmpty()) {
                        PeriodogramRangeControl(
                            selection = settings.periodogramRange,
                            bounds = periodogramBounds,
                            useIsoDateTime = settings.useIsoDateTime,
                            onSelectionChange = {
                                onSettingsChange(settings.copy(periodogramRange = it))
                            },
                            onDraggingChange = onPagerScrollBlockedChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (isAllDataLoading) {
                        StatsLoadingIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                        )
                    } else {
                        PeriodogramChart(
                            result = periodogram,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 260.dp)
                                .aspectRatio(1.75f),
                        )
                    }
                }
                if (showAllDataStats && !isAllDataLoading) {
                    YearlyTauSection(
                        series = yearlyTauSeries,
                        selectedYears = selectedTauYears(yearlyTauSeries, settings.selectedTauYears),
                        onSelectedYearsChange = {
                            onSettingsChange(settings.copy(selectedTauYears = it))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                MetricRow(
                    left = Metric("Tau", "%.2f h".format(analysis.globalTau), signedMinutes(analysis.globalDailyDrift * 60.0)),
                    right = Metric("Peak period", "%.2f h".format(periodogram.peakPeriod), "Power %.2f".format(periodogram.peakPower)),
                )
                MetricRow(
                    left = Metric(
                        "Sleep per day",
                        metrics.sleepHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
                        metrics.daySpan.takeIf { it > 0 }?.let { "Across $it days" } ?: "No data",
                    ),
                    right = Metric(
                        "Time in bed per day",
                        metrics.timeInBedHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
                        metrics.efficiencyPercent?.let { "$it% efficiency" } ?: "No efficiency",
                    ),
                )
                MetricCard(
                    metric = Metric(
                        "Cumulative shift",
                        metrics.cumulativeShiftDays?.let(::signedDays) ?: "—",
                        metrics.daySpan.takeIf { it > 0 }?.let { "Over $it days" } ?: "No data",
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isAllDataLoading) {
                    sleepPatternSummary?.let { pattern ->
                        MetricRow(
                            left = splitSleepMetric(pattern),
                            right = shortSleepMetric(pattern),
                        )
                    }
                    sleepStagesSummary?.let { stages ->
                        SleepStagesCard(
                            summary = stages,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    WeekdaySleepChartSection(
                        breakdown = weekdaySleepBreakdown,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MonthlySleepChartSection(
                        breakdown = monthlySleepBreakdown,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HourlySleepProfileSection(
                        profile = hourlySleepProfile,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    BedtimeSleepChartSection(
                        breakdown = bedtimeSleepBreakdown,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (phaseDriftBreakdown.hasEnoughPhaseCoverage) {
                        PhaseDriftChartSection(
                            breakdown = phaseDriftBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

private fun splitSleepMetric(pattern: SleepPatternSummary): Metric = Metric(
    label = "Split-sleep days",
    value = "${pattern.splitSleepPercent}%",
    detail = "${pattern.monophasicPercent}% single · ${pattern.splitSleepPercent}% 2+",
)

private fun shortSleepMetric(pattern: SleepPatternSummary): Metric {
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
