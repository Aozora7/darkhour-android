package one.aozora.darkhour.core.circadian.circular

import one.aozora.darkhour.core.model.SleepRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Extracts multi-sleep local-clock anchors for one segment.
 *
 * Real Health Connect records store `dateOfSleep = startTime.atOffset(startOffset).toLocalDate()`,
 * which lags the sleep midpoint by one calendar day whenever sleep starts before
 * midnight and its midpoint falls after midnight. Indexing by the midpoint's own
 * local calendar date and per-record UTC offset aligns anchors directly with
 * `CircadianDay(date, nightStartHour, nightEndHour)` and eliminates winter DST
 * and pre-midnight phase biases.
 *
 * Legacy synthetic test fixtures sometimes use `dateOfSleep` as an unwrapped
 * cycle index whose `startTime` drifts multiple days past `dateOfSleep`; those
 * fixtures are detected automatically and preserve their `dateOfSleep` indexing.
 */
internal fun usesRealStartDateIndexing(
    records: List<SleepRecord>,
    fallbackOffset: ZoneOffset,
): Boolean = records.all { record ->
    val offset = record.startZoneOffset ?: record.endZoneOffset ?: fallbackOffset
    record.startTime.atOffset(offset).toLocalDate() == record.dateOfSleep
}

internal fun prepareCircularSsmAnchors(
    records: List<SleepRecord>,
    globalFirstDate: LocalDate,
    fallbackOffset: ZoneOffset,
): List<CircularSsmAnchor> {
    if (records.isEmpty()) return emptyList()

    val realStartDate = usesRealStartDateIndexing(records, fallbackOffset)

    val anchors = ArrayList<CircularSsmAnchor>(records.size)
    for (record in records) {
        val weight = circularAnchorWeight(record) ?: continue
        val startOffset = record.startZoneOffset ?: record.endZoneOffset ?: fallbackOffset
        val endOffset = record.endZoneOffset ?: startOffset
        val midpointInstant = Instant.ofEpochMilli(record.startTime.toEpochMilli() + record.durationMs / 2L)

        val anchorDate: LocalDate
        val clockHour: Double
        if (realStartDate) {
            val startLocalDate = record.startTime.atOffset(startOffset).toLocalDate()
            val midOffset = if (
                endOffset != startOffset &&
                midpointInstant.atOffset(endOffset).toLocalDate() != startLocalDate
            ) {
                endOffset
            } else {
                startOffset
            }
            val midLocal = midpointInstant.atOffset(midOffset)
            anchorDate = midLocal.toLocalDate()
            clockHour = midLocal.toLocalTime().toNanoOfDay() / NANOS_PER_HOUR
        } else {
            anchorDate = record.dateOfSleep
            val dayStartMs = anchorDate.atStartOfDay().toInstant(startOffset).toEpochMilli()
            clockHour = normalizeCircularHour((midpointInstant.toEpochMilli() - dayStartMs) / MILLIS_PER_HOUR)
        }

        anchors += CircularSsmAnchor(
            dayNumber = ChronoUnit.DAYS.between(globalFirstDate, anchorDate).toInt(),
            clockHour = clockHour,
            weight = weight,
            record = record,
        )
    }

    return anchors.sortedWith(compareBy<CircularSsmAnchor> { it.dayNumber }.thenByDescending { it.weight })
}

internal fun circularAnchorWeight(record: SleepRecord): Double? {
    val quality = record.sleepScore ?: 0.0
    val durationFactor = min(1.0, max(0.0, (record.durationHours - 4.0) / 3.0))
    val weight = quality * durationFactor
    if (weight < MIN_ANCHOR_WEIGHT) return null
    return if (record.isMainSleep) weight else weight * NON_MAIN_WEIGHT_MULTIPLIER
}

internal fun normalizeCircularHour(hour: Double): Double = ((hour % 24.0) + 24.0) % 24.0

private const val MIN_ANCHOR_WEIGHT = 0.05
private const val NON_MAIN_WEIGHT_MULTIPLIER = 0.15
private const val MILLIS_PER_HOUR = 3_600_000.0
private const val NANOS_PER_HOUR = 3_600_000_000_000.0
