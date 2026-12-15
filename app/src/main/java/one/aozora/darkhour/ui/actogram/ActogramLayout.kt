package one.aozora.darkhour.ui.actogram

import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.core.model.SleepStages
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class ActogramStageBlock(
    val startHour: Double,
    val endHour: Double,
    val level: SleepStageLevel,
)

data class ActogramSleepBlock(
    val startHour: Double,
    val endHour: Double,
    val sleepScore: Double?,
    val isMainSleep: Boolean,
    val stages: List<ActogramStageBlock>,
    val selection: ActogramSelection.Sleep,
)

data class ActogramOverlayBlock(
    val startHour: Double,
    val endHour: Double,
    val confidence: Double,
    val isForecast: Boolean,
    val isGap: Boolean,
    val selection: ActogramSelection.Circadian,
)

data class ActogramScheduleBlock(
    val entryId: Long,
    val startHour: Double,
    val endHour: Double,
    val color: Long,
    val selection: ActogramSelection.Schedule,
)

sealed interface ActogramSelection {
    data class Sleep(
        val logId: Long,
        val startTime: Instant,
        val endTime: Instant,
        val startZoneOffset: ZoneOffset,
        val endZoneOffset: ZoneOffset,
        val sleepScore: Double?,
        val stages: SleepStages?,
        val isMainSleep: Boolean,
    ) : ActogramSelection

    data class Circadian(
        val date: LocalDate,
        val startTime: Instant,
        val endTime: Instant,
        val zoneOffset: ZoneOffset,
        val confidence: Double,
        val isForecast: Boolean,
    ) : ActogramSelection

    data class Schedule(
        val entry: ScheduleEntry,
        val occurrenceStart: Instant,
        val occurrenceEnd: Instant,
        val zoneOffset: ZoneOffset,
    ) : ActogramSelection
}

data class ActogramRow(
    val date: LocalDate,
    val startTime: Instant,
    val zoneOffset: ZoneOffset,
    val sleeps: List<ActogramSleepBlock>,
    val overlays: List<ActogramOverlayBlock>,
    val schedules: List<ActogramScheduleBlock>,
)

data class ActogramLayout(
    val rows: List<ActogramRow>,
    val rowHours: Double,
    val hasRealData: Boolean,
    val zoneOffset: ZoneOffset,
    val hiddenChronologicalTailRows: Int = 0,
)

object ActogramLayoutEngine {
    fun build(
        records: List<SleepRecord>,
        circadianDays: List<CircadianDay> = emptyList(),
        scheduleEntries: List<ScheduleEntry> = emptyList(),
        rowHours: Double = 24.0,
        minimumRows: Int = 7,
        referenceDate: LocalDate = LocalDate.now(),
    ): ActogramLayout {
        require(rowHours > 0.0)
        require(minimumRows > 0)

        return if (!isTauMode(rowHours)) {
            buildCalendarRows(records, circadianDays, scheduleEntries, minimumRows, referenceDate)
        } else {
            buildFixedDurationRows(records, circadianDays, scheduleEntries, rowHours, minimumRows, referenceDate)
        }
    }

    fun withScheduleEntries(
        layout: ActogramLayout,
        scheduleEntries: List<ScheduleEntry>,
    ): ActogramLayout {
        if (layout.rows.isEmpty()) return layout
        val rowDurationMs = (layout.rowHours * 3_600_000.0).roundToLong()
        val rows = layout.rows.mapIndexed { index, row ->
            val rowEnd = layout.rows.getOrNull(index + 1)?.startTime
                ?: row.startTime.plusMillis(rowDurationMs)
            row.copy(
                schedules = scheduleEntries.toScheduleBlocks(
                    rowStart = row.startTime,
                    rowEnd = rowEnd,
                    zoneOffset = row.zoneOffset,
                ),
            )
        }
        return layout.copy(rows = rows)
    }

