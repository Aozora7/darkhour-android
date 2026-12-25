package one.aozora.darkhour.ui.stats

import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.ui.settings.PeriodogramRangeSelection
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val STATS_CSF_SMOOTHING_DAYS = 14.0

internal data class PeriodogramMonthBounds(
    val newest: YearMonth,
    val oldest: YearMonth,
) {
    val lastMonthOffset: Int
        get() = ChronoUnit.MONTHS.between(oldest, newest).toInt().coerceAtLeast(0)
}

internal data class ResolvedPeriodogramMonthRange(
    val newest: YearMonth,
    val oldest: YearMonth,
)

internal fun periodogramMonthBounds(
    records: List<SleepRecord>,
    currentMonth: YearMonth,
): PeriodogramMonthBounds {
    val oldestRecordMonth = records
        .minOfOrNull { YearMonth.from(it.dateOfSleep) }
        ?.coerceAtMost(currentMonth)
        ?: currentMonth
    return PeriodogramMonthBounds(newest = currentMonth, oldest = oldestRecordMonth)
}

internal fun resolvePeriodogramMonthRange(
    selection: PeriodogramRangeSelection,
    bounds: PeriodogramMonthBounds,
): ResolvedPeriodogramMonthRange {
    val newest = (selection.newestMonth ?: bounds.newest).coerceIn(bounds.oldest, bounds.newest)
    val oldest = (selection.oldestMonth ?: bounds.oldest).coerceIn(bounds.oldest, bounds.newest)
    return if (newest >= oldest) {
        ResolvedPeriodogramMonthRange(newest = newest, oldest = oldest)
    } else {
        ResolvedPeriodogramMonthRange(newest = oldest, oldest = newest)
    }
}

internal fun periodogramRangeOffsets(
    selection: PeriodogramRangeSelection,
    bounds: PeriodogramMonthBounds,
): ClosedFloatingPointRange<Float> {
    val resolved = resolvePeriodogramMonthRange(selection, bounds)
    return monthOffset(bounds.newest, resolved.newest).toFloat()..
        monthOffset(bounds.newest, resolved.oldest).toFloat()
}

internal fun periodogramSelectionForOffsets(
    offsets: ClosedFloatingPointRange<Float>,
    bounds: PeriodogramMonthBounds,
): PeriodogramRangeSelection {
    val newestOffset = offsets.start.roundToInt().coerceIn(0, bounds.lastMonthOffset)
    val oldestOffset = offsets.endInclusive.roundToInt().coerceIn(newestOffset, bounds.lastMonthOffset)
    return PeriodogramRangeSelection(
        newestMonth = if (newestOffset == 0) null else bounds.newest.minusMonths(newestOffset.toLong()),
        oldestMonth = if (oldestOffset == bounds.lastMonthOffset) {
            null
        } else {
            bounds.newest.minusMonths(oldestOffset.toLong())
        },
    )
}

internal fun periodogramYearBoundaryOffsets(bounds: PeriodogramMonthBounds): List<Int> =
    (0..bounds.lastMonthOffset).filter { monthOffset ->
        bounds.newest.minusMonths(monthOffset.toLong()).monthValue == 1
    }

internal fun filterPeriodogramRecords(
    records: List<SleepRecord>,
    range: ResolvedPeriodogramMonthRange,
): List<SleepRecord> = records.filter { record ->
    YearMonth.from(record.dateOfSleep) in range.oldest..range.newest
}

internal fun filterSleepRecordsByEndMonth(
    records: List<SleepRecord>,
    range: ResolvedPeriodogramMonthRange,
): List<SleepRecord> = records.filter { record ->
    YearMonth.from(record.endLocalDate()) in range.oldest..range.newest
}

private fun monthOffset(newest: YearMonth, month: YearMonth): Int =
    ChronoUnit.MONTHS.between(month, newest).toInt().coerceAtLeast(0)

internal fun statsCircadianOverrides(overrides: Map<String, Double> = emptyMap()): Map<String, Double> =
    overrides + ("smoothing_days" to STATS_CSF_SMOOTHING_DAYS)

