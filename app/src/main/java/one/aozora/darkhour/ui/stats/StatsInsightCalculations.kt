package one.aozora.darkhour.ui.stats

import one.aozora.darkhour.core.model.SleepRecord
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val SHORT_SLEEP_THRESHOLD_HOURS = 6.0
private const val MIN_CONSECUTIVE_CYCLE_HOURS = 18.0
private const val MAX_CONSECUTIVE_CYCLE_HOURS = 32.0

internal data class HourlySleepPoint(
    val hour: Int,
    val weekdayPercent: Double,
    val weekendPercent: Double,
    val overallPercent: Double,
)

internal data class HourlySleepProfile(
    val points: List<HourlySleepPoint>,
    val weekdayDays: Int,
    val weekendDays: Int,
) {
    val hasData: Boolean
        get() = weekdayDays > 0 || weekendDays > 0
}

internal data class PhaseDriftBucket(
    val startHour: Int,
    val endHour: Int,
    val transitionCount: Int,
    val medianDriftMinutes: Double,
    val meanDriftMinutes: Double,
) {
    val label: String
        get() = "%02d".format(startHour)

    val fullLabel: String
        get() = "%02d:00–%02d:00".format(startHour, endHour)

    val hasData: Boolean
        get() = transitionCount > 0
}

internal data class PhaseDriftBreakdown(
    val buckets: List<PhaseDriftBucket>,
    val overallMedianDriftMinutes: Double,
    val totalTransitions: Int,
) {
    val populatedBins: Int
        get() = buckets.count(PhaseDriftBucket::hasData)

    val hasEnoughPhaseCoverage: Boolean
        get() = populatedBins >= 4 && totalTransitions >= 14
}

internal data class PhaseDriftAxisRange(
    val minMinutes: Double,
    val maxMinutes: Double,
)

internal data class SleepStagesSummary(
    val deepPercent: Int,
    val remPercent: Int,
    val lightPercent: Int,
    val deepMinutesPerDay: Double,
    val remMinutesPerDay: Double,
    val lightMinutesPerDay: Double,
    val stagedDayCount: Int,
)

internal data class SleepPatternSummary(
    val trackedDays: Int,
    val monophasicPercent: Int,
    val splitSleepPercent: Int,
    val shortSleepPercent: Int,
    val weekdayShortSleepPercent: Int?,
    val weekendShortSleepPercent: Int?,
)

