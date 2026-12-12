package one.aozora.darkhour.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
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
import one.aozora.darkhour.ui.LocalDeveloperCircadian
import one.aozora.darkhour.ui.LocalHealthConnectState
import one.aozora.darkhour.ui.LocalSleepAnalysis
import one.aozora.darkhour.ui.emptyCircadianAnalysis
import one.aozora.darkhour.ui.settings.PeriodogramRangeSelection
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
    val isFullPeriodogramRange = !showAllDataStats || (
        settings.periodogramRange.newestMonth == null &&
            settings.periodogramRange.oldestMonth == null
        )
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
    val rangedCircadian = remember(analysis, resolvedPeriodogramRange, isFullPeriodogramRange) {
        calculateRangedCircadianSummary(analysis, resolvedPeriodogramRange, isFullPeriodogramRange)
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
    val sleepStagesSummary = remember(durationChartRecords) {
        calculateSleepStagesSummary(durationChartRecords)
    }
    val sleepPatternSummary = remember(durationChartRecords) {
        calculateSleepPatternSummary(durationChartRecords)
    }
    val mainSleepsCount = remember(durationChartRecords) {
        durationChartRecords.count { it.isMainSleep }
    }
    val metrics = remember(durationChartRecords, rangedCircadian.dailyDrift) {
        calculateStatsMetrics(durationChartRecords, rangedCircadian.dailyDrift)
    }
    val scopeSummary = statsScopeSummary(
        dataScope = dataScope,
        dataRange = healthConnect.dataRange,
        includeNaps = settings.includeNaps,
        recordCount = durationChartRecords.size,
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

    val tauMetric = Metric(
        label = "Tau",
        value = "%.2f h".format(rangedCircadian.tau),
        detail = signedMinutes(rangedCircadian.dailyDrift * 60.0),
    )
    val peakPeriodMetric = Metric(
        label = "Peak period",
        value = "%.2f h".format(periodogram.peakPeriod),
        detail = "Power %.2f".format(periodogram.peakPower),
    )
    val sleepPerDayMetric = Metric(
        label = "Sleep per day",
        value = metrics.sleepHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
        detail = metrics.daySpan.takeIf { it > 0 }?.let { "Across $it days" } ?: "No data",
    )
    val timeInBedMetric = Metric(
        label = "Time in bed per day",
        value = metrics.timeInBedHoursPerDay?.let { "%.1f h".format(it) } ?: "—",
        detail = metrics.efficiencyPercent?.let { "$it% efficiency" } ?: "No efficiency",
    )
    val cumulativeShiftMetric = Metric(
        label = "Cumulative shift",
        value = metrics.cumulativeShiftDays?.let(::signedDays) ?: "—",
        detail = metrics.daySpan.takeIf { it > 0 }?.let { "Over $it days" } ?: "No data",
    )
    val shortSleepMetric = shortSleepMetric(sleepPatternSummary)

    fun selectDataScope(scope: StatsDataScope) {
        if (scope == StatsDataScope.AllAvailable && !providerAvailable) return
        onSettingsChange(settings.copy(statsUseAllData = scope == StatsDataScope.AllAvailable))
        if (scope == StatsDataScope.AllAvailable) {
            if (statsAllRecords == null && !healthConnect.isStatsAllDataRefreshing) {
                healthConnect.onRequestStatsAllData()
            }
        }
    }

    val showRangeControl = showAllDataStats && records.isNotEmpty()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        val horizontalPadding = if (isWide) 20.dp else 16.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("stats_screen"),
        ) {
            StatsPinnedHeader(
                scopeSummary = scopeSummary,
                dataScope = dataScope,
                showDataScopeToggle = showDataScopeToggle,
                allAvailableEnabled = providerAvailable,
                statusMessage = statusMessage,
                showRangeControl = showRangeControl,
                rangeSelection = settings.periodogramRange,
                rangeBounds = periodogramBounds,
                useIsoDateTime = settings.useIsoDateTime,
                horizontalPadding = horizontalPadding,
                onDataScopeChange = ::selectDataScope,
                onRangeSelectionChange = {
                    onSettingsChange(settings.copy(periodogramRange = it))
                },
                onRangeDraggingChange = onPagerScrollBlockedChange,
            )

            if (isWide) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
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
                            StatsSectionHeader("Sleep duration")
                            WeekdaySleepChartSection(
                                breakdown = weekdaySleepBreakdown,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MonthlySleepChartSection(
                                breakdown = monthlySleepBreakdown,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            StatsSectionHeader("Sleep timing")
                            HourlySleepProfileSection(
                                profile = hourlySleepProfile,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            BedtimeSleepChartSection(
                                breakdown = bedtimeSleepBreakdown,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatsSectionHeader("Summary")
                        MetricCard(tauMetric, Modifier.fillMaxWidth())
                        MetricCard(peakPeriodMetric, Modifier.fillMaxWidth())
                        MetricCard(sleepPerDayMetric, Modifier.fillMaxWidth())
                        MetricCard(timeInBedMetric, Modifier.fillMaxWidth())
                        MetricCard(cumulativeShiftMetric, Modifier.fillMaxWidth())
                        MetricCard(shortSleepMetric, Modifier.fillMaxWidth())
                        if (!isAllDataLoading) {
                            sleepStagesSummary?.let { stages ->
                                SleepStagesCard(stages, Modifier.fillMaxWidth())
                            }
                            sleepPatternSummary?.takeIf { it.hasEpisodes }?.let { pattern ->
                                SleepEpisodesCard(pattern, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = horizontalPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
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

                    StatsSectionHeader("Summary")
                    MetricRow(left = tauMetric, right = peakPeriodMetric)
                    MetricRow(left = sleepPerDayMetric, right = timeInBedMetric)
                    MetricRow(left = cumulativeShiftMetric, right = shortSleepMetric)
                    if (!isAllDataLoading) {
                        sleepStagesSummary?.let { stages ->
                            SleepStagesCard(
                                summary = stages,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        sleepPatternSummary?.takeIf { it.hasEpisodes }?.let { pattern ->
                            SleepEpisodesCard(
                                summary = pattern,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        StatsSectionHeader("Sleep duration")
                        WeekdaySleepChartSection(
                            breakdown = weekdaySleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        MonthlySleepChartSection(
                            breakdown = monthlySleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        StatsSectionHeader("Sleep timing")
                        HourlySleepProfileSection(
                            profile = hourlySleepProfile,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        BedtimeSleepChartSection(
                            breakdown = bedtimeSleepBreakdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsPinnedHeader(
    scopeSummary: String,
    dataScope: StatsDataScope,
    showDataScopeToggle: Boolean,
    allAvailableEnabled: Boolean,
    statusMessage: String?,
    showRangeControl: Boolean,
    rangeSelection: PeriodogramRangeSelection,
    rangeBounds: PeriodogramMonthBounds,
    useIsoDateTime: Boolean,
    horizontalPadding: Dp,
    onDataScopeChange: (StatsDataScope) -> Unit,
    onRangeSelectionChange: (PeriodogramRangeSelection) -> Unit,
    onRangeDraggingChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 12.dp,
                    bottom = if (showRangeControl) 4.dp else 10.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HeaderText(
                scopeSummary = scopeSummary,
                dataScope = dataScope,
                showDataScopeToggle = showDataScopeToggle,
                allAvailableEnabled = allAvailableEnabled,
                statusMessage = statusMessage,
                onDataScopeChange = onDataScopeChange,
            )
            if (showRangeControl) {
                PeriodogramRangeControl(
                    selection = rangeSelection,
                    bounds = rangeBounds,
                    useIsoDateTime = useIsoDateTime,
                    onSelectionChange = onRangeSelectionChange,
                    onDraggingChange = onRangeDraggingChange,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
    }
}

private fun shortSleepMetric(pattern: SleepPatternSummary?): Metric {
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