internal fun statsScopeSummary(
    dataScope: StatsDataScope = StatsDataScope.SelectedPeriod,
    dataRange: HealthDataRange,
    includeNaps: Boolean,
    recordCount: Int,
    mainSleepsCount: Int,
): String {
    val rangeLabel = when (dataRange) {
        HealthDataRange.DefaultPeriod -> "Last 30 days"
        HealthDataRange.EntireHistory -> "All available"
        is HealthDataRange.Custom -> "Last ${dataRange.days} days"
    }
    val scopeLabel = when (dataScope) {
        StatsDataScope.SelectedPeriod -> rangeLabel
        StatsDataScope.AllAvailable -> "All available data"
    }
    val napLabel = if (includeNaps) "naps included" else "naps excluded"
    val recordsLabel = "$recordCount ${"record".pluralized(recordCount)}"
    val mainSleepsLabel = "$mainSleepsCount main ${"sleep".pluralized(mainSleepsCount)}"
    return "Health Connect · $scopeLabel · $recordsLabel · $mainSleepsLabel · $napLabel"
}

internal enum class StatsDataScope(
    val label: String,
    val testTag: String,
) {
    SelectedPeriod("Selected period", "stats_scope_selected"),
    AllAvailable("All data", "stats_scope_all"),
}

internal data class YearlyTauPoint(
    val dayOfYear: Int,
    val tauHours: Double,
    val confidence: Double,
)

internal data class YearlyTauSeries(
    val year: Int,
    val points: List<YearlyTauPoint>,
)

internal fun selectedTauYears(
    series: List<YearlyTauSeries>,
    persistedSelection: Set<Int>?,
): Set<Int> {
    val availableYears = series.map { it.year }.toSet()
    return persistedSelection
        ?.intersect(availableYears)
        ?: availableYears.sortedDescending().take(DEFAULT_SELECTED_TAU_YEAR_COUNT).toSet()
}

internal fun calculateYearlyTauSeries(
    days: List<CircadianDay>,
): List<YearlyTauSeries> =
    days
        .filter {
            !it.isForecast &&
                !it.isGap &&
                it.confidenceScore > 0.0
        }
        .groupBy { it.date.year }
        .toSortedMap()
        .map { (year, yearDays) ->
            YearlyTauSeries(
                year = year,
                points = yearDays
                    .sortedBy { it.date }
                    .map {
                        YearlyTauPoint(
                            dayOfYear = it.date.dayOfYear,
                            tauHours = it.localTau,
                            confidence = it.confidenceScore,
                        )
                    },
            )
        }

private fun String.pluralized(count: Int): String =
    if (count == 1) this else "${this}s"

internal data class StatsMetrics(
    val daySpan: Int,
    val sleepHoursPerDay: Double?,
    val timeInBedHoursPerDay: Double?,
    val efficiencyPercent: Int?,
    val cumulativeShiftDays: Double?,
)

internal fun calculateStatsMetrics(
    records: List<SleepRecord>,
    dailyDriftHours: Double,
): StatsMetrics {
    if (records.isEmpty()) {
        return StatsMetrics(
            daySpan = 0,
            sleepHoursPerDay = null,
            timeInBedHoursPerDay = null,
            efficiencyPercent = null,
            cumulativeShiftDays = null,
        )
    }

    val firstStart = records.minOf { it.startTime }
    val lastEnd = records.maxOf { it.endTime }
    val daySpan = (Duration.between(firstStart, lastEnd).toMillis() / MILLIS_PER_DAY)
        .roundToInt() + 1
    val totalTimeInBedHours = records.sumOf { it.durationHours }
    val totalMinutesAsleep = records.sumOf { it.minutesAsleep }
    val totalTimeInBedMinutes = totalTimeInBedHours * 60.0

    return StatsMetrics(
        daySpan = daySpan,
        sleepHoursPerDay = totalMinutesAsleep / 60.0 / daySpan,
        timeInBedHoursPerDay = totalTimeInBedHours / daySpan,
        efficiencyPercent = totalTimeInBedMinutes
            .takeIf { it > 0.0 }
            ?.let { (totalMinutesAsleep / it * 100.0).roundToInt() },
        cumulativeShiftDays = dailyDriftHours * daySpan / 24.0,
    )
}

private const val MILLIS_PER_DAY = 86_400_000.0
private const val DEFAULT_SELECTED_TAU_YEAR_COUNT = 4
private const val MIN_UNTRACKED_GAP_DAYS = 3