    private fun buildCalendarRows(
        records: List<SleepRecord>,
        circadianDays: List<CircadianDay>,
        scheduleEntries: List<ScheduleEntry>,
        minimumRows: Int,
        referenceDate: LocalDate,
    ): ActogramLayout {
        val recordDates = records.flatMap { record ->
            val startOffset = record.startZoneOffset ?: ZoneOffset.UTC
            val endOffset = record.endZoneOffset ?: startOffset
            listOf(
                record.dateOfSleep,
                record.startTime.atOffset(startOffset).toLocalDate(),
                record.endTime.atOffset(endOffset).toLocalDate(),
            )
        }
        val circadianDates = circadianDays.flatMap { day ->
            if (day.isGap) {
                listOf(day.date)
            } else {
                day.coveredCalendarDates()
            }
        }
        val scheduleDates = scheduleEntries.mapNotNull { it.date }
        val allDates = recordDates + circadianDates + scheduleDates
        val lastDate = allDates.maxOrNull() ?: referenceDate
        val naturalFirstDate = allDates.minOrNull() ?: lastDate
        val paddedFirstDate = lastDate.minusDays((minimumRows - 1).toLong())
        val firstDate = minOf(naturalFirstDate, paddedFirstDate)
        val dates = generateSequence(firstDate) { current ->
            if (current < lastDate) current.plusDays(1) else null
        }.toList()
        val offsetByDate = resolveCalendarRowOffsets(records, dates)
        val recordsByDate = records.toCalendarRecordCandidates()
        val circadianByDate = circadianDays.toCalendarCircadianCandidates()

        val rows = dates.map { date ->
            val offset = offsetByDate.getValue(date)
            val rowStart = date.atStartOfDay().toInstant(offset)
            val rowEnd = date.plusDays(1).atStartOfDay().toInstant(offset)
            val sleeps = recordsByDate[date].orEmpty().mapNotNull { record ->
                record.toBlock(rowStart, rowEnd)
            }
            val overlays = circadianByDate[date].orEmpty().flatMap { circadian ->
                circadian.toCalendarOverlays(
                    rowStart = rowStart,
                    rowEnd = rowEnd,
                    dayMidnight = circadian.date.atStartOfDay().toInstant(offset),
                    zoneOffset = offset,
                )
            }.withoutOverlappingCircadianOverlays()
            ActogramRow(
                date = date,
                startTime = rowStart,
                zoneOffset = offset,
                sleeps = sleeps,
                overlays = overlays,
                schedules = scheduleEntries.toScheduleBlocks(rowStart, rowEnd, offset),
            )
        }

        return ActogramLayout(
            rows = rows,
            rowHours = 24.0,
            hasRealData = records.isNotEmpty(),
            zoneOffset = rows.lastOrNull()?.zoneOffset ?: ZoneOffset.UTC,
        )
    }

    private fun resolveCalendarRowOffsets(
        records: List<SleepRecord>,
        dates: List<LocalDate>,
    ): Map<LocalDate, ZoneOffset> {
        if (dates.isEmpty()) return emptyMap()

        val sortedRecords = records.sortedBy { it.startTime }
        val knownOffsets = mutableMapOf<LocalDate, ZoneOffset>()

        sortedRecords.forEach { record ->
            val startOffset = record.startZoneOffset ?: return@forEach
            val startDate = record.startTime.atOffset(startOffset).toLocalDate()
            knownOffsets.putIfAbsent(startDate, startOffset)
        }
        sortedRecords.forEach { record ->
            val endOffset = record.endZoneOffset ?: record.startZoneOffset ?: return@forEach
            val endDate = record.endTime.atOffset(endOffset).toLocalDate()
            knownOffsets.putIfAbsent(endDate, endOffset)
        }
        sortedRecords.forEach { record ->
            val startOffset = record.startZoneOffset ?: return@forEach
            knownOffsets.putIfAbsent(record.dateOfSleep, startOffset)
            val endOffset = record.endZoneOffset ?: startOffset
            val startDate = record.startTime.atOffset(startOffset).toLocalDate()
            val endDate = record.endTime.atOffset(endOffset).toLocalDate()
            var current = startDate.plusDays(1)
            while (current < endDate) {
                knownOffsets.putIfAbsent(current, startOffset)
                current = current.plusDays(1)
            }
        }

        val earliestKnownOffset = knownOffsets.minByOrNull { it.key }?.value ?: ZoneOffset.UTC
        val resolved = LinkedHashMap<LocalDate, ZoneOffset>(dates.size)
        var currentOffset = earliestKnownOffset
        dates.forEach { date ->
            val known = knownOffsets[date]
            if (known != null) {
                currentOffset = known
            }
            resolved[date] = currentOffset
        }
        return resolved
    }

