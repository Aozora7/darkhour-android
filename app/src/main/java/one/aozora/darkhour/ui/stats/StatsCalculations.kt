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
import kotlin.math.floor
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

internal fun statsCircadianOverrides(overrides: Map<String, Double>): Map<String, Double> =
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
) {
    val hasData: Boolean
        get() = dayCount > 0
}

internal data class SleepDurationBreakdown(
    val buckets: List<SleepDurationBucket>,
    val overallMeanHours: Double,
    val hasNaps: Boolean,
) {
    val hasData: Boolean
        get() = buckets.any(SleepDurationBucket::hasData)
}

internal data class SleepDurationAxisRange(
    val min: Double,
    val max: Double,
)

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
        )
    }

    data class DailyTotals(
        var mainSleepMinutes: Double = 0.0,
        var napMinutes: Double = 0.0,
        var timeInBedHours: Double = 0.0,
    )

    val dailyTotals = HashMap<LocalDate, DailyTotals>()
    var hasNaps = false
    for (record in records) {
        val totals = dailyTotals.getOrPut(record.endLocalDate()) { DailyTotals() }
        if (record.isMainSleep) {
            totals.mainSleepMinutes += record.minutesAsleep
        } else {
            totals.napMinutes += record.minutesAsleep
            if (record.minutesAsleep > 0) hasNaps = true
        }
        totals.timeInBedHours += record.durationHours
    }

    data class BucketAccumulator(
        var dayCount: Int = 0,
        var mainSleepHours: Double = 0.0,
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
            val mainH = day.mainSleepMinutes / 60.0
            val napH = day.napMinutes / 60.0
            acc.mainSleepHours += mainH
            acc.napHours += napH
            acc.timeInBedHours += day.timeInBedHours
            totalAllSleepHours += mainH + napH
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
    )
}

internal fun weekdaySleepAxisMax(buckets: List<SleepDurationBucket>): Double {
    val maxVal = buckets.filter(SleepDurationBucket::hasData)
        .maxOfOrNull(SleepDurationBucket::totalSleepHours)
        ?: return 8.0
    return ceil(maxVal + 0.5).coerceAtLeast(8.0)
}

internal fun monthlySleepAxisRange(buckets: List<SleepDurationBucket>): SleepDurationAxisRange {
    val values = buckets.filter(SleepDurationBucket::hasData)
        .map(SleepDurationBucket::totalSleepHours)
    if (values.isEmpty()) return SleepDurationAxisRange(min = 6.0, max = 9.0)
    val rawMin = values.min()
    val rawMax = values.max()
    var minBound = (floor((rawMin - 0.35) * 2.0) / 2.0).coerceAtLeast(0.0)
    var maxBound = ceil((rawMax + 0.35) * 2.0) / 2.0
    if (maxBound - minBound < 1.5) {
        val mid = (minBound + maxBound) / 2.0
        minBound = (floor((mid - 0.75) * 2.0) / 2.0).coerceAtLeast(0.0)
        maxBound = minBound + 1.5
    }
    return SleepDurationAxisRange(min = minBound, max = maxBound)
}