internal data class SleepDurationBucket(
    val label: String,
    val fullLabel: String,
    val dayCount: Int,
    val totalSleepHours: Double,
    val mainSleepHours: Double,
    val napHours: Double,
    val timeInBedHours: Double,
    val deepHours: Double = 0.0,
    val remHours: Double = 0.0,
    val lightHours: Double = mainSleepHours,
    val shortSleepPercent: Int? = null,
) {
    val hasData: Boolean
        get() = dayCount > 0
}

internal data class SleepDurationBreakdown(
    val buckets: List<SleepDurationBucket>,
    val overallMeanHours: Double,
    val hasNaps: Boolean,
    val hasStages: Boolean = false,
    val countUnit: String = "d",
) {
    val hasData: Boolean
        get() = buckets.any(SleepDurationBucket::hasData)
}

internal data class SleepStageHoursSplit(
    val deepHours: Double,
    val remHours: Double,
    val lightHours: Double,
    val hasSpecificStages: Boolean,
)

internal fun SleepRecord.stageHoursSplit(): SleepStageHoursSplit {
    val asleepMin = minutesAsleep.coerceAtLeast(0).toDouble()
    val st = stages
    if (st != null && (st.deep > 0 || st.rem > 0)) {
        val deepMin = st.deep.coerceAtLeast(0).toDouble().coerceAtMost(asleepMin)
        val remMin = st.rem.coerceAtLeast(0).toDouble()
            .coerceAtMost((asleepMin - deepMin).coerceAtLeast(0.0))
        val lightMin = (asleepMin - deepMin - remMin).coerceAtLeast(0.0)
        return SleepStageHoursSplit(
            deepHours = deepMin / 60.0,
            remHours = remMin / 60.0,
            lightHours = lightMin / 60.0,
            hasSpecificStages = true,
        )
    }
    return SleepStageHoursSplit(
        deepHours = 0.0,
        remHours = 0.0,
        lightHours = asleepMin / 60.0,
        hasSpecificStages = false,
    )
}

internal fun SleepRecord.endLocalDate(): LocalDate {
    val offset = endZoneOffset ?: startZoneOffset ?: ZoneOffset.UTC
    return endTime.atOffset(offset).toLocalDate()
}

internal fun trackedCalendarDaysByEndDate(records: List<SleepRecord>): List<LocalDate> {
    if (records.isEmpty()) return emptyList()
    val datesWithSleep = records.mapTo(hashSetOf(), SleepRecord::endLocalDate)
    val firstDate = datesWithSleep.min()
    val lastDate = datesWithSleep.max()
    val tracked = ArrayList<LocalDate>()
    val pendingZeros = ArrayList<LocalDate>()
    var current = firstDate
    while (!current.isAfter(lastDate)) {
        if (current in datesWithSleep) {
            if (pendingZeros.size < MIN_UNTRACKED_GAP_DAYS) {
                tracked.addAll(pendingZeros)
            }
            pendingZeros.clear()
            tracked.add(current)
        } else {
            pendingZeros.add(current)
        }
        current = current.plusDays(1)
    }
    return tracked
}

internal fun calculateWeekdaySleepDuration(
    records: List<SleepRecord>,
    locale: Locale = Locale.US,
): SleepDurationBreakdown = calculateSleepDurationBreakdown(
    records = records,
    keys = DayOfWeek.entries,
    keyForDate = LocalDate::getDayOfWeek,
    shortLabel = { it.getDisplayName(TextStyle.SHORT, locale) },
    fullLabel = { it.getDisplayName(TextStyle.FULL, locale) },
)

internal fun calculateMonthlySleepDuration(
    records: List<SleepRecord>,
    locale: Locale = Locale.US,
): SleepDurationBreakdown = calculateSleepDurationBreakdown(
    records = records,
    keys = Month.entries,
    keyForDate = LocalDate::getMonth,
    shortLabel = { it.getDisplayName(TextStyle.SHORT, locale) },
    fullLabel = { it.getDisplayName(TextStyle.FULL, locale) },
)