    private fun buildFixedDurationRows(
        records: List<SleepRecord>,
        circadianDays: List<CircadianDay>,
        scheduleEntries: List<ScheduleEntry>,
        rowHours: Double,
        minimumRows: Int,
        referenceDate: LocalDate,
    ): ActogramLayout {
        val fallbackOffset = records.firstNotNullOfOrNull { it.startZoneOffset } ?: ZoneOffset.UTC
        val circadianWindows = circadianDays.mapNotNull { it.circadianWindow(fallbackOffset) }
        val firstDate = listOfNotNull(
            records.minOfOrNull { it.startTime }?.atOffset(fallbackOffset)?.toLocalDate(),
            circadianWindows.minOfOrNull { it.start.atOffset(fallbackOffset).toLocalDate() },
            scheduleEntries.mapNotNull { it.date }.minOrNull(),
        ).minOrNull()
            ?: referenceDate
        val origin = firstDate.atStartOfDay().toInstant(fallbackOffset)
        val rowDurationMs = (rowHours * 3_600_000.0).roundToLong()
        val lastRecordInstant = records.maxOfOrNull { it.endTime }
        val lastCircadianInstant = circadianWindows.maxOfOrNull { it.end }
        val lastScheduleInstant = scheduleEntries.mapNotNull { entry ->
            entry.date?.let { date -> entry.occurrenceEnd(date, fallbackOffset) }
        }.maxOrNull()
        val naturalEnd = listOfNotNull(lastRecordInstant, lastCircadianInstant, lastScheduleInstant).maxOrNull()
            ?: origin.plusMillis(rowDurationMs)
        val naturalCount = ceil(
            Duration.between(origin, naturalEnd).toMillis().coerceAtLeast(1L).toDouble() / rowDurationMs,
        ).toInt()
        val rowCount = maxOf(minimumRows, naturalCount)
        val recordsByRow = records.toFixedDurationRecordCandidates(
            origin = origin,
            rowDurationMs = rowDurationMs,
            rowCount = rowCount,
        )
        val circadianByRow = circadianWindows.toFixedDurationCircadianCandidates(
            origin = origin,
            rowDurationMs = rowDurationMs,
            rowCount = rowCount,
        )

        val rows = (0 until rowCount).map { index ->
            val rowStart = origin.plusMillis(index * rowDurationMs)
            val rowEnd = rowStart.plusMillis(rowDurationMs)
            val localStart = rowStart.atOffset(fallbackOffset)
            val date = localStart.toLocalDate()

            ActogramRow(
                date = date,
                startTime = rowStart,
                zoneOffset = fallbackOffset,
                sleeps = recordsByRow[index].mapNotNull { it.toBlock(rowStart, rowEnd) },
                overlays = circadianByRow[index].flatMap { window ->
                    window.toFixedDurationOverlays(rowStart, rowEnd)
                }.withoutOverlappingCircadianOverlays(),
                schedules = scheduleEntries.toScheduleBlocks(rowStart, rowEnd, fallbackOffset),
            )
        }

        return ActogramLayout(
            rows = rows,
            rowHours = rowHours,
            hasRealData = records.isNotEmpty(),
            zoneOffset = fallbackOffset,
        )
    }

