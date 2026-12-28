package one.aozora.darkhour.ui.stats

import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.circadian.CircadianConfidence
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.model.SleepStages
import one.aozora.darkhour.core.periodogram.PeriodogramPoint
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.ui.settings.PeriodogramRangeSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class StatsScreenTest {
    @Test
    fun calculatesDailySleepTimeInBedEfficiencyAndCumulativeShift() {
        val metrics = calculateStatsMetrics(
            records = listOf(
                record(
                    start = "2026-06-01T22:00:00Z",
                    end = "2026-06-02T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 420,
                ),
                record(
                    start = "2026-06-03T22:00:00Z",
                    end = "2026-06-04T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 360,
                ),
            ),
            dailyDriftHours = 0.5,
        )

        assertEquals(3, metrics.daySpan)
        assertEquals(13.0 / 3.0, metrics.sleepHoursPerDay!!, 0.0001)
        assertEquals(16.0 / 3.0, metrics.timeInBedHoursPerDay!!, 0.0001)
        assertEquals(81, metrics.efficiencyPercent)
        assertEquals(0.0625, metrics.cumulativeShiftDays!!, 0.0001)
    }

    @Test
    fun returnsUnavailableMetricsForEmptyData() {
        val metrics = calculateStatsMetrics(emptyList(), dailyDriftHours = 0.5)

        assertEquals(0, metrics.daySpan)
        assertNull(metrics.sleepHoursPerDay)
        assertNull(metrics.timeInBedHoursPerDay)
        assertNull(metrics.efficiencyPercent)
        assertNull(metrics.cumulativeShiftDays)
    }

    @Test
    fun calculatesStatsMetricsExcludingUntrackedMultiDayGaps() {
        val metrics = calculateStatsMetrics(
            records = listOf(
                record(
                    start = "2026-01-01T22:00:00Z",
                    end = "2026-01-02T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 480,
                ),
                record(
                    start = "2026-01-02T22:00:00Z",
                    end = "2026-01-03T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 480,
                ),
                // 3-month untracked gap
                record(
                    start = "2026-04-01T22:00:00Z",
                    end = "2026-04-02T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 480,
                ),
                record(
                    start = "2026-04-02T22:00:00Z",
                    end = "2026-04-03T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 480,
                ),
            ),
            dailyDriftHours = 0.5,
        )

        assertEquals(4, metrics.daySpan)
        assertEquals(8.0, metrics.sleepHoursPerDay!!, 0.0001)
        assertEquals(8.0, metrics.timeInBedHoursPerDay!!, 0.0001)
        assertEquals(100, metrics.efficiencyPercent)
    }

    @Test
    fun splitsYearlyTauSeriesAndSuppressesTooltipsAcrossIntraYearGaps() {
        val points = listOf(
            YearlyTauPoint(dayOfYear = 10, tauHours = 24.2, confidence = 0.9),
            YearlyTauPoint(dayOfYear = 11, tauHours = 24.3, confidence = 0.9),
            YearlyTauPoint(dayOfYear = 20, tauHours = 24.4, confidence = 0.8),
            // 60-day gap (> GAP_THRESHOLD_DAYS)
            YearlyTauPoint(dayOfYear = 80, tauHours = 24.8, confidence = 0.9),
            // 20-day gap (> GAP_THRESHOLD_DAYS) after isolated point
            YearlyTauPoint(dayOfYear = 100, tauHours = 24.9, confidence = 0.7),
            YearlyTauPoint(dayOfYear = 101, tauHours = 25.0, confidence = 0.8),
        )
        val segments = splitTauYearSegments(points)
        assertEquals(3, segments.size)
        assertEquals(listOf(10, 11, 20), segments[0].map(YearlyTauPoint::dayOfYear))
        assertEquals(listOf(80), segments[1].map(YearlyTauPoint::dayOfYear))
        assertEquals(listOf(100, 101), segments[2].map(YearlyTauPoint::dayOfYear))

        val series = listOf(YearlyTauSeries(year = 2026, points = points))
        assertEquals(1, tauTooltipValues(series, dayOfYear = 15).size)
        assertTrue(tauTooltipValues(series, dayOfYear = 50).isEmpty())
        assertEquals(1, tauTooltipValues(series, dayOfYear = 80).size)
        assertTrue(tauTooltipValues(series, dayOfYear = 90).isEmpty())
    }

    @Test
    fun statsScopeSummaryShowsRangeCountsAndNapFilter() {
        assertEquals(
            "Health Connect · Last 90 days · 123 records · 92 main sleeps · naps included",
            statsScopeSummary(
                dataRange = HealthDataRange.custom(90),
                includeNaps = true,
                recordCount = 123,
                mainSleepsCount = 92,
            ),
        )
        assertEquals(
            "Health Connect · All available · 1 record · 1 main sleep · naps excluded",
            statsScopeSummary(
                dataRange = HealthDataRange.ENTIRE_HISTORY,
                includeNaps = false,
                recordCount = 1,
                mainSleepsCount = 1,
            ),
        )
        assertEquals(
            "Health Connect · All available data · 200 records · 150 main sleeps · naps excluded",
            statsScopeSummary(
                dataScope = StatsDataScope.AllAvailable,
                dataRange = HealthDataRange.custom(90),
                includeNaps = false,
                recordCount = 200,
                mainSleepsCount = 150,
            ),
        )
    }

    @Test
    fun calculatesYearlyTauSeriesByDayOfYear() {
        val series = calculateYearlyTauSeries(
            days = listOf(
                circadianDay("2026-06-01", tau = 24.8, weight = 1.0, hasAnchor = true),
                circadianDay("2025-12-31", tau = 24.4, weight = 0.8, hasAnchor = true),
                circadianDay("2025-01-02", tau = 24.2, weight = 1.0, hasAnchor = true),
                circadianDay("2026-06-02", tau = 24.9, weight = 0.5, hasAnchor = false),
                circadianDay("2026-06-03", tau = 27.0, weight = 1.0, hasAnchor = true, isGap = true),
                circadianDay("2026-06-04", tau = 27.0, weight = 1.0, hasAnchor = true, isForecast = true),
                circadianDay("2026-06-05", tau = 27.0, weight = 0.0, hasAnchor = true),
            ),
        )

        assertEquals(listOf(2025, 2026), series.map { it.year })
        assertEquals(listOf(2, 365), series[0].points.map { it.dayOfYear })
        assertEquals(listOf(24.2, 24.4), series[0].points.map { it.tauHours })
        assertEquals(listOf(152, 153), series[1].points.map { it.dayOfYear })
        assertEquals(listOf(24.8, 24.9), series[1].points.map { it.tauHours })
        assertEquals(listOf(1.0, 0.5), series[1].points.map { it.confidence })
    }

    @Test
    fun tauAxisRangeUsesDataBoundsWithoutForcingTwentyFourHours() {
        val range = tauAxisRange(listOf(24.82, 24.91, 25.03))

        assertEquals(24.7, range.min, 0.0001)
        assertEquals(25.2, range.max, 0.0001)
    }

    @Test
    fun astronomicalSeasonBandsCoverApproximateYearBoundaries() {
        val bands = astronomicalSeasonBands()

        assertEquals(1, bands.first().startDay)
        assertEquals(366, bands.last().endDay)
        assertEquals(listOf(79, 172, 265, 355), bands.dropLast(1).map { it.endDay })
    }

    @Test
    fun yearGradientColorsSeparateDistantYears() {
        val first = yearGradientColor(year = 2020, minYear = 2020, maxYear = 2024)
        val middle = yearGradientColor(year = 2022, minYear = 2020, maxYear = 2024)
        val last = yearGradientColor(year = 2024, minYear = 2020, maxYear = 2024)

        assertNotEquals(first, middle)
        assertNotEquals(first, last)
        assertNotEquals(middle, last)
    }

    @Test
    fun defaultsToNewestFourTauYearsAndHonorsPersistedSelection() {
        val series = (2020..2025).map { YearlyTauSeries(it, emptyList()) }

        assertEquals(setOf(2022, 2023, 2024, 2025), selectedTauYears(series, null))
        assertEquals(setOf(2020, 2024), selectedTauYears(series, setOf(2019, 2020, 2024)))
        assertEquals(emptySet<Int>(), selectedTauYears(series, emptySet()))
    }

    @Test
    fun periodogramSelectionUsesNearestPointWithinPlotBounds() {
        val points = listOf(
            PeriodogramPoint(period = 23.0, power = 0.1),
            PeriodogramPoint(period = 24.0, power = 0.4),
            PeriodogramPoint(period = 25.0, power = 0.2),
        )

        assertEquals(points[1], periodogramPointAtX(points, 51f, 0f, 100f))
        assertNull(periodogramPointAtX(points, -1f, 0f, 100f))
        assertNull(periodogramPointAtX(points, 50f, 100f, 100f))
    }

    @Test
    fun periodogramGestureSpeedSeparatesSwipeFromSlowScrub() {
        assertTrue(
            horizontalSpeedDpPerSecond(
                displacementPx = 300f,
                elapsedMillis = 500L,
                density = 1f,
            ) > QUICK_SWIPE_SPEED_DP_PER_SECOND,
        )
        assertTrue(
            horizontalSpeedDpPerSecond(
                displacementPx = 300f,
                elapsedMillis = 3_000L,
                density = 1f,
            ) < QUICK_SWIPE_SPEED_DP_PER_SECOND,
        )
    }

    @Test
    fun periodogramRangeRunsNewestToOldestAndAllowsOneMonth() {
        val bounds = PeriodogramMonthBounds(
            newest = YearMonth.of(2026, 7),
            oldest = YearMonth.of(2025, 7),
        )

        assertEquals(0f..12f, periodogramRangeOffsets(PeriodogramRangeSelection(), bounds))
        assertEquals(
            PeriodogramRangeSelection(
                newestMonth = YearMonth.of(2026, 2),
                oldestMonth = YearMonth.of(2026, 2),
            ),
            periodogramSelectionForOffsets(5f..5f, bounds),
        )
    }

    @Test
    fun periodogramOuterTicksPersistAsMovingBoundarySentinels() {
        val bounds = PeriodogramMonthBounds(
            newest = YearMonth.of(2026, 7),
            oldest = YearMonth.of(2020, 1),
        )
        val selection = periodogramSelectionForOffsets(
            offsets = 0f..bounds.lastMonthOffset.toFloat(),
            bounds = bounds,
        )

        assertEquals(PeriodogramRangeSelection(), selection)
        assertEquals(
            ResolvedPeriodogramMonthRange(
                newest = YearMonth.of(2026, 8),
                oldest = YearMonth.of(2019, 12),
            ),
            resolvePeriodogramMonthRange(
                selection,
                PeriodogramMonthBounds(
                    newest = YearMonth.of(2026, 8),
                    oldest = YearMonth.of(2019, 12),
                ),
            ),
        )
    }

    @Test
    fun periodogramYearTicksMarkJanuaryFromNewestToOldest() {
        assertEquals(
            listOf(6, 18, 30),
            periodogramYearBoundaryOffsets(
                PeriodogramMonthBounds(
                    newest = YearMonth.of(2026, 7),
                    oldest = YearMonth.of(2023, 10),
                ),
            ),
        )
        assertEquals(
            listOf(0, 12),
            periodogramYearBoundaryOffsets(
                PeriodogramMonthBounds(
                    newest = YearMonth.of(2026, 1),
                    oldest = YearMonth.of(2025, 1),
                ),
            ),
        )
    }

    @Test
    fun periodogramRecordFilterIncludesBothSelectedBoundaryMonths() {
        val records = listOf(
            record("2026-01-05T22:00:00Z", "2026-01-06T06:00:00Z", 8.0, 420),
            record("2026-02-05T22:00:00Z", "2026-02-06T06:00:00Z", 8.0, 420),
            record("2026-03-05T22:00:00Z", "2026-03-06T06:00:00Z", 8.0, 420),
        )

        assertEquals(
            listOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 2, 5)),
            filterPeriodogramRecords(
                records,
                ResolvedPeriodogramMonthRange(
                    newest = YearMonth.of(2026, 2),
                    oldest = YearMonth.of(2026, 1),
                ),
            ).map { it.dateOfSleep },
        )
    }

    @Test
    fun tauTooltipUsesNearestValueForEachEnabledYearNewestFirst() {
        val values = tauTooltipValues(
            series = listOf(
                YearlyTauSeries(
                    year = 2025,
                    points = listOf(
                        YearlyTauPoint(100, 24.2, 1.0),
                        YearlyTauPoint(110, 24.4, 1.0),
                    ),
                ),
                YearlyTauSeries(
                    year = 2026,
                    points = listOf(
                        YearlyTauPoint(100, 24.6, 1.0),
                        YearlyTauPoint(110, 24.8, 1.0),
                    ),
                ),
            ),
            dayOfYear = 105,
        )

        assertEquals(listOf(2026, 2025), values.map { it.year })
        assertEquals(listOf(105, 105), values.map { it.point.dayOfYear })
        assertEquals(24.7, values[0].point.tauHours, 0.0001)
        assertEquals(24.3, values[1].point.tauHours, 0.0001)
        assertEquals("Feb 29", formatTauDayOfYear(60))
    }

    @Test
    fun tauTooltipDoesNotExtrapolatePastAYearsPlottedRange() {
        val values = tauTooltipValues(
            series = listOf(
                YearlyTauSeries(
                    year = 2026,
                    points = listOf(
                        YearlyTauPoint(100, 24.6, 1.0),
                        YearlyTauPoint(110, 24.8, 1.0),
                    ),
                ),
            ),
            dayOfYear = 120,
        )

        assertEquals(emptyList<TauTooltipValue>(), values)
    }

    @Test
    fun tauDaySelectionMapsPlotEdgesToCalendarYear() {
        assertEquals(1, tauDayAtX(10f, 10f, 110f))
        assertEquals(366, tauDayAtX(110f, 10f, 110f))
        assertNull(tauDayAtX(9f, 10f, 110f))
    }

    @Test
    fun weekdaySleepBreakdownAssignsToEndDateSplitsNapsAndHandlesGaps() {
        val records = listOf(
            // Starts Mon 2026-06-01 23:00+03:00, ends Tue 2026-06-02 07:00+03:00 -> counts on Tuesday
            record(
                start = "2026-06-01T20:00:00Z",
                end = "2026-06-02T04:00:00Z",
                durationHours = 8.0,
                minutesAsleep = 420,
                isMainSleep = true,
                zoneOffset = ZoneOffset.ofHours(3),
            ),
            // Nap ending same Tuesday 2026-06-02 15:00+03:00 -> stacks on Tuesday
            record(
                start = "2026-06-02T11:00:00Z",
                end = "2026-06-02T12:00:00Z",
                durationHours = 1.0,
                minutesAsleep = 60,
                isMainSleep = false,
                zoneOffset = ZoneOffset.ofHours(3),
            ),
            // 1-day skip on Wed 2026-06-03 (<3 days -> included as 0h tracked day!)
            // Next sleep ends Thu 2026-06-04 08:00+03:00 -> counts on Thursday
            record(
                start = "2026-06-03T21:00:00Z",
                end = "2026-06-04T05:00:00Z",
                durationHours = 8.0,
                minutesAsleep = 480,
                isMainSleep = true,
                zoneOffset = ZoneOffset.ofHours(3),
            ),
            // 5-day untracked gap (Jun 5..9 -> >=3 days -> excluded!)
            // Next sleep ends Wed 2026-06-10 08:00+03:00 -> counts on Wednesday (2nd Wed tracked)
            record(
                start = "2026-06-09T23:00:00Z",
                end = "2026-06-10T05:00:00Z",
                durationHours = 6.0,
                minutesAsleep = 360,
                isMainSleep = true,
                zoneOffset = ZoneOffset.ofHours(3),
            ),
        )

        val breakdown = calculateWeekdaySleepDuration(records)
        assertTrue(breakdown.hasData)
        assertTrue(breakdown.hasNaps)

        val mon = breakdown.buckets[0]
        val tue = breakdown.buckets[1]
        val wed = breakdown.buckets[2]
        val thu = breakdown.buckets[3]
        val fri = breakdown.buckets[4]

        assertEquals(0, mon.dayCount)
        assertEquals(1, tue.dayCount)
        assertEquals(8.0, tue.totalSleepHours, 0.0001)
        assertEquals(7.0, tue.mainSleepHours, 0.0001)
        assertEquals(1.0, tue.napHours, 0.0001)
        // Two tracked Wednesdays: Jun 3 (0h) + Jun 10 (6h) -> 3.0h avg
        assertEquals(2, wed.dayCount)
        assertEquals(3.0, wed.totalSleepHours, 0.0001)
        assertEquals(1, thu.dayCount)
        assertEquals(8.0, thu.totalSleepHours, 0.0001)
        // Untracked gap days (Fri..Tue) excluded
        assertEquals(0, fri.dayCount)
        assertEquals((8.0 + 0.0 + 8.0 + 6.0) / 4.0, breakdown.overallMeanHours, 0.0001)
    }

    @Test
    fun monthlySleepBreakdownAndEndMonthFilterRespectEndDate() {
        val juneOvernightEndingInJuly = record(
            start = "2026-06-30T22:00:00Z",
            end = "2026-07-01T06:00:00Z",
            durationHours = 8.0,
            minutesAsleep = 450,
        )
        val juneSleep = record(
            start = "2026-06-15T00:00:00Z",
            end = "2026-06-15T07:00:00Z",
            durationHours = 7.0,
            minutesAsleep = 390,
        )

        val filteredJuneOnly = filterSleepRecordsByEndMonth(
            records = listOf(juneSleep, juneOvernightEndingInJuly),
            range = ResolvedPeriodogramMonthRange(
                newest = YearMonth.of(2026, 6),
                oldest = YearMonth.of(2026, 6),
            ),
        )
        assertEquals(listOf(juneSleep), filteredJuneOnly)

        val breakdown = calculateMonthlySleepDuration(listOf(juneSleep, juneOvernightEndingInJuly))
        assertEquals(1, breakdown.buckets[5].dayCount) // Jun
        assertEquals(6.5, breakdown.buckets[5].totalSleepHours, 0.0001)
        assertEquals(1, breakdown.buckets[6].dayCount) // Jul
        assertEquals(7.5, breakdown.buckets[6].totalSleepHours, 0.0001)
    }

    @Test
    fun gapExclusionDropsThreePlusDayGapsFromNumeratorAndDenominator() {
        val records = listOf(
            // Jun 10 (8h)
            record(start = "2026-06-10T00:00:00Z", end = "2026-06-10T08:00:00Z", durationHours = 8.0, minutesAsleep = 480),
            // 2-day zero-sleep stretch: Jun 11, Jun 12 (< 3 days -> KEPT as tracked days!)
            // Jun 13 (8h)
            record(start = "2026-06-13T00:00:00Z", end = "2026-06-13T08:00:00Z", durationHours = 8.0, minutesAsleep = 480),
            // 3-day zero-sleep gap: Jun 14, Jun 15, Jun 16 (>= 3 days -> EXCLUDED!)
            // Jun 17 (8h)
            record(start = "2026-06-17T00:00:00Z", end = "2026-06-17T08:00:00Z", durationHours = 8.0, minutesAsleep = 480),
            // 30-day multi-month gap: Jun 18 .. Jul 17 (>= 3 days -> EXCLUDED!)
            // Jul 18 (6h)
            record(start = "2026-07-18T00:00:00Z", end = "2026-07-18T06:00:00Z", durationHours = 6.0, minutesAsleep = 360),
        )

        val tracked = trackedCalendarDaysByEndDate(records)
        assertEquals(
            listOf(
                LocalDate.of(2026, 6, 10),
                LocalDate.of(2026, 6, 11),
                LocalDate.of(2026, 6, 12),
                LocalDate.of(2026, 6, 13),
                LocalDate.of(2026, 6, 17),
                LocalDate.of(2026, 7, 18),
            ),
            tracked,
        )

        val monthly = calculateMonthlySleepDuration(records)
        val june = monthly.buckets[5]
        val july = monthly.buckets[6]
        // June: 5 tracked days (Jun 10, 11, 12, 13, 17) with 24h total -> 4.8h (NOT diluted by Jun 1-9 or Jun 14-30!)
        assertEquals(5, june.dayCount)
        assertEquals(24.0 / 5.0, june.totalSleepHours, 0.0001)
        // July: 1 tracked day (Jul 18) with 6h -> 6.0h (NOT diluted by Jul 1-17 or Jul 19-31!)
        assertEquals(1, july.dayCount)
        assertEquals(6.0, july.totalSleepHours, 0.0001)
        // Overall: 30h across 6 tracked days -> 5.0h
        assertEquals(30.0 / 6.0, monthly.overallMeanHours, 0.0001)
    }

    @Test
    fun durationChartAxisAndBucketSelectionHandlePartialData() {
        val buckets = listOf(
            SleepDurationBucket("Jan", "January", 10, 8.1, 7.0, 1.1, 8.6),
            SleepDurationBucket("Feb", "February", 0, 0.0, 0.0, 0.0, 0.0),
            SleepDurationBucket("Mar", "March", 10, 7.4, 6.4, 1.0, 8.0),
        )
        assertEquals(10.0, sleepDurationBarAxisMax(buckets), 0.0001)
        assertEquals(
            10.0,
            sleepDurationBarAxisMax(listOf(SleepDurationBucket("00", "00:00", 10, 7.4, 7.4, 0.0, 8.0))),
            0.0001,
        )
        assertEquals(
            10.0,
            sleepDurationBarAxisMax(listOf(SleepDurationBucket("00", "00:00", 10, 7.5, 7.5, 0.0, 8.0))),
            0.0001,
        )
        assertEquals(
            12.0,
            sleepDurationBarAxisMax(listOf(SleepDurationBucket("00", "00:00", 10, 10.2, 10.2, 0.0, 10.8))),
            0.0001,
        )

        assertEquals(0, bucketIndexAtX(buckets, positionX = 15f, plotLeft = 10f, plotRight = 100f))
        assertEquals(2, bucketIndexAtX(buckets, positionX = 95f, plotLeft = 10f, plotRight = 100f))
        assertNull(bucketIndexAtX(buckets, positionX = 5f, plotLeft = 10f, plotRight = 100f))
    }

    @Test
    fun stageSplitPopulatesDeepRemLightInWeekdayBreakdownAndSummary() {
        val staged = record(
            start = "2026-06-06T00:00:00Z", // Saturday
            end = "2026-06-06T08:00:00Z",
            durationHours = 8.0,
            minutesAsleep = 450,
            stages = SleepStages(deep = 90, light = 270, rem = 90, wake = 30),
        )
        val nap = record(
            start = "2026-06-06T14:00:00Z",
            end = "2026-06-06T15:00:00Z",
            durationHours = 1.0,
            minutesAsleep = 60,
            isMainSleep = false,
        )

        val breakdown = calculateWeekdaySleepDuration(listOf(staged, nap))
        assertTrue(breakdown.hasStages)
        assertTrue(breakdown.hasNaps)
        val sat = breakdown.buckets[5]
        assertEquals(1.5, sat.deepHours, 0.0001)
        assertEquals(1.5, sat.remHours, 0.0001)
        assertEquals(4.5, sat.lightHours, 0.0001)
        assertEquals(1.0, sat.napHours, 0.0001)
        assertEquals(8.5, sat.totalSleepHours, 0.0001)

        val stagesSummary = calculateSleepStagesSummary(listOf(staged, nap))!!
        assertEquals(20, stagesSummary.deepPercent)
        assertEquals(20, stagesSummary.remPercent)
        assertEquals(60, stagesSummary.lightPercent)
        assertEquals(90.0, stagesSummary.deepMinutesPerDay, 0.0001)
        assertEquals(90.0, stagesSummary.remMinutesPerDay, 0.0001)
    }

    @Test
    fun hourlySleepProfileSeparatesWeekdaysAndWeekendsAcrossMidnight() {
        val records = listOf(
            // Friday 2026-06-05 23:00 -> Saturday 2026-06-06 07:00
            record(
                start = "2026-06-05T23:00:00Z",
                end = "2026-06-06T07:00:00Z",
                durationHours = 8.0,
                minutesAsleep = 480,
            ),
            // Monday 2026-06-08 00:00 -> 06:00 (after 1-day skip on Sun Jun 7)
            record(
                start = "2026-06-08T00:00:00Z",
                end = "2026-06-08T06:00:00Z",
                durationHours = 6.0,
                minutesAsleep = 360,
            ),
        )

        val profile = calculateHourlySleepProfile(records)
        assertTrue(profile.hasData)
        assertEquals(1, profile.weekdayDays) // Mon Jun 8
        assertEquals(2, profile.weekendDays) // Sat Jun 6 + Sun Jun 7
        assertEquals(100.0, profile.points[23].weekdayPercent, 0.001)
        assertEquals(50.0, profile.points[3].weekendPercent, 0.001) // 1 of 2 weekend days
        assertEquals(100.0, profile.points[3].weekdayPercent, 0.001) // 1 of 1 weekday
        assertEquals(0.0, profile.points[12].overallPercent, 0.001)
        // 14h total sleep across 3 tracked days = 14 / 72 = 19.444...%
        assertEquals(14.0 / 72.0 * 100.0, profile.overallMeanPercent, 0.001)
        assertEquals(100.0, hourlyProfileAxisMax(profile), 0.001)
        assertEquals(0, hourlyProfileHourAtX(11f, 10f, 250f))
        assertEquals(23, hourlyProfileHourAtX(249f, 10f, 250f))
        assertNull(hourlyProfileHourAtX(5f, 10f, 250f))
    }

    @Test
    fun bedtimeHourAndSleepPatternComputeShortSleepAndSplitRates() {
        val records = listOf(
            // Mon Jun 1: 04:00 -> 09:00 (5h main <6h) + 14:00 -> 15:00 (1h nap -> 6h total, split day)
            record("2026-06-01T04:00:00Z", "2026-06-01T09:00:00Z", 5.0, 300, isMainSleep = true),
            record("2026-06-01T14:00:00Z", "2026-06-01T15:00:00Z", 1.0, 60, isMainSleep = false),
            // Tue Jun 2: 22:00 (Jun 1) -> 06:00 (Jun 2) (8h main, monophasic)
            record("2026-06-01T22:00:00Z", "2026-06-02T06:00:00Z", 8.0, 480, isMainSleep = true),
            // Wed Jun 3: 04:30 -> 09:00 (4.5h main <6h, monophasic, <6h day)
            record("2026-06-03T04:30:00Z", "2026-06-03T09:00:00Z", 4.5, 270, isMainSleep = true),
        )

        val bedtime = calculateBedtimeHourSleepDuration(records)
        val bin04 = bedtime.buckets[2] // 04:00-06:00
        val bin22 = bedtime.buckets[11] // 22:00-24:00
        assertEquals(2, bin04.dayCount)
        assertEquals(4.75, bin04.totalSleepHours, 0.0001)
        assertEquals(100, bin04.shortSleepPercent)
        assertEquals(1, bin22.dayCount)
        assertEquals(8.0, bin22.totalSleepHours, 0.0001)
        assertEquals(0, bin22.shortSleepPercent)

        val pattern = calculateSleepPatternSummary(records)!!
        assertEquals(3, pattern.trackedDays)
        assertEquals(2, pattern.singleSleepDays)
        assertEquals(1, pattern.twoSleepDays)
        assertEquals(0, pattern.threePlusSleepDays)
        assertEquals(67, pattern.singleSleepPercent)
        assertEquals(33, pattern.twoSleepPercent)
        assertEquals(0, pattern.threePlusSleepPercent)
        assertTrue(pattern.hasEpisodes)
        assertEquals(33, pattern.shortSleepPercent) // Wed Jun 3 only (Mon had 5+1=6h)
    }

    @Test
    fun rangedCircadianSummaryUsesGlobalAtFullRangeAndObservedMeanWhenNarrowed() {
        val analysis = object : CircadianAnalysis {
            override val days = listOf(
                circadianDay("2026-04-10", tau = 24.4, weight = 0.9, hasAnchor = true),
                circadianDay("2026-05-10", tau = 24.8, weight = 0.9, hasAnchor = true),
                circadianDay("2026-05-11", tau = 25.2, weight = 0.9, hasAnchor = true),
                circadianDay("2026-05-12", tau = 26.0, weight = 0.9, hasAnchor = false, isGap = true),
                circadianDay("2026-05-13", tau = 26.5, weight = 0.9, hasAnchor = false, isForecast = true),
            )
            override val globalTau = 24.65
            override val globalDailyDrift = 0.65
            override val algorithmId = CircadianAlgorithmRegistry.CSF_ID
            override val tau = 24.65
            override val dailyDrift = 0.65
            override val rSquared = 0.0
        }
        val mayRange = ResolvedPeriodogramMonthRange(
            newest = YearMonth.of(2026, 5),
            oldest = YearMonth.of(2026, 5),
        )

        val full = calculateRangedCircadianSummary(analysis, mayRange, isFullRange = true)
        assertEquals(24.65, full.tau, 0.0001)
        assertEquals(0.65, full.dailyDrift, 0.0001)

        val narrowed = calculateRangedCircadianSummary(analysis, mayRange, isFullRange = false)
        assertEquals(25.0, narrowed.tau, 0.0001)
        assertEquals(1.0, narrowed.dailyDrift, 0.0001)
    }

    private fun record(
        start: String,
        end: String,
        durationHours: Double,
        minutesAsleep: Int,
        isMainSleep: Boolean = true,
        zoneOffset: ZoneOffset? = null,
        stages: SleepStages? = null,
    ) = SleepRecord(
        logId = start.hashCode().toLong(),
        dateOfSleep = LocalDate.parse(start.substringBefore('T')),
        startTime = Instant.parse(start),
        endTime = Instant.parse(end),
        durationMs = (durationHours * 3_600_000).toLong(),
        durationHours = durationHours,
        efficiency = 0,
        minutesAsleep = minutesAsleep,
        minutesAwake = (durationHours * 60).toInt() - minutesAsleep,
        isMainSleep = isMainSleep,
        stages = stages,
        startZoneOffset = zoneOffset,
        endZoneOffset = zoneOffset,
    )

    private fun circadianDay(
        date: String,
        tau: Double,
        weight: Double,
        hasAnchor: Boolean,
        isGap: Boolean = false,
        isForecast: Boolean = false,
    ): CircadianDay {
        val localDate = LocalDate.parse(date)
        return CircadianDay(
            date = localDate,
            nightStartHour = 22.0,
            nightEndHour = 6.0,
            confidenceScore = weight,
            confidence = CircadianConfidence.HIGH,
            localTau = tau,
            localDrift = tau - 24.0,
            anchorSleep = if (hasAnchor) {
                record(
                    start = "${date}T22:00:00Z",
                    end = localDate.plusDays(1).toString() + "T06:00:00Z",
                    durationHours = 8.0,
                    minutesAsleep = 420,
                )
            } else {
                null
            },
            isForecast = isForecast,
            isGap = isGap,
        )
    }
}