private fun <K> calculateSleepDurationBreakdown(
    records: List<SleepRecord>,
    keys: List<K>,
    keyForDate: (LocalDate) -> K,
    shortLabel: (K) -> String,
    fullLabel: (K) -> String,
): SleepDurationBreakdown {
    if (records.isEmpty()) {
        return SleepDurationBreakdown(
            buckets = keys.map { key ->
                SleepDurationBucket(
                    label = shortLabel(key),
                    fullLabel = fullLabel(key),
                    dayCount = 0,
                    totalSleepHours = 0.0,
                    mainSleepHours = 0.0,
                    napHours = 0.0,
                    timeInBedHours = 0.0,
                )
            },
            overallMeanHours = 0.0,
            hasNaps = false,
            hasStages = false,
        )
    }

    data class DailyTotals(
        var mainSleepHours: Double = 0.0,
        var deepHours: Double = 0.0,
        var remHours: Double = 0.0,
        var lightHours: Double = 0.0,
        var napHours: Double = 0.0,
        var timeInBedHours: Double = 0.0,
    )

    val dailyTotals = HashMap<LocalDate, DailyTotals>()
    var hasNaps = false
    var hasStages = false
    for (record in records) {
        val totals = dailyTotals.getOrPut(record.endLocalDate()) { DailyTotals() }
        if (record.isMainSleep) {
            val split = record.stageHoursSplit()
            if (split.hasSpecificStages) hasStages = true
            totals.deepHours += split.deepHours
            totals.remHours += split.remHours
            totals.lightHours += split.lightHours
            totals.mainSleepHours += split.deepHours + split.remHours + split.lightHours
        } else {
            val napH = record.minutesAsleep.coerceAtLeast(0) / 60.0
            totals.napHours += napH
            if (napH > 0.0) hasNaps = true
        }
        totals.timeInBedHours += record.durationHours
    }

    data class BucketAccumulator(
        var dayCount: Int = 0,
        var mainSleepHours: Double = 0.0,
        var deepHours: Double = 0.0,
        var remHours: Double = 0.0,
        var lightHours: Double = 0.0,
        var napHours: Double = 0.0,
        var timeInBedHours: Double = 0.0,
    )

    val accumulators = keys.associateWith { BucketAccumulator() }
    val trackedDays = trackedCalendarDaysByEndDate(records)
    var totalAllSleepHours = 0.0
    for (date in trackedDays) {
        val acc = accumulators.getValue(keyForDate(date))
        val day = dailyTotals[date]
        acc.dayCount += 1
        if (day != null) {
            acc.mainSleepHours += day.mainSleepHours
            acc.deepHours += day.deepHours
            acc.remHours += day.remHours
            acc.lightHours += day.lightHours
            acc.napHours += day.napHours
            acc.timeInBedHours += day.timeInBedHours
            totalAllSleepHours += day.mainSleepHours + day.napHours
        }
    }

    val buckets = keys.map { key ->
        val acc = accumulators.getValue(key)
        val count = acc.dayCount
        if (count == 0) {
            SleepDurationBucket(
                label = shortLabel(key),
                fullLabel = fullLabel(key),
                dayCount = 0,
                totalSleepHours = 0.0,
                mainSleepHours = 0.0,
                napHours = 0.0,
                timeInBedHours = 0.0,
            )
        } else {
            val mainAvg = acc.mainSleepHours / count
            val napAvg = acc.napHours / count
            SleepDurationBucket(
                label = shortLabel(key),
                fullLabel = fullLabel(key),
                dayCount = count,
                totalSleepHours = mainAvg + napAvg,
                mainSleepHours = mainAvg,
                napHours = napAvg,
                timeInBedHours = acc.timeInBedHours / count,
                deepHours = acc.deepHours / count,
                remHours = acc.remHours / count,
                lightHours = acc.lightHours / count,
            )
        }
    }

    val overallMeanHours = if (trackedDays.isNotEmpty()) {
        totalAllSleepHours / trackedDays.size
    } else {
        0.0
    }
    return SleepDurationBreakdown(
        buckets = buckets,
        overallMeanHours = overallMeanHours,
        hasNaps = hasNaps,
        hasStages = hasStages,
    )
}

internal fun sleepDurationBarAxisMax(buckets: List<SleepDurationBucket>): Double {
    val maxVal = buckets.filter(SleepDurationBucket::hasData)
        .maxOfOrNull(SleepDurationBucket::totalSleepHours)
        ?: return 10.0
    return (ceil(maxVal / 2.0) * 2.0).coerceAtLeast(10.0)
}