    private fun List<SleepRecord>.toCalendarRecordCandidates(): Map<LocalDate, List<SleepRecord>> {
        if (isEmpty()) return emptyMap()
        val candidates = mutableMapOf<LocalDate, MutableList<SleepRecord>>()
        forEach { record ->
            val startOffset = record.startZoneOffset ?: ZoneOffset.UTC
            val endOffset = record.endZoneOffset ?: startOffset
            val startDate = record.startTime.atOffset(startOffset).toLocalDate()
            val endDate = record.endTime.atOffset(endOffset).toLocalDate()
            val dates = buildSet {
                add(record.dateOfSleep)
                var current = startDate
                while (current <= endDate) {
                    add(current)
                    current = current.plusDays(1)
                }
            }
            dates.forEach { date ->
                candidates.getOrPut(date) { mutableListOf() }.add(record)
            }
        }
        return candidates
    }

    private fun List<SleepRecord>.toFixedDurationRecordCandidates(
        origin: Instant,
        rowDurationMs: Long,
        rowCount: Int,
    ): List<List<SleepRecord>> {
        if (rowCount <= 0) return emptyList()
        val buckets = List(rowCount) { mutableListOf<SleepRecord>() }
        if (isEmpty() || rowDurationMs <= 0L) return buckets

        forEach { record ->
            if (record.endTime <= record.startTime) return@forEach
            val firstIndex = floor(
                Duration.between(origin, record.startTime).toMillis().toDouble() / rowDurationMs,
            ).toInt()
            val lastIndex = floor(
                (Duration.between(origin, record.endTime).toMillis() - 1L).toDouble() / rowDurationMs,
            ).toInt()
            val first = max(0, firstIndex)
            val last = min(rowCount - 1, lastIndex)
            if (first <= last) {
                for (index in first..last) {
                    buckets[index].add(record)
                }
            }
        }
        return buckets
    }

    private fun List<CircadianDay>.toCalendarCircadianCandidates(): Map<LocalDate, List<CircadianDay>> {
        if (isEmpty()) return emptyMap()
        val candidates = mutableMapOf<LocalDate, MutableList<CircadianDay>>()
        forEach { day ->
            if (!day.isGap) {
                day.coveredCalendarDates().forEach { date ->
                    candidates.getOrPut(date) { mutableListOf() }.add(day)
                }
            }
        }
        return candidates
    }

    private data class CircadianWindow(
        val day: CircadianDay,
        val start: Instant,
        val end: Instant,
        val zoneOffset: ZoneOffset,
    )

    private fun List<CircadianWindow>.toFixedDurationCircadianCandidates(
        origin: Instant,
        rowDurationMs: Long,
        rowCount: Int,
    ): List<List<CircadianWindow>> {
        if (rowCount <= 0) return emptyList()
        val buckets = List(rowCount) { mutableListOf<CircadianWindow>() }
        if (isEmpty() || rowDurationMs <= 0L) return buckets

        forEach { window ->
            val firstIndex = floor(
                Duration.between(origin, window.start).toMillis().toDouble() / rowDurationMs,
            ).toInt()
            val lastIndex = floor(
                (Duration.between(origin, window.end).toMillis() - 1L).toDouble() / rowDurationMs,
            ).toInt()
            val first = max(0, firstIndex)
            val last = min(rowCount - 1, lastIndex)
            if (first <= last) {
                for (index in first..last) {
                    buckets[index].add(window)
                }
            }
        }
        return buckets
    }

    private fun CircadianDay.circadianWindow(zoneOffset: ZoneOffset): CircadianWindow? {
        if (isGap) return null

        val dayMidnight = date.atStartOfDay().toInstant(zoneOffset)
        val nightStart = dayMidnight.plusMillis((nightStartHour * 3_600_000.0).roundToLong())
        var nightEnd = dayMidnight.plusMillis((nightEndHour * 3_600_000.0).roundToLong())
        while (nightEnd <= nightStart) {
            nightEnd = nightEnd.plus(Duration.ofDays(1))
        }
        return CircadianWindow(
            day = this,
            start = nightStart,
            end = nightEnd,
            zoneOffset = zoneOffset,
        )
    }