internal fun calculateHourlySleepProfile(records: List<SleepRecord>): HourlySleepProfile {
    if (records.isEmpty()) {
        return HourlySleepProfile(
            points = (0..23).map { HourlySleepPoint(it, 0.0, 0.0, 0.0) },
            weekdayDays = 0,
            weekendDays = 0,
        )
    }

    val trackedDays = trackedCalendarDaysByEndDate(records)
    val weekdayDays = trackedDays.count { !it.dayOfWeek.isWeekend() }
    val weekendDays = trackedDays.size - weekdayDays
    val weekdayMinutes = DoubleArray(24)
    val weekendMinutes = DoubleArray(24)

    for (record in records) {
        if (!record.endTime.isAfter(record.startTime)) continue
        val offset = record.startZoneOffset ?: record.endZoneOffset ?: ZoneOffset.UTC
        var cursor = record.startTime.atOffset(offset)
        val endLocal = record.endTime.atOffset(offset)
        while (cursor.isBefore(endLocal)) {
            val nextHour = cursor.truncatedTo(ChronoUnit.HOURS).plusHours(1)
            val segmentEnd = if (nextHour.isBefore(endLocal)) nextHour else endLocal
            val minutes = Duration.between(cursor, segmentEnd).toMillis() / 60_000.0
            val hour = cursor.hour
            if (cursor.dayOfWeek.isWeekend()) {
                weekendMinutes[hour] += minutes
            } else {
                weekdayMinutes[hour] += minutes
            }
            cursor = segmentEnd
        }
    }

    val points = (0..23).map { hour ->
        val wdPct = if (weekdayDays > 0) {
            (weekdayMinutes[hour] / (weekdayDays * 60.0) * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }
        val wePct = if (weekendDays > 0) {
            (weekendMinutes[hour] / (weekendDays * 60.0) * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }
        val allPct = if (trackedDays.isNotEmpty()) {
            ((weekdayMinutes[hour] + weekendMinutes[hour]) / (trackedDays.size * 60.0) * 100.0)
                .coerceIn(0.0, 100.0)
        } else {
            0.0
        }
        HourlySleepPoint(
            hour = hour,
            weekdayPercent = wdPct,
            weekendPercent = wePct,
            overallPercent = allPct,
        )
    }
    return HourlySleepProfile(
        points = points,
        weekdayDays = weekdayDays,
        weekendDays = weekendDays,
    )
}

internal fun calculateBedtimeHourSleepDuration(records: List<SleepRecord>): SleepDurationBreakdown {
    val mainSleeps = records.filter(SleepRecord::isMainSleep)
    val binStarts = (0 until 24 step 2).toList()
    if (mainSleeps.isEmpty()) {
        return SleepDurationBreakdown(
            buckets = binStarts.map { start ->
                SleepDurationBucket(
                    label = "%02d".format(start),
                    fullLabel = "%02d:00–%02d:00".format(start, start + 2),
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
            countUnit = "sleeps",
        )
    }

    data class BinAcc(
        var count: Int = 0,
        var deepHours: Double = 0.0,
        var remHours: Double = 0.0,
        var lightHours: Double = 0.0,
        var timeInBedHours: Double = 0.0,
        var shortCount: Int = 0,
    )

    val accumulators = Array(12) { BinAcc() }
    var hasStages = false
    var totalAsleepHours = 0.0
    for (record in mainSleeps) {
        val offset = record.startZoneOffset ?: record.endZoneOffset ?: ZoneOffset.UTC
        val startHour = record.startTime.atOffset(offset).hour
        val binIndex = (startHour / 2).coerceIn(0, 11)
        val split = record.stageHoursSplit()
        if (split.hasSpecificStages) hasStages = true
        val asleepH = split.deepHours + split.remHours + split.lightHours
        val acc = accumulators[binIndex]
        acc.count += 1
        acc.deepHours += split.deepHours
        acc.remHours += split.remHours
        acc.lightHours += split.lightHours
        acc.timeInBedHours += record.durationHours
        if (asleepH < SHORT_SLEEP_THRESHOLD_HOURS) acc.shortCount += 1
        totalAsleepHours += asleepH
    }

    val buckets = binStarts.mapIndexed { index, start ->
        val acc = accumulators[index]
        val count = acc.count
        if (count == 0) {
            SleepDurationBucket(
                label = "%02d".format(start),
                fullLabel = "%02d:00–%02d:00".format(start, start + 2),
                dayCount = 0,
                totalSleepHours = 0.0,
                mainSleepHours = 0.0,
                napHours = 0.0,
                timeInBedHours = 0.0,
            )
        } else {
            val deepAvg = acc.deepHours / count
            val remAvg = acc.remHours / count
            val lightAvg = acc.lightHours / count
            val totalAvg = deepAvg + remAvg + lightAvg
            SleepDurationBucket(
                label = "%02d".format(start),
                fullLabel = "%02d:00–%02d:00".format(start, start + 2),
                dayCount = count,
                totalSleepHours = totalAvg,
                mainSleepHours = totalAvg,
                napHours = 0.0,
                timeInBedHours = acc.timeInBedHours / count,
                deepHours = deepAvg,
                remHours = remAvg,
                lightHours = lightAvg,
                shortSleepPercent = (acc.shortCount * 100.0 / count).roundToInt(),
            )
        }
    }

    return SleepDurationBreakdown(
        buckets = buckets,
        overallMeanHours = totalAsleepHours / mainSleeps.size,
        hasNaps = false,
        hasStages = hasStages,
        countUnit = "sleeps",
    )
}

internal fun calculatePhaseDriftBreakdown(records: List<SleepRecord>): PhaseDriftBreakdown {
    val primaryByDate = LinkedHashMap<LocalDate, SleepRecord>()
    for (record in records) {
        if (!record.isMainSleep) continue
        val date = record.endLocalDate()
        val existing = primaryByDate[date]
        if (existing == null || record.minutesAsleep > existing.minutesAsleep) {
            primaryByDate[date] = record
        }
    }

    val ordered = primaryByDate.entries
        .sortedBy { it.key }
        .map { it.value }

    val binDrifts = Array(8) { ArrayList<Double>() }
    val allDrifts = ArrayList<Double>()
    for (index in 0 until ordered.lastIndex) {
        val first = ordered[index]
        val second = ordered[index + 1]
        val midFirst = first.startTime.plusMillis(first.durationMs / 2L)
        val midSecond = second.startTime.plusMillis(second.durationMs / 2L)
        val deltaHours = Duration.between(midFirst, midSecond).toMillis() / 3_600_000.0
        if (deltaHours in MIN_CONSECUTIVE_CYCLE_HOURS..MAX_CONSECUTIVE_CYCLE_HOURS) {
            val driftMinutes = (deltaHours - 24.0) * 60.0
            val offset = first.startZoneOffset ?: first.endZoneOffset ?: ZoneOffset.UTC
            val midpointHour = midFirst.atOffset(offset).hour
            val binIndex = (midpointHour / 3).coerceIn(0, 7)
            binDrifts[binIndex].add(driftMinutes)
            allDrifts.add(driftMinutes)
        }
    }

    val buckets = (0 until 8).map { binIndex ->
        val values = binDrifts[binIndex]
        val startHour = binIndex * 3
        val endHour = startHour + 3
        if (values.isEmpty()) {
            PhaseDriftBucket(
                startHour = startHour,
                endHour = endHour,
                transitionCount = 0,
                medianDriftMinutes = 0.0,
                meanDriftMinutes = 0.0,
            )
        } else {
            PhaseDriftBucket(
                startHour = startHour,
                endHour = endHour,
                transitionCount = values.size,
                medianDriftMinutes = values.median(),
                meanDriftMinutes = values.average(),
            )
        }
    }

    return PhaseDriftBreakdown(
        buckets = buckets,
        overallMedianDriftMinutes = if (allDrifts.isEmpty()) 0.0 else allDrifts.median(),
        totalTransitions = allDrifts.size,
    )
}

internal fun phaseDriftAxisRange(buckets: List<PhaseDriftBucket>): PhaseDriftAxisRange {
    val values = buckets.filter(PhaseDriftBucket::hasData).map(PhaseDriftBucket::medianDriftMinutes)
    if (values.isEmpty()) return PhaseDriftAxisRange(minMinutes = 0.0, maxMinutes = 120.0)
    val rawMin = minOf(0.0, values.min())
    val rawMax = maxOf(0.0, values.max())
    val minBound = if (rawMin < 0.0) floor((rawMin - 10.0) / 30.0) * 30.0 else 0.0
    val maxBound = if (rawMax > 0.0) (ceil((rawMax + 10.0) / 30.0) * 30.0).coerceAtLeast(60.0) else 0.0
    return PhaseDriftAxisRange(minMinutes = minBound, maxMinutes = maxBound)
}

internal fun calculateSleepStagesSummary(records: List<SleepRecord>): SleepStagesSummary? {
    val stagedRecords = records.filter { record ->
        val stages = record.stages
        stages != null && (stages.deep > 0 || stages.rem > 0) && record.minutesAsleep > 0
    }
    if (stagedRecords.isEmpty()) return null

    var totalDeep = 0.0
    var totalRem = 0.0
    var totalLight = 0.0
    val stagedDates = hashSetOf<LocalDate>()
    for (record in stagedRecords) {
        val split = record.stageHoursSplit()
        totalDeep += split.deepHours * 60.0
        totalRem += split.remHours * 60.0
        totalLight += split.lightHours * 60.0
        stagedDates.add(record.endLocalDate())
    }
    val totalMinutes = totalDeep + totalRem + totalLight
    if (totalMinutes <= 0.0 || stagedDates.isEmpty()) return null

    val deepPct = (totalDeep / totalMinutes * 100.0).roundToInt()
    val remPct = (totalRem / totalMinutes * 100.0).roundToInt()
    val lightPct = (100 - deepPct - remPct).coerceAtLeast(0)
    val dayCount = stagedDates.size
    return SleepStagesSummary(
        deepPercent = deepPct,
        remPercent = remPct,
        lightPercent = lightPct,
        deepMinutesPerDay = totalDeep / dayCount,
        remMinutesPerDay = totalRem / dayCount,
        lightMinutesPerDay = totalLight / dayCount,
        stagedDayCount = dayCount,
    )
}

internal fun calculateSleepPatternSummary(records: List<SleepRecord>): SleepPatternSummary? {
    val trackedDays = trackedCalendarDaysByEndDate(records)
    if (trackedDays.isEmpty()) return null

    val recordsByDate = records.groupBy(SleepRecord::endLocalDate)
    var monophasicDays = 0
    var splitDays = 0
    var shortDays = 0
    var weekdayCount = 0
    var weekdayShort = 0
    var weekendCount = 0
    var weekendShort = 0

    for (date in trackedDays) {
        val dayRecords = recordsByDate[date].orEmpty()
        when {
            dayRecords.size == 1 -> monophasicDays += 1
            dayRecords.size >= 2 -> splitDays += 1
        }
        val asleepHours = dayRecords.sumOf { it.minutesAsleep.coerceAtLeast(0) } / 60.0
        val isShort = asleepHours < SHORT_SLEEP_THRESHOLD_HOURS
        if (isShort) shortDays += 1
        if (date.dayOfWeek.isWeekend()) {
            weekendCount += 1
            if (isShort) weekendShort += 1
        } else {
            weekdayCount += 1
            if (isShort) weekdayShort += 1
        }
    }

    val total = trackedDays.size.toDouble()
    return SleepPatternSummary(
        trackedDays = trackedDays.size,
        monophasicPercent = (monophasicDays * 100.0 / total).roundToInt(),
        splitSleepPercent = (splitDays * 100.0 / total).roundToInt(),
        shortSleepPercent = (shortDays * 100.0 / total).roundToInt(),
        weekdayShortSleepPercent = weekdayCount.takeIf { it > 0 }
            ?.let { (weekdayShort * 100.0 / it).roundToInt() },
        weekendShortSleepPercent = weekendCount.takeIf { it > 0 }
            ?.let { (weekendShort * 100.0 / it).roundToInt() },
    )
}

private fun DayOfWeek.isWeekend(): Boolean =
    this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY

private fun List<Double>.median(): Double {
    val sorted = sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
}
