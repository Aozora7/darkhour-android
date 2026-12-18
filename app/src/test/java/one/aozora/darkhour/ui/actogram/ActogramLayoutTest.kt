package one.aozora.darkhour.ui.actogram

import androidx.compose.ui.geometry.Offset
import one.aozora.darkhour.core.circadian.CircadianConfidence
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.model.SleepStageInterval
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.ui.schedule.DEFAULT_SCHEDULE_COLOR
import one.aozora.darkhour.ui.schedule.ScheduleDateRange
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActogramLayoutTest {
    private val offset = ZoneOffset.UTC

    @Test
    fun emptyDataStillProducesStableRows() {
        val layout = ActogramLayoutEngine.build(
            records = emptyList(),
            referenceDate = LocalDate.parse("2026-06-15"),
        )

        assertEquals(7, layout.rows.size)
        assertEquals(LocalDate.parse("2026-06-09"), layout.rows.first().date)
        assertEquals(LocalDate.parse("2026-06-15"), layout.rows.last().date)
        assertFalse(layout.hasRealData)
    }

    @Test
    fun oneRecordIsPaddedToMinimumRows() {
        val record = record(LocalDate.parse("2026-06-15"), 23.0, 7.0)
        val layout = ActogramLayoutEngine.build(listOf(record))

        assertEquals(7, layout.rows.size)
        assertEquals(1, layout.rows.last().sleeps.size)
        assertTrue(layout.hasRealData)
    }

    @Test
    fun thirtyDaysRemainThirtyRows() {
        val first = LocalDate.parse("2026-05-17")
        val records = (0 until 30).map { day -> record(first.plusDays(day.toLong()), 1.0, 8.0) }

        val layout = ActogramLayoutEngine.build(records)

        assertEquals(30, layout.rows.size)
    }

    @Test
    fun sparseHistoryIncludesEmptyDates() {
        val first = LocalDate.parse("2026-05-01")
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(first, 1.0, 8.0),
                record(first.plusDays(29), 1.0, 7.0),
            ),
        )

        assertEquals(30, layout.rows.size)
        assertTrue(layout.rows.drop(1).dropLast(1).all { it.sleeps.isEmpty() })
    }

    @Test
    fun longHistoryKeepsAllRows() {
        val first = LocalDate.parse("2026-01-01")
        val records = (0 until 120).map { day -> record(first.plusDays(day.toLong()), 1.0, 8.0) }

        assertEquals(120, ActogramLayoutEngine.build(records).rows.size)
    }

    @Test
    fun sleepCrossingMidnightIsClippedIntoTwoRows() {
        val date = LocalDate.parse("2026-06-14")
        val record = record(date, 22.0, 8.0)
        val layout = ActogramLayoutEngine.build(listOf(record), minimumRows = 2)

        val firstBlock = layout.rows[0].sleeps.single()
        val secondBlock = layout.rows[1].sleeps.single()
        assertEquals(22.0, firstBlock.startHour, 0.001)
        assertEquals(24.0, firstBlock.endHour, 0.001)
        assertEquals(0.0, secondBlock.startHour, 0.001)
        assertEquals(6.0, secondBlock.endHour, 0.001)
    }

    @Test
    fun sleepCrossingMidnightRemainsContinuousAfterEarlierDstOffsetChange() {
        val summerDate = LocalDate.parse("2026-09-01")
        val winterDate = LocalDate.parse("2026-12-11")
        val nextWinterDate = winterDate.plusDays(1)
        val summerOffset = ZoneOffset.ofHours(3)
        val winterOffset = ZoneOffset.ofHours(2)
        val crossing = record(
            date = winterDate,
            startHour = 23.0 + 46.0 / 60.0,
            durationHours = 10.0 + 22.0 / 60.0,
            zoneOffset = winterOffset,
        )
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(summerDate, 1.0, 7.0, summerOffset),
                crossing,
            ),
            minimumRows = 2,
        )

        val firstRow = layout.rows.first { it.date == winterDate }
        val secondRow = layout.rows.first { it.date == nextWinterDate }
        val firstBlock = firstRow.sleeps.single()
        val secondBlock = secondRow.sleeps.single()

        assertEquals(winterOffset, firstRow.zoneOffset)
        assertEquals(winterOffset, secondRow.zoneOffset)
        assertEquals(23.0 + 46.0 / 60.0, firstBlock.startHour, 0.001)
        assertEquals(24.0, firstBlock.endHour, 0.001)
        assertEquals(0.0, secondBlock.startHour, 0.001)
        assertEquals(10.0 + 8.0 / 60.0, secondBlock.endHour, 0.001)
    }

    @Test
    fun calendarRowOffsetsCarryForwardAcrossGapAndForecastDaysAndBackfillPadding() {
        val summerDate = LocalDate.parse("2026-09-03")
        val winterDate = LocalDate.parse("2026-12-10")
        val forecastDate = LocalDate.parse("2026-12-13")
        val summerOffset = ZoneOffset.ofHours(3)
        val winterOffset = ZoneOffset.ofHours(2)

        val winterRecord = record(winterDate, 1.0, 7.0, winterOffset)
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(summerDate, 1.0, 7.0, summerOffset),
                winterRecord,
            ),
            circadianDays = listOf(
                circadian(forecastDate, winterRecord, 2.0, 10.0).copy(isForecast = true),
            ),
            minimumRows = 110,
        )

        val paddingRow = layout.rows.first { it.date == summerDate.minusDays(1) }
        val summerGapRow = layout.rows.first { it.date == summerDate.plusDays(1) }
        val winterGapRow = layout.rows.first { it.date == winterDate.plusDays(1) }
        val forecastRow = layout.rows.first { it.date == forecastDate }

        assertEquals(summerOffset, paddingRow.zoneOffset)
        assertEquals(summerOffset, summerGapRow.zoneOffset)
        assertEquals(winterOffset, winterGapRow.zoneOffset)
        assertEquals(winterOffset, forecastRow.zoneOffset)
        assertEquals(winterOffset, layout.zoneOffset)
    }

    @Test
    fun selectedBlocksCrossingMidnightInDoublePlotMergeIntoSingleHighlightSpan() {
        val date = LocalDate.parse("2026-12-11")
        val crossing = record(
            date = date,
            startHour = 23.0 + 46.0 / 60.0,
            durationHours = 10.0 + 22.0 / 60.0,
        )
        val layout = ActogramLayoutEngine.build(
            records = listOf(crossing),
            circadianDays = listOf(circadian(date, crossing, 22.5, 6.5)),
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(23, 0),
                    end = LocalTime.of(2, 0),
                    days = setOf(date.dayOfWeek),
                ),
            ),
            minimumRows = 2,
        )
        val firstRow = layout.rows.first { it.date == date }
        val secondRow = layout.rows.first { it.date == date.plusDays(1) }

        val sleepSelection = firstRow.sleeps.single().selection
        val sleepCrossingSpans = resolveSelectedBlockSpans(
            leftBlocks = firstRow.sleeps,
            rightBlocks = secondRow.sleeps,
            rowHours = layout.rowHours,
            isSelected = { it.selection == sleepSelection },
            startHourOf = { it.startHour },
            endHourOf = { it.endHour },
        )
        assertEquals(1, sleepCrossingSpans.size)
        assertEquals(23.0 + 46.0 / 60.0, sleepCrossingSpans.single().startHour, 0.001)
        assertEquals(24.0 + 10.0 + 8.0 / 60.0, sleepCrossingSpans.single().endHour, 0.001)

        val sleepLeftOnlySpans = resolveSelectedBlockSpans(
            leftBlocks = secondRow.sleeps,
            rightBlocks = emptyList(),
            rowHours = layout.rowHours,
            isSelected = { it.selection == sleepSelection },
            startHourOf = { it.startHour },
            endHourOf = { it.endHour },
        )
        assertEquals(1, sleepLeftOnlySpans.size)
        assertEquals(0.0, sleepLeftOnlySpans.single().startHour, 0.001)
        assertEquals(10.0 + 8.0 / 60.0, sleepLeftOnlySpans.single().endHour, 0.001)

        val sleepRightOnlySpans = resolveSelectedBlockSpans(
            leftBlocks = emptyList(),
            rightBlocks = firstRow.sleeps,
            rowHours = layout.rowHours,
            isSelected = { it.selection == sleepSelection },
            startHourOf = { it.startHour },
            endHourOf = { it.endHour },
        )
        assertEquals(1, sleepRightOnlySpans.size)
        assertEquals(24.0 + 23.0 + 46.0 / 60.0, sleepRightOnlySpans.single().startHour, 0.001)
        assertEquals(48.0, sleepRightOnlySpans.single().endHour, 0.001)

        val overlaySelection = firstRow.overlays.single().selection
        val overlayCrossingSpans = resolveSelectedBlockSpans(
            leftBlocks = firstRow.overlays,
            rightBlocks = secondRow.overlays,
            rowHours = layout.rowHours,
            isSelected = { !it.isGap && it.endHour > it.startHour && it.selection == overlaySelection },
            startHourOf = { it.startHour },
            endHourOf = { it.endHour },
        )
        assertEquals(1, overlayCrossingSpans.size)
        assertEquals(22.5, overlayCrossingSpans.single().startHour, 0.001)
        assertEquals(30.5, overlayCrossingSpans.single().endHour, 0.001)

        val scheduleSelection = firstRow.schedules.single().selection
        val scheduleCrossingSpans = resolveSelectedBlockSpans(
            leftBlocks = firstRow.schedules,
            rightBlocks = secondRow.schedules,
            rowHours = layout.rowHours,
            isSelected = { it.selection == scheduleSelection },
            startHourOf = { it.startHour },
            endHourOf = { it.endHour },
        )
        assertEquals(1, scheduleCrossingSpans.size)
        assertEquals(23.0, scheduleCrossingSpans.single().startHour, 0.001)
        assertEquals(26.0, scheduleCrossingSpans.single().endHour, 0.001)
    }

    @Test
    fun detailedStagesAreClippedWithSession() {
        val date = LocalDate.parse("2026-06-15")
        val base = date.atStartOfDay().toInstant(offset)
        val record = record(date, 1.0, 4.0).copy(
            stageData = listOf(
                SleepStageInterval(base.plusSeconds(3_600), SleepStageLevel.LIGHT, 3_600),
                SleepStageInterval(base.plusSeconds(7_200), SleepStageLevel.DEEP, 3_600),
            ),
        )

        val block = ActogramLayoutEngine.build(listOf(record), minimumRows = 1).rows.single().sleeps.single()

        assertEquals(2, block.stages.size)
        assertEquals(SleepStageLevel.DEEP, block.stages.last().level)
        assertEquals(60, block.selection.stages?.light)
        assertEquals(60, block.selection.stages?.deep)
    }

    @Test
    fun sleepWithoutStageIntervalsHasNoStageSummaryForDetails() {
        val date = LocalDate.parse("2026-06-15")
        val block = ActogramLayoutEngine.build(
            listOf(record(date, 1.0, 4.0)),
            minimumRows = 1,
        ).rows.single().sleeps.single()

        assertTrue(block.stages.isEmpty())
        assertNull(block.selection.stages)
    }

    @Test
    fun customRowWidthAdvancesRowOriginAndRealignsSleep() {
        val firstDate = LocalDate.parse("2026-06-01")
        val records = listOf(
            record(firstDate, 23.0, 7.0),
            record(firstDate.plusDays(1), 23.0, 7.0),
        )

        val layout = ActogramLayoutEngine.build(records, rowHours = 24.5, minimumRows = 2)

        assertEquals(24.5, Duration.between(layout.rows[0].startTime, layout.rows[1].startTime).toMinutes() / 60.0, 0.001)
        assertEquals(23.0, layout.rows[0].sleeps.single().startHour, 0.001)
        assertTrue(layout.rows[1].sleeps.any { kotlin.math.abs(it.startHour - 22.5) < 0.001 })
        assertTrue(
            layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 2)[1]
                .label(layout.rowHours, layout.zoneOffset, use24HourTime = true, useIsoDateTime = false)
                .contains(":"),
        )
    }

    @Test
    fun newestFirstFillsViewportWithOlderDatedRows() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            minimumRows = 2,
        )

        val rows = layout.rowsForDisplay(ActogramOrder.NEWEST_FIRST, minimumRows = 5)

        assertEquals(5, rows.size)
        assertEquals(LocalDate.parse("2026-06-16"), rows[0].dataRow().date)
        assertEquals(LocalDate.parse("2026-06-12"), rows[4].dataRow().date)
        assertTrue(rows.last().dataRow().sleeps.isEmpty())
    }

    @Test
    fun oldestFirstFillsViewportWithNewerDatedRows() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            minimumRows = 2,
        )

        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 5)

        assertEquals(5, rows.size)
        assertEquals(LocalDate.parse("2026-06-15"), rows[0].dataRow().date)
        assertEquals(LocalDate.parse("2026-06-19"), rows[4].dataRow().date)
        assertTrue(rows.last().dataRow().sleeps.isEmpty())
    }

    @Test
    fun legendRowsRenderAtOlderEndForNewestFirst() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            minimumRows = 2,
        )

        val rows = layout.rowsForDisplay(
            order = ActogramOrder.NEWEST_FIRST,
            minimumRows = 6,
            includeLegend = true,
        )

        assertEquals(6, rows.size)
        assertEquals(ActogramLegendKind.STAGES, rows[4].legendRow().kind)
        assertEquals(ActogramLegendKind.OVERLAYS, rows[5].legendRow().kind)
    }

    @Test
    fun legendRowsRenderAtOlderEndForOldestFirst() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            minimumRows = 2,
        )

        val rows = layout.rowsForDisplay(
            order = ActogramOrder.OLDEST_FIRST,
            minimumRows = 6,
            includeLegend = true,
        )

        assertEquals(6, rows.size)
        assertEquals(ActogramLegendKind.STAGES, rows[0].legendRow().kind)
        assertEquals(ActogramLegendKind.OVERLAYS, rows[1].legendRow().kind)
    }

    @Test
    fun legendOverlayRowUsesEnabledScheduleLabelsAndColors() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            scheduleEntries = listOf(
                schedule(
                    label = "Work",
                    color = 0xFF3FA9F5,
                    start = LocalTime.of(9, 0),
                    end = LocalTime.of(17, 0),
                    days = setOf(DayOfWeek.MONDAY),
                ),
                schedule(
                    label = "Hidden",
                    color = 0xFFFFC533,
                    start = LocalTime.of(18, 0),
                    end = LocalTime.of(19, 0),
                    days = setOf(DayOfWeek.MONDAY),
                    enabled = false,
                ),
            ),
            minimumRows = 2,
        )

        val overlayLegend = layout.rowsForDisplay(
            order = ActogramOrder.NEWEST_FIRST,
            minimumRows = 4,
            includeLegend = true,
        ).last()

        assertEquals(ActogramLegendKind.OVERLAYS, overlayLegend.legendRow().kind)
        assertEquals(listOf(ActogramLegendItem("Work", 0xFF3FA9F5)), overlayLegend.legendRow().legendItems)
    }

    @Test
    fun tauViewportRowsContinueExactRowDuration() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(LocalDate.parse("2026-06-15"), 23.0, 7.0)),
            rowHours = 24.5,
            minimumRows = 2,
        )

        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 4)

        assertEquals(24.5, Duration.between(rows[2].startTime, rows[3].startTime).toMinutes() / 60.0, 0.001)
        assertTrue(
            rows.last()
                .label(layout.rowHours, layout.zoneOffset, use24HourTime = true, useIsoDateTime = false)
                .contains(":"),
        )
    }

    @Test
    fun doublePlotHitTestingSelectsNextChronologicalSleepOnRightSide() {
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(LocalDate.parse("2026-06-15"), 1.0, 4.0),
                record(LocalDate.parse("2026-06-16"), 1.0, 4.0),
            ),
            minimumRows = 2,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.NEWEST_FIRST, minimumRows = 2)
        val options = ActogramDisplayOptions(
            doublePlot = true,
            order = ActogramOrder.NEWEST_FIRST,
        )

        val left = hitTestActogram(rows, options, 24.0, 1_000f, Offset(116f, 63f), 1f)
        val right = hitTestActogram(rows, options, 24.0, 1_000f, Offset(582f, 63f), 1f)

        assertTrue(left is ActogramSelection.Sleep)
        assertTrue(right is ActogramSelection.Sleep)
        assertEquals(LocalDate.parse("2026-06-15").toEpochDay(), (left as ActogramSelection.Sleep).logId)
        assertEquals(LocalDate.parse("2026-06-16").toEpochDay(), (right as ActogramSelection.Sleep).logId)
    }

    @Test
    fun doublePlotHitTestingSelectsNextChronologicalCircadianOnRightSide() {
        val firstDate = LocalDate.parse("2026-06-15")
        val firstSleep = record(firstDate, 1.0, 4.0)
        val secondSleep = record(firstDate.plusDays(1), 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(firstSleep, secondSleep),
            circadianDays = listOf(
                circadian(firstDate, firstSleep, 10.0, 12.0),
                circadian(firstDate.plusDays(1), secondSleep, 1.0, 3.0),
            ),
            minimumRows = 2,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.NEWEST_FIRST, minimumRows = 2)
        val options = ActogramDisplayOptions(
            doublePlot = true,
            order = ActogramOrder.NEWEST_FIRST,
        )

        val right = hitTestActogram(rows, options, 24.0, 1_000f, Offset(570f, 52f), 1f)

        assertTrue(right is ActogramSelection.Circadian)
        assertEquals(firstDate.plusDays(1), (right as ActogramSelection.Circadian).date)
    }

    @Test
    fun hiddenForecastTailOnlyAppearsOnDoublePlotRightSide() {
        val firstDate = LocalDate.parse("2026-06-15")
        val sleep = record(firstDate, 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(
                circadian(firstDate.plusDays(1), sleep, 1.0, 3.0).copy(isForecast = true),
                circadian(firstDate.plusDays(2), sleep, 1.0, 3.0).copy(isForecast = true),
            ),
            minimumRows = 1,
        ).copy(hiddenChronologicalTailRows = 1)
        val rows = layout.rowsForDisplay(ActogramOrder.NEWEST_FIRST, minimumRows = 1)

        assertEquals(firstDate.plusDays(1), rows.first().dataRow().date)
        assertTrue(rows.none { it.date == firstDate.plusDays(2) })

        val doublePlotHit = hitTestActogram(
            rows = rows,
            options = ActogramDisplayOptions(
                doublePlot = true,
                order = ActogramOrder.NEWEST_FIRST,
            ),
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(582f, 41f),
            density = 1f,
            labelWidthPx = 100f,
        )
        val singlePlotHit = hitTestActogram(
            rows = rows,
            options = ActogramDisplayOptions(order = ActogramOrder.NEWEST_FIRST),
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(582f, 41f),
            density = 1f,
            labelWidthPx = 100f,
        )

        assertTrue(doublePlotHit is ActogramSelection.Circadian)
        assertEquals(firstDate.plusDays(2), (doublePlotHit as ActogramSelection.Circadian).date)
        assertNull(singlePlotHit)
    }

    @Test
    fun hiddenForecastTailDoesNotCreateOldestFirstFillerAtNewEnd() {
        val firstDate = LocalDate.parse("2026-06-15")
        val sleep = record(firstDate, 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(
                circadian(firstDate.plusDays(1), sleep, 1.0, 3.0).copy(isForecast = true),
                circadian(firstDate.plusDays(2), sleep, 1.0, 3.0).copy(isForecast = true),
            ),
            minimumRows = 1,
        ).copy(hiddenChronologicalTailRows = 1)

        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 4)

        assertEquals(firstDate.minusDays(2), rows.first().dataRow().date)
        assertEquals(firstDate.plusDays(1), rows.last().dataRow().date)
        assertTrue(rows.none { it.date == firstDate.plusDays(2) })
    }

    @Test
    fun circadianOverlayCrossingMidnightIsClippedIntoTwoRowsWithSameSelection() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 22.0, 7.0)
        val circadian = circadian(date, sleep, 20.5, 4.25)

        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian),
            minimumRows = 1,
        )

        val firstSegment = layout.rows.first { it.date == date }.overlays.single()
        val secondSegment = layout.rows.first { it.date == date.plusDays(1) }.overlays.single()

        assertEquals(20.5, firstSegment.startHour, 0.001)
        assertEquals(24.0, firstSegment.endHour, 0.001)
        assertEquals(0.0, secondSegment.startHour, 0.001)
        assertEquals(4.25, secondSegment.endHour, 0.001)
        assertEquals(firstSegment.selection, secondSegment.selection)
    }

    @Test
    fun overlappingCircadianOverlaysAreTrimmedWithinCalendarRow() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 22.0, 7.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(
                circadian(date, sleep, 20.0, 2.0),
                circadian(date.plusDays(1), sleep, -1.0, 4.0),
            ),
            minimumRows = 2,
        )

        val nextRowOverlays = layout.rows.first { it.date == date.plusDays(1) }.overlays

        assertEquals(2, nextRowOverlays.size)
        assertEquals(0.0, nextRowOverlays[0].startHour, 0.001)
        assertEquals(2.0, nextRowOverlays[0].endHour, 0.001)
        assertEquals(2.0, nextRowOverlays[1].startHour, 0.001)
        assertEquals(4.0, nextRowOverlays[1].endHour, 0.001)
    }

    @Test
    fun doublePlotBoundaryHitTestingKeepsWrappedCircadianSelection() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 22.0, 7.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian(date, sleep, 20.0, 2.0)),
            minimumRows = 2,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 2)
        val options = ActogramDisplayOptions(
            doublePlot = true,
            order = ActogramOrder.OLDEST_FIRST,
        )

        val left = hitTestActogram(rows, options, 24.0, 1_000f, Offset(520f, 32f), 1f)
        val right = hitTestActogram(rows, options, 24.0, 1_000f, Offset(550f, 32f), 1f)

        assertTrue(left is ActogramSelection.Circadian)
        assertTrue(right is ActogramSelection.Circadian)
        assertEquals(left, right)
    }

    @Test
    fun sleepHitTakesPriorityOverCircadianBackground() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 2.0, 2.0)
        val circadian = circadian(date, sleep, 1.0, 7.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian),
            minimumRows = 1,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 1)
        val options = ActogramDisplayOptions(
            doublePlot = false,
            order = ActogramOrder.OLDEST_FIRST,
        )

        val sleepHit = hitTestActogram(rows, options, 24.0, 1_000f, Offset(174f, 41f), 1f)
        val overlayHit = hitTestActogram(rows, options, 24.0, 1_000f, Offset(271f, 33f), 1f)

        assertTrue(sleepHit is ActogramSelection.Sleep)
        assertTrue(overlayHit is ActogramSelection.Circadian)
    }

    @Test
    fun weeklyScheduleIsClippedIntoCalendarRows() {
        val date = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(date, 23.0, 7.0)),
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(22, 0),
                    end = LocalTime.of(2, 0),
                    days = setOf(DayOfWeek.MONDAY),
                ),
            ),
            minimumRows = 2,
        )

        val first = layout.rows.first { it.date == date }.schedules.single()
        val second = layout.rows.first { it.date == date.plusDays(1) }.schedules.single()

        assertEquals(22.0, first.startHour, 0.001)
        assertEquals(24.0, first.endHour, 0.001)
        assertEquals(0.0, second.startHour, 0.001)
        assertEquals(2.0, second.endHour, 0.001)
    }

    @Test
    fun weeklyScheduleCanBeAppliedWithoutRebuildingSleepLayout() {
        val date = LocalDate.parse("2026-06-15")
        val baseLayout = ActogramLayoutEngine.build(
            records = listOf(record(date, 23.0, 7.0)),
            minimumRows = 2,
        )
        val layout = ActogramLayoutEngine.withScheduleEntries(
            layout = baseLayout,
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(22, 0),
                    end = LocalTime.of(2, 0),
                    days = setOf(DayOfWeek.MONDAY),
                ),
            ),
        )

        val first = layout.rows.first { it.date == date }.schedules.single()
        val second = layout.rows.first { it.date == date.plusDays(1) }.schedules.single()

        assertEquals(baseLayout.rows.sumOf { it.sleeps.size }, layout.rows.sumOf { it.sleeps.size })
        assertEquals(22.0, first.startHour, 0.001)
        assertEquals(24.0, first.endHour, 0.001)
        assertEquals(0.0, second.startHour, 0.001)
        assertEquals(2.0, second.endHour, 0.001)
    }

    @Test
    fun weeklyScheduleAppliedLaterUsesEachCalendarRowsOffset() {
        val firstDate = LocalDate.parse("2026-06-15")
        val secondDate = firstDate.plusDays(1)
        val baseLayout = ActogramLayoutEngine.build(
            records = listOf(
                record(firstDate, 1.0, 7.0, ZoneOffset.ofHours(2)),
                record(secondDate, 1.0, 7.0, ZoneOffset.ofHours(5)),
            ),
            minimumRows = 2,
        )
        val layout = ActogramLayoutEngine.withScheduleEntries(
            layout = baseLayout,
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(8, 0),
                    end = LocalTime.of(16, 0),
                    days = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
                ),
            ),
        )

        val first = layout.rows.first { it.date == firstDate }.schedules.single()
        val second = layout.rows.first { it.date == secondDate }.schedules.single()

        assertEquals(8.0, first.startHour, 0.001)
        assertEquals(16.0, first.endHour, 0.001)
        assertEquals(8.0, second.startHour, 0.001)
        assertEquals(16.0, second.endHour, 0.001)
        assertEquals(ZoneOffset.ofHours(2), first.selection.zoneOffset)
        assertEquals(ZoneOffset.ofHours(5), second.selection.zoneOffset)
    }

    @Test
    fun scheduleRespectsCustomRowWidth() {
        val date = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(date, 23.0, 7.0)),
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(23, 30),
                    end = LocalTime.of(1, 30),
                    days = setOf(DayOfWeek.MONDAY),
                ),
            ),
            rowHours = 24.5,
            minimumRows = 2,
        )

        val first = layout.rows[0].schedules.single()
        val second = layout.rows[1].schedules.single()

        assertEquals(23.5, first.startHour, 0.001)
        assertEquals(24.5, first.endHour, 0.001)
        assertEquals(0.0, second.startHour, 0.001)
        assertEquals(1.0, second.endHour, 0.001)
    }

    @Test
    fun weeklyScheduleBoundsAndExclusionsFilterBothBuildAndWithScheduleEntries() {
        val firstDate = LocalDate.parse("2026-06-15") // Monday
        val lastDate = LocalDate.parse("2026-06-21") // Sunday
        val records = listOf(
            record(firstDate, 23.0, 7.0),
            record(lastDate, 23.0, 7.0),
        )
        val entry = schedule(
            start = LocalTime.of(9, 0),
            end = LocalTime.of(17, 0),
            days = DayOfWeek.entries.toSet(),
            startDate = LocalDate.parse("2026-06-16"),
            endDate = LocalDate.parse("2026-06-20"),
            exclusions = listOf(
                ScheduleDateRange(LocalDate.parse("2026-06-17")),
                ScheduleDateRange(LocalDate.parse("2026-06-19"), LocalDate.parse("2026-06-20")),
            ),
        )

        val built = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = listOf(entry),
            minimumRows = 1,
        )
        val overlaid = ActogramLayoutEngine.withScheduleEntries(
            layout = ActogramLayoutEngine.build(records = records, minimumRows = 1),
            scheduleEntries = listOf(entry),
        )

        val expectedDates = listOf(
            LocalDate.parse("2026-06-16"),
            LocalDate.parse("2026-06-18"),
        )
        assertEquals(
            expectedDates,
            built.rows.filter { it.schedules.isNotEmpty() }.map { it.date },
        )
        assertEquals(
            expectedDates,
            overlaid.rows.filter { it.schedules.isNotEmpty() }.map { it.date },
        )
    }

    @Test
    fun crossMidnightScheduleExclusionsAndBoundsApplyByOccurrenceStartDate() {
        val dayD = LocalDate.parse("2026-06-16") // Tuesday
        val dayDPlus1 = dayD.plusDays(1)
        val dayDPlus2 = dayD.plusDays(2)
        val records = listOf(
            record(dayD.minusDays(1), 12.0, 16.0),
            record(dayDPlus2, 12.0, 16.0),
        )

        // Excluding day D removes both D (22:00..24:00) and D+1 tail (00:00..06:00).
        val excludedDayDLayout = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(22, 0),
                    end = LocalTime.of(6, 0),
                    days = setOf(DayOfWeek.TUESDAY),
                    exclusions = listOf(ScheduleDateRange(dayD)),
                ),
            ),
            minimumRows = 1,
        )
        assertTrue(excludedDayDLayout.rows.first { it.date == dayD }.schedules.isEmpty())
        assertTrue(excludedDayDLayout.rows.first { it.date == dayDPlus1 }.schedules.isEmpty())

        // Excluding day D+1 preserves D's 00:00..06:00 tail on D+1, but removes D+1's 22:00..24:00 and D+2's tail.
        val excludedNextDayLayout = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(22, 0),
                    end = LocalTime.of(6, 0),
                    days = DayOfWeek.entries.toSet(),
                    startDate = dayD,
                    endDate = dayDPlus1,
                    exclusions = listOf(ScheduleDateRange(dayDPlus1)),
                ),
            ),
            minimumRows = 1,
        )
        assertTrue(excludedNextDayLayout.rows.first { it.date == dayD.minusDays(1) }.schedules.isEmpty())
        val dayDSchedule = excludedNextDayLayout.rows.first { it.date == dayD }.schedules.single()
        assertEquals(22.0, dayDSchedule.startHour, 0.001)
        assertEquals(24.0, dayDSchedule.endHour, 0.001)

        val dayDPlus1Schedule = excludedNextDayLayout.rows.first { it.date == dayDPlus1 }.schedules.single()
        assertEquals(0.0, dayDPlus1Schedule.startHour, 0.001)
        assertEquals(6.0, dayDPlus1Schedule.endHour, 0.001)

        assertTrue(excludedNextDayLayout.rows.first { it.date == dayDPlus2 }.schedules.isEmpty())

        // startDate == endDate == D includes D and its D+1 tail, excluding D-1 and D+1's own start.
        val singleBoundDayLayout = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(22, 0),
                    end = LocalTime.of(6, 0),
                    days = DayOfWeek.entries.toSet(),
                    startDate = dayD,
                    endDate = dayD,
                ),
            ),
            minimumRows = 1,
        )
        assertTrue(singleBoundDayLayout.rows.first { it.date == dayD.minusDays(1) }.schedules.isEmpty())
        assertEquals(22.0, singleBoundDayLayout.rows.first { it.date == dayD }.schedules.single().startHour, 0.001)
        assertEquals(6.0, singleBoundDayLayout.rows.first { it.date == dayDPlus1 }.schedules.single().endHour, 0.001)
        assertTrue(singleBoundDayLayout.rows.first { it.date == dayDPlus2 }.schedules.isEmpty())
    }

    @Test
    fun fixedDurationScheduleRespectsBoundsAndExclusions() {
        val firstDate = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(firstDate, 1.0, 6.0),
                record(firstDate.plusDays(3), 1.0, 6.0),
            ),
            scheduleEntries = listOf(
                schedule(
                    start = LocalTime.of(10, 0),
                    end = LocalTime.of(12, 0),
                    days = DayOfWeek.entries.toSet(),
                    startDate = firstDate.plusDays(1),
                    endDate = firstDate.plusDays(3),
                    exclusions = listOf(ScheduleDateRange(firstDate.plusDays(2))),
                ),
            ),
            rowHours = 24.5,
            minimumRows = 4,
        )

        assertTrue(layout.rows[0].schedules.isEmpty())
        assertEquals(1, layout.rows[1].schedules.size)
        assertTrue(layout.rows[2].schedules.isEmpty())
        assertEquals(1, layout.rows[3].schedules.size)
    }

    @Test
    fun scheduleEntriesNeverExpandRenderedActogramRows() {
        val recordDate = LocalDate.parse("2026-06-15")
        val records = listOf(record(recordDate, 1.0, 7.0))
        val schedules = listOf(
            schedule(
                start = LocalTime.of(9, 0),
                end = LocalTime.of(17, 0),
                days = DayOfWeek.entries.toSet(),
                startDate = LocalDate.parse("2026-01-01"),
                endDate = LocalDate.parse("2026-12-31"),
                exclusions = listOf(ScheduleDateRange(LocalDate.parse("2026-06-01"))),
            ),
            ScheduleEntry(
                id = 99L,
                label = "Far event",
                startTime = LocalTime.of(12, 0),
                endTime = LocalTime.of(13, 0),
                date = LocalDate.parse("2026-08-01"),
            ),
        )

        val baseCalendar = ActogramLayoutEngine.build(
            records = records,
            minimumRows = 7,
            referenceDate = recordDate,
        )
        val scheduledCalendar = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = schedules,
            minimumRows = 7,
            referenceDate = recordDate,
        )
        assertEquals(
            baseCalendar.rows.map { it.date },
            scheduledCalendar.rows.map { it.date },
        )

        val baseTau = ActogramLayoutEngine.build(
            records = records,
            rowHours = 25.0,
            minimumRows = 5,
            referenceDate = recordDate,
        )
        val scheduledTau = ActogramLayoutEngine.build(
            records = records,
            scheduleEntries = schedules,
            rowHours = 25.0,
            minimumRows = 5,
            referenceDate = recordDate,
        )
        assertEquals(
            baseTau.rows.map { it.startTime },
            scheduledTau.rows.map { it.startTime },
        )
    }

    @Test
    fun fullyExcludedScheduleInVisibleWindowIsOmittedFromLegend() {
        val date = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(date, 23.0, 7.0)),
            scheduleEntries = listOf(
                schedule(
                    label = "Active",
                    color = 0xFF3FA9F5,
                    start = LocalTime.of(9, 0),
                    end = LocalTime.of(17, 0),
                    days = setOf(DayOfWeek.MONDAY),
                ),
                schedule(
                    label = "On Vacation",
                    color = 0xFFFFC533,
                    start = LocalTime.of(18, 0),
                    end = LocalTime.of(19, 0),
                    days = DayOfWeek.entries.toSet(),
                    exclusions = listOf(
                        ScheduleDateRange(date.minusDays(10), date.plusDays(10)),
                    ),
                ),
            ),
            minimumRows = 2,
        )

        val overlayLegend = layout.rowsForDisplay(
            order = ActogramOrder.NEWEST_FIRST,
            minimumRows = 4,
            includeLegend = true,
        ).last()

        assertEquals(
            listOf(ActogramLegendItem("Active", 0xFF3FA9F5)),
            overlayLegend.legendRow().legendItems,
        )
    }

    @Test
    fun scheduleRowsRemainChronologicalForDoublePlotLookupInEitherOrder() {
        val firstDate = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(firstDate, 1.0, 4.0),
                record(firstDate.plusDays(1), 1.0, 4.0),
            ),
            scheduleEntries = listOf(
                schedule(start = LocalTime.of(6, 0), end = LocalTime.of(7, 0), days = setOf(DayOfWeek.MONDAY)),
                schedule(start = LocalTime.of(8, 0), end = LocalTime.of(9, 0), days = setOf(DayOfWeek.TUESDAY)),
            ),
            minimumRows = 2,
        )

        val newestRows = layout.rowsForDisplay(ActogramOrder.NEWEST_FIRST, minimumRows = 2)
        val oldestRows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 2)

        assertEquals(6.0, newestRows[1].dataRow().schedules.single().startHour, 0.001)
        assertEquals(8.0, newestRows[0].dataRow().schedules.single().startHour, 0.001)
        assertEquals(6.0, oldestRows[0].dataRow().schedules.single().startHour, 0.001)
        assertEquals(8.0, oldestRows[1].dataRow().schedules.single().startHour, 0.001)
    }

    @Test
    fun scheduleCanBeSelectedFromFullRowHeight() {
        val date = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(date, 1.0, 4.0)),
            scheduleEntries = listOf(
                schedule(start = LocalTime.of(10, 0), end = LocalTime.of(12, 0), days = setOf(DayOfWeek.MONDAY)),
            ),
            minimumRows = 1,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 1)
        val options = ActogramDisplayOptions(order = ActogramOrder.OLDEST_FIRST)

        val hit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(508f, 34f),
            density = 1f,
            labelWidthPx = 100f,
        )

        assertTrue(hit is ActogramSelection.Schedule)
        assertEquals("Work", (hit as ActogramSelection.Schedule).entry.label)
    }

    @Test
    fun circadianHitTakesPriorityOverScheduleBackground() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian(date, sleep, 10.0, 12.0)),
            scheduleEntries = listOf(
                schedule(start = LocalTime.of(9, 0), end = LocalTime.of(13, 0), days = setOf(DayOfWeek.MONDAY)),
            ),
            minimumRows = 1,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 1)
        val options = ActogramDisplayOptions(order = ActogramOrder.OLDEST_FIRST)

        val hit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(508f, 34f),
            density = 1f,
            labelWidthPx = 100f,
        )

        assertTrue(hit is ActogramSelection.Circadian)
    }

    @Test
    fun visibleRowWindowIncludesTopRowsWithOverscan() {
        val window = calculateVisibleRowWindow(
            rowCount = 100,
            scrollOffsetPx = 0f,
            viewportHeightPx = 110f,
            axisHeightPx = 30f,
            rowHeightPx = 20f,
            overscanRows = 2,
        )

        assertEquals(0..6, window)
    }

    @Test
    fun visibleRowWindowTracksMiddleScrollWithOverscan() {
        val window = calculateVisibleRowWindow(
            rowCount = 100,
            scrollOffsetPx = 430f,
            viewportHeightPx = 110f,
            axisHeightPx = 30f,
            rowHeightPx = 20f,
            overscanRows = 2,
        )

        assertEquals(18..28, window)
    }

    @Test
    fun visibleRowWindowClampsAtBottom() {
        val window = calculateVisibleRowWindow(
            rowCount = 30,
            scrollOffsetPx = 1_000f,
            viewportHeightPx = 200f,
            axisHeightPx = 30f,
            rowHeightPx = 20f,
            overscanRows = 2,
        )

        assertEquals(29..29, window)
    }

    @Test
    fun visibleRowWindowShorterThanOneRowStillIncludesIntersectingRow() {
        val window = calculateVisibleRowWindow(
            rowCount = 10,
            scrollOffsetPx = 50f,
            viewportHeightPx = 1f,
            axisHeightPx = 30f,
            rowHeightPx = 20f,
            overscanRows = 0,
        )

        assertTrue(1 in window)
    }

    @Test
    fun scrolledHitTestingUsesContentCoordinatesForSleepCircadianAndSchedule() {
        val firstDate = LocalDate.parse("2026-06-15")
        val sleep = record(firstDate.plusDays(1), 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(firstDate, 1.0, 4.0),
                sleep,
                record(firstDate.plusDays(2), 1.0, 4.0),
            ),
            circadianDays = listOf(circadian(firstDate.plusDays(1), sleep, 10.0, 12.0)),
            scheduleEntries = listOf(
                schedule(start = LocalTime.of(14, 0), end = LocalTime.of(15, 0), days = setOf(DayOfWeek.TUESDAY)),
            ),
            minimumRows = 3,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 3)
        val options = ActogramDisplayOptions(order = ActogramOrder.OLDEST_FIRST)

        val sleepHit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(160f, 41f),
            density = 1f,
            labelWidthPx = 100f,
            verticalScrollOffsetPx = 22f,
        )
        val circadianHit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(489f, 41f),
            density = 1f,
            labelWidthPx = 100f,
            verticalScrollOffsetPx = 22f,
        )
        val scheduleHit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(638f, 41f),
            density = 1f,
            labelWidthPx = 100f,
            verticalScrollOffsetPx = 22f,
        )

        assertTrue(sleepHit is ActogramSelection.Sleep)
        assertEquals(firstDate.plusDays(1).toEpochDay(), (sleepHit as ActogramSelection.Sleep).logId)
        assertTrue(circadianHit is ActogramSelection.Circadian)
        assertEquals(firstDate.plusDays(1), (circadianHit as ActogramSelection.Circadian).date)
        assertTrue(scheduleHit is ActogramSelection.Schedule)
    }

    @Test
    fun doublePlotHitTestingSelectsNextChronologicalSleepInOldestFirstOrder() {
        val firstDate = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(
                record(firstDate, 1.0, 4.0),
                record(firstDate.plusDays(1), 1.0, 4.0),
            ),
            minimumRows = 2,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 2)
        val options = ActogramDisplayOptions(
            doublePlot = true,
            order = ActogramOrder.OLDEST_FIRST,
        )

        val right = hitTestActogram(rows, options, 24.0, 1_000f, Offset(582f, 41f), 1f)

        assertTrue(right is ActogramSelection.Sleep)
        assertEquals(firstDate.plusDays(1).toEpochDay(), (right as ActogramSelection.Sleep).logId)
    }

    @Test
    fun fixedDurationRecordCandidatesClipLongSleepAcrossIndexedRows() {
        val date = LocalDate.parse("2026-06-15")
        val layout = ActogramLayoutEngine.build(
            records = listOf(record(date, 23.0, 30.0)),
            rowHours = 24.5,
            minimumRows = 3,
        )

        assertEquals(1, layout.rows[0].sleeps.size)
        assertEquals(1, layout.rows[1].sleeps.size)
        assertEquals(1, layout.rows[2].sleeps.size)
        assertEquals(23.0, layout.rows[0].sleeps.single().startHour, 0.001)
        assertEquals(24.5, layout.rows[0].sleeps.single().endHour, 0.001)
        assertEquals(0.0, layout.rows[1].sleeps.single().startHour, 0.001)
        assertEquals(24.5, layout.rows[1].sleeps.single().endHour, 0.001)
        assertEquals(0.0, layout.rows[2].sleeps.single().startHour, 0.001)
        assertEquals(4.0, layout.rows[2].sleeps.single().endHour, 0.001)
    }

    @Test
    fun fixedDurationCircadianCrossingMidnightIsClippedAcrossIndexedRows() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 22.0, 7.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian(date, sleep, 20.0, 4.0)),
            rowHours = 24.5,
            minimumRows = 2,
        )

        val firstSegment = layout.rows[0].overlays.single()
        val secondSegment = layout.rows[1].overlays.single()

        assertEquals(20.0, firstSegment.startHour, 0.001)
        assertEquals(24.5, firstSegment.endHour, 0.001)
        assertEquals(0.0, secondSegment.startHour, 0.001)
        assertEquals(3.5, secondSegment.endHour, 0.001)
        assertEquals(firstSegment.selection, secondSegment.selection)
    }

    @Test
    fun doublePlotHitTestingFindsFixedDurationCircadianContinuationOnRightSide() {
        val date = LocalDate.parse("2026-06-15")
        val sleep = record(date, 22.0, 7.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian(date, sleep, 20.0, 4.0)),
            rowHours = 24.5,
            minimumRows = 2,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 2)
        val options = ActogramDisplayOptions(
            doublePlot = true,
            order = ActogramOrder.OLDEST_FIRST,
        )

        val hit = hitTestActogram(
            rows = rows,
            options = options,
            rowHours = 24.5,
            canvasWidth = 1_000f,
            position = Offset(563f, 32f),
            density = 1f,
            labelWidthPx = 100f,
        )

        assertTrue(hit is ActogramSelection.Circadian)
        assertEquals(date, (hit as ActogramSelection.Circadian).date)
    }

    @Test
    fun zoomAnchoredScrollKeepsFocalRowStable() {
        val currentScroll = 300f
        val focalY = 150f
        val axisHeight = 30f
        val oldRowHeight = 30f
        val newRowHeight = 45f
        val anchorRow = calculateZoomAnchorRow(
            currentScroll = currentScroll,
            focalY = focalY,
            axisHeight = axisHeight,
            rowHeight = oldRowHeight,
        )

        val targetScroll = calculateZoomAnchoredScroll(
            anchoredRow = anchorRow,
            focalY = focalY,
            axisHeight = axisHeight,
            newRowHeight = newRowHeight,
        )

        val rowBefore = (currentScroll + focalY - axisHeight) / oldRowHeight
        val rowAfter = (targetScroll + focalY - axisHeight) / newRowHeight
        assertEquals(rowBefore, rowAfter, 0.001f)
    }

    @Test
    fun zoomAnchoredScrollDoesNotScrollBeforeTop() {
        val targetScroll = calculateZoomAnchoredScroll(
            anchoredRow = 0f,
            focalY = 200f,
            axisHeight = 30f,
            newRowHeight = 12f,
        )

        assertEquals(0f, targetScroll, 0.001f)
    }

    @Test
    fun actogramMaxScrollOffsetTracksProposedZoomRowHeight() {
        val viewportHeight = 600f
        val axisHeight = 30f
        val minimumHeight = 240f
        val realRowCount = 30
        val oldMaxScroll = calculateActogramMaxScrollOffset(
            realRowCount = realRowCount,
            rowHeightPx = 60f,
            viewportHeightPx = viewportHeight,
            axisHeightPx = axisHeight,
            minimumHeightPx = minimumHeight,
        )
        val newMaxScroll = calculateActogramMaxScrollOffset(
            realRowCount = realRowCount,
            rowHeightPx = 30f,
            viewportHeightPx = viewportHeight,
            axisHeightPx = axisHeight,
            minimumHeightPx = minimumHeight,
        )
        val unclampedTarget = calculateZoomAnchoredScroll(
            anchoredRow = 28f,
            focalY = 520f,
            axisHeight = axisHeight,
            newRowHeight = 30f,
        )

        assertEquals(1_230f, oldMaxScroll, 0.001f)
        assertEquals(330f, newMaxScroll, 0.001f)
        assertTrue(unclampedTarget > newMaxScroll)
        assertEquals(newMaxScroll, unclampedTarget.coerceIn(0f, newMaxScroll), 0.001f)
    }

    @Test
    fun hiddenCircadianOverlayIsNotHitTestedAndAllowsScheduleBeneath() {
        val date = LocalDate.parse("2026-06-16")
        val sleep = record(date, 1.0, 4.0)
        val layout = ActogramLayoutEngine.build(
            records = listOf(sleep),
            circadianDays = listOf(circadian(date, sleep, 10.0, 14.0)),
            scheduleEntries = listOf(
                schedule(start = LocalTime.of(10, 0), end = LocalTime.of(14, 0), days = setOf(DayOfWeek.TUESDAY)),
            ),
            minimumRows = 1,
        )
        val rows = layout.rowsForDisplay(ActogramOrder.OLDEST_FIRST, minimumRows = 1)
        val hiddenOverlayOptions = ActogramDisplayOptions(
            order = ActogramOrder.OLDEST_FIRST,
            showCircadianOverlay = false,
            showSchedule = true,
        )
        val hiddenBothOptions = hiddenOverlayOptions.copy(showSchedule = false)

        val scheduleHit = hitTestActogram(
            rows = rows,
            options = hiddenOverlayOptions,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(545f, 41f),
            density = 1f,
            labelWidthPx = 100f,
        )
        val noHit = hitTestActogram(
            rows = rows,
            options = hiddenBothOptions,
            rowHours = 24.0,
            canvasWidth = 1_000f,
            position = Offset(545f, 41f),
            density = 1f,
            labelWidthPx = 100f,
        )

        assertTrue(scheduleHit is ActogramSelection.Schedule)
        assertNull(noHit)
    }

    @Test
    fun actogramMaxScrollOffsetAppliesBottomClearanceWithoutOverscrollingShortHistory() {
        val longMaxScroll = calculateActogramMaxScrollOffset(
            realRowCount = 30,
            rowHeightPx = 30f,
            viewportHeightPx = 600f,
            axisHeightPx = 30f,
            minimumHeightPx = 240f,
            bottomPaddingPx = 80f,
        )
        val shortMaxScroll = calculateActogramMaxScrollOffset(
            realRowCount = 5,
            rowHeightPx = 30f,
            viewportHeightPx = 600f,
            axisHeightPx = 30f,
            minimumHeightPx = 240f,
            bottomPaddingPx = 80f,
        )

        assertEquals(410f, longMaxScroll, 0.001f)
        assertEquals(0f, shortMaxScroll, 0.001f)
    }

    private fun ActogramDisplayRow.dataRow(): ActogramRow =
        (this as ActogramDisplayRow.Data).row

    private fun ActogramDisplayRow.legendRow(): ActogramDisplayRow.Legend =
        this as ActogramDisplayRow.Legend

    private fun record(
        date: LocalDate,
        startHour: Double,
        durationHours: Double,
        zoneOffset: ZoneOffset = offset,
    ): SleepRecord {
        val dayStart = date.atStartOfDay().toInstant(zoneOffset)
        val start = dayStart.plusMillis((startHour * 3_600_000).toLong())
        val end = start.plusMillis((durationHours * 3_600_000).toLong())
        return SleepRecord(
            logId = date.toEpochDay(),
            dateOfSleep = date,
            startTime = start,
            endTime = end,
            durationMs = Duration.between(start, end).toMillis(),
            durationHours = durationHours,
            efficiency = 90,
            minutesAsleep = (durationHours * 54).toInt(),
            minutesAwake = (durationHours * 6).toInt(),
            isMainSleep = true,
            sleepScore = 0.8,
            startZoneOffset = zoneOffset,
            endZoneOffset = zoneOffset,
        )
    }

    private fun circadian(
        date: LocalDate,
        sleep: SleepRecord,
        nightStartHour: Double,
        nightEndHour: Double,
    ): CircadianDay = CircadianDay(
        date = date,
        nightStartHour = nightStartHour,
        nightEndHour = nightEndHour,
        confidenceScore = 0.8,
        confidence = CircadianConfidence.HIGH,
        localTau = 24.0,
        localDrift = 0.0,
        anchorSleep = sleep,
        isForecast = false,
        isGap = false,
    )

    private fun schedule(
        start: LocalTime,
        end: LocalTime,
        days: Set<DayOfWeek>,
        label: String = "Work",
        color: Long = DEFAULT_SCHEDULE_COLOR,
        enabled: Boolean = true,
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        exclusions: List<ScheduleDateRange> = emptyList(),
    ): ScheduleEntry = ScheduleEntry(
        id = start.toSecondOfDay().toLong(),
        label = label,
        startTime = start,
        endTime = end,
        daysOfWeek = days,
        color = color,
        enabled = enabled,
        startDate = startDate,
        endDate = endDate,
        exclusions = exclusions,
    )
}