    private fun CircadianDay.toCalendarOverlays(
        rowStart: Instant,
        rowEnd: Instant,
        dayMidnight: Instant,
        zoneOffset: ZoneOffset,
    ): List<ActogramOverlayBlock> {
        if (isGap) return emptyList()

        val nightStart = dayMidnight.plusMillis((nightStartHour * 3_600_000.0).roundToLong())
        var nightEnd = dayMidnight.plusMillis((nightEndHour * 3_600_000.0).roundToLong())
        while (nightEnd <= nightStart) {
            nightEnd = nightEnd.plus(Duration.ofDays(1))
        }
        val selection = ActogramSelection.Circadian(
            date = date,
            startTime = nightStart,
            endTime = nightEnd,
            zoneOffset = zoneOffset,
            confidence = confidenceScore,
            isForecast = isForecast,
        )

        val clippedStart = maxOf(nightStart, rowStart)
        val clippedEnd = minOf(nightEnd, rowEnd)
        if (clippedEnd <= clippedStart) return emptyList()

        return listOf(
            ActogramOverlayBlock(
                startHour = hoursBetween(rowStart, clippedStart),
                endHour = hoursBetween(rowStart, clippedEnd),
                confidence = overlayConfidence,
                isForecast = isForecast,
                isGap = false,
                selection = selection,
            ),
        )
    }

    private fun List<ActogramOverlayBlock>.withoutOverlappingCircadianOverlays(): List<ActogramOverlayBlock> {
        if (size < 2) return this

        val result = mutableListOf<ActogramOverlayBlock>()
        for (overlay in sortedWith(compareBy<ActogramOverlayBlock> { it.startHour }.thenBy { it.endHour })) {
            val previous = result.lastOrNull()
            if (previous == null || overlay.startHour >= previous.endHour) {
                result += overlay
                continue
            }

            if (overlay.endHour > previous.endHour) {
                result += overlay.copy(startHour = previous.endHour)
            }
        }
        return result
    }

    private fun CircadianDay.coveredCalendarDates(): List<LocalDate> {
        var endHour = nightEndHour
        while (endHour <= nightStartHour) {
            endHour += 24.0
        }
        val firstOffset = floor(nightStartHour / 24.0).toLong()
        val lastOffset = floor((endHour - 0.000001) / 24.0).toLong()
        return (firstOffset..lastOffset).map { date.plusDays(it) }
    }

    private fun CircadianWindow.toFixedDurationOverlays(
        rowStart: Instant,
        rowEnd: Instant,
    ): List<ActogramOverlayBlock> {
        val clippedStart = maxOf(start, rowStart)
        val clippedEnd = minOf(end, rowEnd)
        if (clippedEnd <= clippedStart) return emptyList()

        return listOf(ActogramOverlayBlock(
            startHour = hoursBetween(rowStart, clippedStart),
            endHour = hoursBetween(rowStart, clippedEnd),
            confidence = day.overlayConfidence,
            isForecast = day.isForecast,
            isGap = false,
            selection = ActogramSelection.Circadian(
                date = day.date,
                startTime = start,
                endTime = end,
                zoneOffset = zoneOffset,
                confidence = day.confidenceScore,
                isForecast = day.isForecast,
            ),
        ))
    }

