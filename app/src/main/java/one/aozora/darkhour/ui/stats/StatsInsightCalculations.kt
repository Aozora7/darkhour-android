package one.aozora.darkhour.ui.stats

import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.model.SleepRecord
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private const val SHORT_SLEEP_THRESHOLD_HOURS = 6.0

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

    val overallMeanPercent: Double
        get() = if (hasData && points.isNotEmpty()) {
            points.map(HourlySleepPoint::overallPercent).average()
        } else {
            0.0
        }
}

internal data class RangedCircadianSummary(
    val tau: Double,
    val dailyDrift: Double,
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
    val singleSleepDays: Int,
    val twoSleepDays: Int,
    val threePlusSleepDays: Int,
    val singleSleepPercent: Int,
    val twoSleepPercent: Int,
    val threePlusSleepPercent: Int,
    val shortSleepPercent: Int,
    val weekdayShortSleepPercent: Int?,
    val weekendShortSleepPercent: Int?,
) {
    val hasEpisodes: Boolean
        get() = singleSleepDays + twoSleepDays + threePlusSleepDays > 0
}

internal fun calculateRangedCircadianSummary(
    analysis: CircadianAnalysis,
    range: ResolvedPeriodogramMonthRange?,
    isFullRange: Boolean,
): RangedCircadianSummary {
    if (isFullRange || range == null) {
        return RangedCircadianSummary(
            tau = analysis.globalTau,
            dailyDrift = analysis.globalDailyDrift,
        )
    }
    val observed = analysis.days.filter { day ->
        !day.isForecast &&
            !day.isGap &&
            day.confidenceScore > 0.0 &&
            YearMonth.from(day.date) in range.oldest..range.newest
    }
    if (observed.isEmpty()) {
        return RangedCircadianSummary(tau = 24.0, dailyDrift = 0.0)
    }
    return RangedCircadianSummary(
        tau = observed.map { it.localTau }.average(),
        dailyDrift = observed.map { it.localDrift }.average(),
    )
}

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
    var singleSleepDays = 0
    var twoSleepDays = 0
    var threePlusSleepDays = 0
    var shortDays = 0
    var weekdayCount = 0
    var weekdayShort = 0
    var weekendCount = 0
    var weekendShort = 0

    for (date in trackedDays) {
        val dayRecords = recordsByDate[date].orEmpty()
        when (dayRecords.size) {
            1 -> singleSleepDays += 1
            2 -> twoSleepDays += 1
            else -> if (dayRecords.size >= 3) threePlusSleepDays += 1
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

    val episodeDays = singleSleepDays + twoSleepDays + threePlusSleepDays
    val (singlePct, twoPct, threePlusPct) = if (episodeDays > 0) {
        val single = (singleSleepDays * 100.0 / episodeDays).roundToInt()
        val two = (twoSleepDays * 100.0 / episodeDays).roundToInt()
        val threePlus = (100 - single - two).coerceAtLeast(0)
        Triple(single, two, threePlus)
    } else {
        Triple(0, 0, 0)
    }
    val total = trackedDays.size.toDouble()
    return SleepPatternSummary(
        trackedDays = trackedDays.size,
        singleSleepDays = singleSleepDays,
        twoSleepDays = twoSleepDays,
        threePlusSleepDays = threePlusSleepDays,
        singleSleepPercent = singlePct,
        twoSleepPercent = twoPct,
        threePlusSleepPercent = threePlusPct,
        shortSleepPercent = (shortDays * 100.0 / total).roundToInt(),
        weekdayShortSleepPercent = weekdayCount.takeIf { it > 0 }
            ?.let { (weekdayShort * 100.0 / it).roundToInt() },
        weekendShortSleepPercent = weekendCount.takeIf { it > 0 }
            ?.let { (weekendShort * 100.0 / it).roundToInt() },
    )
}

private fun DayOfWeek.isWeekend(): Boolean =
    this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY
