package one.aozora.darkhour.core.circadian.circular

import one.aozora.darkhour.core.circadian.CircadianConfidence
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.circadian.DurationObservation
import one.aozora.darkhour.core.circadian.DurationSmoothingConfig
import one.aozora.darkhour.core.circadian.smoothDurations
import one.aozora.darkhour.core.circadian.splitIntoSegments
import one.aozora.darkhour.core.model.SleepRecord
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

fun analyzeCircadianCircularSsm(
    records: List<SleepRecord>,
    extraDays: Int = 0,
    config: CircularSsmConfig = CircularSsmConfig(),
    durationSmoothing: DurationSmoothingConfig = DurationSmoothingConfig(),
    algorithmId: String = CIRCULAR_SSM_ALGORITHM_ID,
): CircularSsmAnalysis {
    if (records.isEmpty()) return emptyAnalysis(algorithmId)

    val sorted = records.sortedBy(SleepRecord::startTime)
    val fallbackOffset = sorted.first().startZoneOffset ?: sorted.first().endZoneOffset ?: ZoneOffset.UTC
    val globalFirstDate = sorted.first().dateOfSleep
    val recordSegments = splitIntoSegments(sorted)
    val segmentAnchors = recordSegments.map { segment ->
        prepareCircularSsmAnchors(segment, globalFirstDate, fallbackOffset)
    }
    // Assign forecast days to the latest segment that has enough anchors to be
    // analyzed, so a trailing isolated record after a gap doesn't drop forecasts.
    val lastAnalyzableIndex = segmentAnchors.indexOfLast { anchors ->
        anchors.map(CircularSsmAnchor::dayNumber).distinct().size >= 2
    }
    val segments = recordSegments.mapIndexedNotNull { index, segment ->
        analyzeSegment(
            records = segment,
            anchors = segmentAnchors[index],
            globalFirstDate = globalFirstDate,
            fallbackOffset = fallbackOffset,
            extraDays = if (index == lastAnalyzableIndex) extraDays else 0,
            config = config,
            durationSmoothing = durationSmoothing,
        )
    }
    if (segments.isEmpty()) return emptyAnalysis(algorithmId)

    val days = buildList {
        segments.forEachIndexed { index, segment ->
            if (index > 0) {
                for (day in segments[index - 1].dataEndDay + 1 until segment.firstDay) {
                    add(gapDay(globalFirstDate.plusDays(day.toLong())))
                }
            }
            addAll(segment.days)
        }
    }
    val observed = days.filterNot { it.isGap || it.isForecast }
    val globalTau = observed.map(CircadianDay::localTau).average().takeIf(Double::isFinite) ?: 24.0
    return CircularSsmAnalysis(
        globalTau = globalTau,
        globalDailyDrift = globalTau - 24.0,
        days = days,
        algorithmId = algorithmId,
        anchorCount = segments.sumOf(SegmentResult::anchorCount),
    )
}

private fun computeLastRecordDay(
    records: List<SleepRecord>,
    globalFirstDate: LocalDate,
    fallbackOffset: ZoneOffset,
    realStartDate: Boolean,
): Int {
    var maxDay = Int.MIN_VALUE
    if (realStartDate) {
        for (record in records) {
            val endOffset = record.endZoneOffset ?: record.startZoneOffset ?: fallbackOffset
            val endDate = record.endTime.atOffset(endOffset).toLocalDate()
            val day = ChronoUnit.DAYS.between(globalFirstDate, endDate).toInt()
            if (day > maxDay) maxDay = day
        }
    } else {
        for (record in records) {
            val day = ChronoUnit.DAYS.between(globalFirstDate, record.dateOfSleep).toInt()
            if (day > maxDay) maxDay = day
        }
    }
    return maxDay
}

private fun analyzeSegment(
    records: List<SleepRecord>,
    anchors: List<CircularSsmAnchor>,
    globalFirstDate: LocalDate,
    fallbackOffset: ZoneOffset,
    extraDays: Int,
    config: CircularSsmConfig,
    durationSmoothing: DurationSmoothingConfig,
): SegmentResult? {
    val distinctDays = anchors.map(CircularSsmAnchor::dayNumber).distinct()
    if (distinctDays.size < 2) return null

    val firstDay = anchors.first().dayNumber
    // Extend observed days through the last record's day (not just the last
    // anchor's) so trailing short/fragmented sleeps stay observed days and
    // forecasts align with post-data actogram rows.
    val realStartDate = usesRealStartDateIndexing(records, fallbackOffset)
    val lastRecordDay = computeLastRecordDay(records, globalFirstDate, fallbackOffset, realStartDate)
    val dataEndDay = maxOf(anchors.last().dayNumber, lastRecordDay)
    val states = inferCircularSsmSegment(
        anchors = anchors,
        firstDay = firstDay,
        dataEndDay = dataEndDay,
        extraDays = extraDays,
        config = config,
    )
    if (states.isEmpty()) return null

    val bestAnchorByDay = linkedMapOf<Int, CircularSsmAnchor>()
    for (anchor in anchors) {
        val existing = bestAnchorByDay[anchor.dayNumber]
        if (existing == null || anchor.weight > existing.weight) {
            bestAnchorByDay[anchor.dayNumber] = anchor
        }
    }
    val durations = smoothDurations(
        observations = bestAnchorByDay.values.map { DurationObservation(it.dayNumber, it.record.durationHours) },
        targetDays = firstDay..states.last().dayNumber,
        config = durationSmoothing,
    )

    return SegmentResult(
        firstDay = firstDay,
        dataEndDay = dataEndDay,
        anchorCount = bestAnchorByDay.size,
        days = states.mapIndexed { index, state ->
            val duration = durations[index]
            val midpoint = state.phase
            val confidenceScore = state.concentration
            CircadianDay(
                date = globalFirstDate.plusDays(state.dayNumber.toLong()),
                nightStartHour = midpoint - duration / 2.0,
                nightEndHour = midpoint + duration / 2.0,
                confidenceScore = confidenceScore,
                confidence = when {
                    confidenceScore >= 0.6 -> CircadianConfidence.HIGH
                    confidenceScore >= 0.3 -> CircadianConfidence.MEDIUM
                    else -> CircadianConfidence.LOW
                },
                localTau = 24.0 + state.drift,
                localDrift = state.drift,
                anchorSleep = if (state.isForecast) null else bestAnchorByDay[state.dayNumber]?.record,
                isForecast = state.isForecast,
                isGap = false,
            )
        },
    )
}

private data class SegmentResult(
    val firstDay: Int,
    val dataEndDay: Int,
    val anchorCount: Int,
    val days: List<CircadianDay>,
)

private fun gapDay(date: LocalDate) = CircadianDay(
    date = date,
    nightStartHour = 0.0,
    nightEndHour = 0.0,
    confidenceScore = 0.0,
    confidence = CircadianConfidence.LOW,
    localTau = 24.0,
    localDrift = 0.0,
    isForecast = false,
    isGap = true,
)

private fun emptyAnalysis(algorithmId: String) = CircularSsmAnalysis(
    globalTau = 24.0,
    globalDailyDrift = 0.0,
    days = emptyList(),
    algorithmId = algorithmId,
    anchorCount = 0,
)
