package one.aozora.darkhour.ui.export

import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.DemoData
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.actogram.ActogramDisplayRow
import one.aozora.darkhour.ui.actogram.ActogramOrder
import one.aozora.darkhour.ui.actogram.doublePlotNextDataRowOrNull
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class ImageExportContentAndLayoutTest {
    private val zoneId = ZoneId.of("UTC")

    private fun sampleSchedule(): List<ScheduleEntry> = listOf(
        ScheduleEntry(
            id = 1L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            color = 0xFF3FA9F5L,
            enabled = true,
        ),
    )

    private fun demoRequest(
        startDate: LocalDate = LocalDate.ofEpochDay(0),
        endDate: LocalDate = DemoData.records.maxOf { it.dateOfSleep }.plusDays(1),
        includeStats: Boolean = false,
        includeForecast: Boolean = true,
        includeSchedule: Boolean = true,
        settings: AppSettings = AppSettings(forecastDays = 3),
        displayOptions: ActogramDisplayOptions = ActogramDisplayOptions(),
    ): ImageExportRequest = ImageExportRequest(
        range = SleepExportRange(startDate, endDate, zoneId),
        includeStats = includeStats,
        includeForecast = includeForecast,
        includeSchedule = includeSchedule,
        darkTheme = true,
        appVersionLabel = "Dark Hour 1.5.0",
        use24HourTime = true,
        settings = settings,
        displayOptions = displayOptions,
        scheduleEntries = sampleSchedule(),
    )

    @Test
    fun resolvesAllAvailableRangeAndRespectsForecastAndScheduleCheckboxes() {
        val withExtras = buildImageExportContent(
            displayRecords = DemoData.records,
            analysisRecords = DemoData.records,
            request = demoRequest(includeStats = true, includeForecast = true, includeSchedule = true),
        )
        assertTrue(withExtras.effectiveStartDate.isAfter(LocalDate.ofEpochDay(0)))
        assertTrue(withExtras.recordCount > 0)
        assertTrue(withExtras.hasForecastOverlays)
        assertTrue(withExtras.scheduleLegendItems.isNotEmpty())
        assertTrue(withExtras.displayOptions.showSchedule)
        assertTrue(withExtras.headerMetaLabel.endsWith("sleeps") || withExtras.headerMetaLabel == "1 sleep")
        assertFalse(withExtras.headerMetaLabel.contains("model", ignoreCase = true))
        assertFalse(withExtras.headerMetaLabel.contains("Double plot", ignoreCase = true))
        assertFalse(withExtras.headerMetaLabel.contains("24h", ignoreCase = true))
        val stats = withExtras.stats
        assertNotNull(stats)
        assertEquals(6, stats!!.metrics.size)
        assertTrue(stats.weekdaySleepBreakdown.hasData)
        assertTrue(stats.hourlySleepProfile.hasData)

        val withoutExtras = buildImageExportContent(
            displayRecords = DemoData.records,
            analysisRecords = DemoData.records,
            request = demoRequest(includeStats = false, includeForecast = false, includeSchedule = false),
        )
        assertFalse(withoutExtras.hasForecastOverlays)
        assertTrue(withoutExtras.scheduleLegendItems.isEmpty())
        assertFalse(withoutExtras.displayOptions.showSchedule)
        assertNull(withoutExtras.stats)
    }

    @Test
    fun forecastCheckboxStillGeneratesForecastWhenConfiguredForecastDaysIsZero() {
        val content = buildImageExportContent(
            displayRecords = DemoData.records,
            analysisRecords = DemoData.records,
            request = demoRequest(
                includeForecast = true,
                settings = AppSettings(forecastDays = 0),
            ),
        )
        assertTrue(content.hasForecastOverlays)
    }

    @Test
    fun multiColumnStatsLayoutUsesThreeMetricColumnsAndTwoChartColumnsWithoutOverlap() {
        val content = buildImageExportContent(
            displayRecords = DemoData.records,
            analysisRecords = DemoData.records,
            request = demoRequest(includeStats = true),
        )
        val layout = computeImageExportLayout(content, legendLineCount = 2)
        val statsLayout = layout.statsLayout
        assertNotNull(statsLayout)
        statsLayout!!

        // 6 metrics arranged on a single 6-column row without overlap
        assertEquals(6, statsLayout.metricRects.size)
        for (i in 1 until statsLayout.metricRects.size) {
            assertEquals(statsLayout.metricRects[0].top, statsLayout.metricRects[i].top, 0.01f)
            assertTrue(statsLayout.metricRects[i].left > statsLayout.metricRects[i - 1].right)
        }
        assertTrue(statsLayout.metricRects.last().right <= layout.widthDp)

        // All 6 charts arranged in 2 columns x 3 rows
        assertEquals(6, statsLayout.chartSlots.size)
        assertEquals(statsLayout.chartSlots[0].containerRect.top, statsLayout.chartSlots[1].containerRect.top, 0.01f)
        assertEquals(statsLayout.chartSlots[2].containerRect.top, statsLayout.chartSlots[3].containerRect.top, 0.01f)
        assertEquals(statsLayout.chartSlots[4].containerRect.top, statsLayout.chartSlots[5].containerRect.top, 0.01f)
        assertTrue(statsLayout.chartSlots[1].containerRect.left > statsLayout.chartSlots[0].containerRect.right)
        assertTrue(statsLayout.chartSlots[2].containerRect.top > statsLayout.chartSlots[0].containerRect.bottom)
        assertTrue(statsLayout.chartSlots[5].containerRect.bottom <= statsLayout.bottomDp)
    }

    @Test
    fun emptyRangeProducesValidCompactLayout() {
        val content = buildImageExportContent(
            displayRecords = emptyList(),
            analysisRecords = emptyList(),
            request = demoRequest(
                startDate = LocalDate.of(2026, 1, 1),
                endDate = LocalDate.of(2026, 1, 10),
                includeStats = true,
            ),
        )
        assertEquals(0, content.recordCount)
        assertFalse(content.actogramLayout.hasRealData)
        val layout = computeImageExportLayout(content)
        assertEquals(1600, layout.widthPx)
        assertTrue(layout.totalHeightPx > layout.headerHeightPx)
    }

    @Test
    fun visibleActogramRowsForBandCoversAllRowsAcrossBands() {
        val rowCount = 40
        val actogramTopPx = 200
        val axisHeightPx = 60f
        val rowHeightPx = 44f
        val totalHeight = actogramTopPx + axisHeightPx.toInt() + rowCount * rowHeightPx.toInt() + 100

        val covered = mutableSetOf<Int>()
        var bandTop = 0
        while (bandTop < totalHeight) {
            val bandBottom = minOf(bandTop + 256, totalHeight)
            val rows = visibleActogramRowsForBand(
                rowCount = rowCount,
                actogramTopPx = actogramTopPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
                bandTopPx = bandTop,
                bandBottomPx = bandBottom,
            )
            rows.forEach { covered += it }
            bandTop = bandBottom
        }
        assertEquals((0 until rowCount).toSet(), covered)
    }

    @Test
    fun suggestedFileNameAndSummaryReflectExportScope() {
        val range = SleepExportRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31), zoneId)
        assertEquals(
            "darkhour-actogram-2026-01-01-to-2026-03-31.png",
            suggestedImageExportFileName(range, includeStats = false),
        )
        assertEquals(
            "darkhour-actogram-stats-2026-01-01-to-2026-03-31.png",
            suggestedImageExportFileName(range, includeStats = true),
        )
        val allRange = SleepExportRange(LocalDate.ofEpochDay(0), LocalDate.of(2026, 3, 31), zoneId)
        assertEquals(
            "darkhour-actogram-all-to-2026-03-31.png",
            suggestedImageExportFileName(allRange, includeStats = false),
        )
        assertEquals(
            "Exported actogram and stats PNG (1600×2400 px, 12 sleep records)",
            ImageExportResult(
                widthPx = 1600,
                heightPx = 2400,
                recordCount = 12,
                includesStats = true,
                destination = ImageExportDestination.SAVE_FILE,
            ).summaryText(),
        )
    }

    @Test
    fun collapsesLongEmptyGapsInExportEvenWithSchedulesAndPreservesDoublePlotContext() {
        val records = buildList {
            for (dayOffset in 0L..9L) {
                add(sleepRecordOn(LocalDate.of(2025, 1, 1).plusDays(dayOffset), id = dayOffset + 1))
            }
            // 180-day gap
            for (dayOffset in 0L..9L) {
                add(sleepRecordOn(LocalDate.of(2025, 7, 10).plusDays(dayOffset), id = 100 + dayOffset))
            }
        }
        val request = demoRequest(
            startDate = LocalDate.of(2025, 1, 1),
            endDate = LocalDate.of(2025, 7, 25),
            includeStats = true,
            includeForecast = false,
            includeSchedule = true,
            displayOptions = ActogramDisplayOptions(
                rowHeightDp = 22f,
                doublePlot = true,
                order = ActogramOrder.NEWEST_FIRST,
            ),
        )
        val content = buildImageExportContent(records, records, request)
        val gapRows = content.displayedRows.filterIsInstance<ActogramDisplayRow.Gap>()
        assertEquals(1, gapRows.size)
        assertTrue("Expected > 100 omitted days, got ${gapRows.single().omittedRowCount}", gapRows.single().omittedRowCount > 100)
        assertTrue(
            "Expected collapsed row count well below full calendar span, got ${content.displayedRows.size}",
            content.displayedRows.size < 40,
        )

        // Check double-plot boundary behavior around the gap in NEWEST_FIRST order
        val gapIndex = content.displayedRows.indexOfFirst { it is ActogramDisplayRow.Gap }
        val rowAboveGap = content.displayedRows[gapIndex - 1]
        val rowBelowGap = content.displayedRows[gapIndex + 1]
        assertTrue(rowAboveGap is ActogramDisplayRow.Data)
        assertTrue(rowBelowGap is ActogramDisplayRow.Data)
        assertNull(rowBelowGap.doublePlotNextDataRowOrNull(content.displayedRows, gapIndex + 1, ActogramOrder.NEWEST_FIRST))
        assertNotNull(rowAboveGap.doublePlotNextDataRowOrNull(content.displayedRows, gapIndex - 1, ActogramOrder.NEWEST_FIRST))

        // Row height remains full uncompacted 22dp instead of being crushed by empty gap days
        val layout = computeImageExportLayout(content)
        assertEquals(22f, layout.effectiveRowHeightDp, 0.01f)
    }

    @Test
    fun keepsShortEmptyGapsUncollapsedInExport() {
        val records = listOf(
            sleepRecordOn(LocalDate.of(2026, 3, 1), id = 1),
            sleepRecordOn(LocalDate.of(2026, 3, 2), id = 2),
            // 5-day gap (below collapse threshold)
            sleepRecordOn(LocalDate.of(2026, 3, 8), id = 3),
            sleepRecordOn(LocalDate.of(2026, 3, 9), id = 4),
        )
        val content = buildImageExportContent(
            displayRecords = records,
            analysisRecords = records,
            request = demoRequest(
                startDate = LocalDate.of(2026, 3, 1),
                endDate = LocalDate.of(2026, 3, 10),
                includeForecast = false,
                includeSchedule = false,
            ),
        )
        assertTrue(content.displayedRows.none { it is ActogramDisplayRow.Gap })
    }

    private fun sleepRecordOn(date: LocalDate, id: Long): SleepRecord {
        val start = date.atTime(23, 0).toInstant(ZoneOffset.UTC)
        val end = date.plusDays(1).atTime(7, 0).toInstant(ZoneOffset.UTC)
        return SleepRecord(
            logId = id,
            dateOfSleep = date.plusDays(1),
            startTime = start,
            endTime = end,
            startZoneOffset = ZoneOffset.UTC,
            endZoneOffset = ZoneOffset.UTC,
            durationMs = 8 * 3_600_000L,
            durationHours = 8.0,
            minutesAsleep = 450,
            minutesAwake = 30,
            efficiency = 94,
            isMainSleep = true,
            sleepScore = 0.85,
            stages = null,
            stageData = emptyList(),
        )
    }
}