    private fun SleepRecord.toBlock(rowStart: Instant, rowEnd: Instant): ActogramSleepBlock? {
        val clippedStart = maxOf(startTime, rowStart)
        val clippedEnd = minOf(endTime, rowEnd)
        if (clippedEnd <= clippedStart) return null

        val stages = stageData.mapNotNull { stage ->
            val stageStart = maxOf(stage.startTime, rowStart)
            val stageEnd = minOf(stage.startTime.plusSeconds(stage.seconds.toLong()), rowEnd)
            if (stageEnd <= stageStart) {
                null
            } else {
                ActogramStageBlock(
                    startHour = hoursBetween(rowStart, stageStart),
                    endHour = hoursBetween(rowStart, stageEnd),
                    level = stage.level,
                )
            }
        }

        return ActogramSleepBlock(
            startHour = hoursBetween(rowStart, clippedStart),
            endHour = hoursBetween(rowStart, clippedEnd),
            sleepScore = sleepScore,
            isMainSleep = isMainSleep,
            stages = stages,
            selection = ActogramSelection.Sleep(
                logId = logId,
                startTime = startTime,
                endTime = endTime,
                startZoneOffset = startZoneOffset ?: ZoneOffset.UTC,
                endZoneOffset = endZoneOffset ?: startZoneOffset ?: ZoneOffset.UTC,
                sleepScore = sleepScore,
                stages = stageSummaryOrNull(),
                isMainSleep = isMainSleep,
            ),
        )
    }

    private fun SleepRecord.stageSummaryOrNull(): SleepStages? {
        stages?.let { return it }
        if (stageData.isEmpty()) return null

        val minutesByStage = stageData
            .groupBy { it.level }
            .mapValues { (_, intervals) -> intervals.sumOf { it.seconds } / 60 }
        return SleepStages(
            deep = minutesByStage[SleepStageLevel.DEEP] ?: 0,
            light = minutesByStage[SleepStageLevel.LIGHT] ?: 0,
            rem = minutesByStage[SleepStageLevel.REM] ?: 0,
            wake = minutesByStage[SleepStageLevel.WAKE] ?: minutesAwake,
        )
    }

    private fun hoursBetween(start: Instant, end: Instant): Double =
        Duration.between(start, end).toMillis() / 3_600_000.0

    private fun List<ScheduleEntry>.toScheduleBlocks(
        rowStart: Instant,
        rowEnd: Instant,
        zoneOffset: ZoneOffset,
    ): List<ActogramScheduleBlock> {
        if (isEmpty()) return emptyList()
        val firstDate = rowStart.atOffset(zoneOffset).toLocalDate().minusDays(1)
        val lastDate = rowEnd.atOffset(zoneOffset).toLocalDate().plusDays(1)
        val dates = generateSequence(firstDate) { current ->
            if (current < lastDate) current.plusDays(1) else null
        }.toList()

        return flatMap { entry ->
            if (!entry.enabled) {
                emptyList()
            } else {
                dates.mapNotNull { date -> entry.toScheduleBlock(date, rowStart, rowEnd, zoneOffset) }
            }
        }
    }

    private fun ScheduleEntry.toScheduleBlock(
        date: LocalDate,
        rowStart: Instant,
        rowEnd: Instant,
        zoneOffset: ZoneOffset,
    ): ActogramScheduleBlock? {
        if (daysOfWeek.isEmpty() && this.date != date) return null
        if (daysOfWeek.isNotEmpty() && date.dayOfWeek !in daysOfWeek) return null

        val start = occurrenceStart(date, zoneOffset)
        val end = occurrenceEnd(date, zoneOffset)
        val clippedStart = maxOf(start, rowStart)
        val clippedEnd = minOf(end, rowEnd)
        if (clippedEnd <= clippedStart) return null

        return ActogramScheduleBlock(
            entryId = id,
            startHour = hoursBetween(rowStart, clippedStart),
            endHour = hoursBetween(rowStart, clippedEnd),
            color = color,
            selection = ActogramSelection.Schedule(
                entry = this,
                occurrenceStart = start,
                occurrenceEnd = end,
                zoneOffset = zoneOffset,
            ),
        )
    }

    private fun ScheduleEntry.occurrenceStart(date: LocalDate, zoneOffset: ZoneOffset): Instant =
        LocalDateTime.of(date, startTime).toInstant(zoneOffset)

    private fun ScheduleEntry.occurrenceEnd(date: LocalDate, zoneOffset: ZoneOffset): Instant {
        val endDate = if (endTime <= startTime) date.plusDays(1) else date
        return LocalDateTime.of(endDate, endTime).toInstant(zoneOffset)
    }

}
