package one.aozora.darkhour.core.circadian.circular

import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.core.circadian.csf.SyntheticOptions
import one.aozora.darkhour.core.circadian.csf.TauSegment
import one.aozora.darkhour.core.circadian.csf.generateSyntheticRecords
import one.aozora.darkhour.core.circadian.csf.makeSleepRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

class CircularSsmAnalyzerTest {
    @Test
    fun handlesEmptyAndSingleRecordInputsGracefully() {
        val empty = analyzeCircadianCircularSsm(emptyList(), extraDays = 7)
        assertEquals(CIRCULAR_SSM_ALGORITHM_ID, empty.algorithmId)
        assertTrue(empty.days.isEmpty())
        assertEquals(0, empty.anchorCount)

        val single = analyzeCircadianCircularSsm(listOf(makeSleepRecord()), extraDays = 7)
        assertTrue(single.days.isEmpty())
        assertEquals(0, single.anchorCount)
    }

    @Test
    fun recoversFreeRunningEntrainedAndSub24hTau() {
        val cases = listOf(24.0 to 0.15, 25.0 to 0.15, 23.0 to 0.20)
        for ((expectedTau, tolerance) in cases) {
            val records = generateSyntheticRecords(
                SyntheticOptions(tau = expectedTau, days = 90, noise = 0.15, seed = 42, quality = 0.9),
            )
            val analysis = CircadianAlgorithmRegistry.analyze(
                records = records,
                extraDays = 14,
                algorithmId = CircadianAlgorithmRegistry.CIRCULAR_SSM_ID,
            )
            assertEquals(CIRCULAR_SSM_ALGORITHM_ID, analysis.algorithmId)
            assertEquals(14, analysis.days.count { it.isForecast })
            assertTrue(analysis.days.all { it.nightStartHour.isFinite() && it.nightEndHour.isFinite() })
            assertTrue(
                "Expected globalTau ${analysis.globalTau} within $tolerance of $expectedTau",
                abs(analysis.globalTau - expectedTau) <= tolerance,
            )
        }
    }

    @Test
    fun alignsPreMidnightRealHealthConnectRecordsToMidpointDateWithoutDstBias() {
        // Real Health Connect records store dateOfSleep = start local date.
        // Simulate 40 days of entrained 22:00-06:00 sleep (midpoint 02:00 next day)
        // with a DST shift from +03:00 to +02:00 halfway through.
        val start = LocalDate.parse("2025-10-10")
        val records = (0 until 40).map { day ->
            val startDate = start.plusDays(day.toLong())
            val offset = if (day < 20) ZoneOffset.ofHours(3) else ZoneOffset.ofHours(2)
            val startInstant = startDate.atTime(22, 0).toInstant(offset)
            val endInstant = startInstant.plus(Duration.ofHours(8))
            makeSleepRecord(
                logId = 100L + day,
                dateOfSleep = startDate,
                startTime = startInstant,
                endTime = endInstant,
                durationMs = Duration.ofHours(8).toMillis(),
                durationHours = 8.0,
                sleepScore = 0.9,
                startZoneOffset = offset,
                endZoneOffset = offset,
            )
        }

        val analysis = analyzeCircadianCircularSsm(records, extraDays = 5)
        val observed = analysis.days.filterNot { it.isGap || it.isForecast }

        // First sleep starts 2025-10-10 22:00 -> midpoint is 2025-10-11 02:00.
        assertEquals(LocalDate.parse("2025-10-11"), observed.first().date)
        assertEquals(LocalDate.parse("2025-11-19"), observed.last().date)

        val summerMidpoints = observed.take(15).map { normalize((it.nightStartHour + it.nightEndHour) / 2.0) }
        val winterMidpoints = observed.takeLast(15).map { normalize((it.nightStartHour + it.nightEndHour) / 2.0) }
        val summerError = summerMidpoints.map { abs(circDiff(it, 2.0)) }.average()
        val winterError = winterMidpoints.map { abs(circDiff(it, 2.0)) }.average()
        assertTrue("Summer midpoint error $summerError exceeded 0.25h", summerError < 0.25)
        assertTrue("Winter midpoint error $winterError exceeded 0.25h (DST bias!)", winterError < 0.25)
    }

    @Test
    fun emitsGapDaysAcrossLongBreaksAndForecastsOnlyFinalSegment() {
        val seg1 = generateSyntheticRecords(
            SyntheticOptions(days = 25, tau = 24.5, noise = 0.1, startDate = LocalDate.parse("2025-01-01")),
        )
        val seg2 = generateSyntheticRecords(
            SyntheticOptions(days = 25, tau = 24.5, noise = 0.1, startDate = LocalDate.parse("2025-02-20")),
        ).map { it.copy(logId = it.logId + 5000L) }

        val analysis = analyzeCircadianCircularSsm(seg1 + seg2, extraDays = 7)
        val gapDays = analysis.days.filter { it.isGap }
        val forecastDays = analysis.days.filter { it.isForecast }

        assertTrue("Expected >14 gap days, found ${gapDays.size}", gapDays.size > 14)
        assertEquals(7, forecastDays.size)
        assertTrue(forecastDays.all { it.date > gapDays.last().date })
    }

    @Test
    fun tracksScallopedBreakoutSweepWithoutCycleSlip() {
        // 30d slow DSPD (+0.1h/d) -> 8d rapid scalloped sweep (+2.0h/d) -> 25d slow DSPD (+0.1h/d)
        val startDate = LocalDate.parse("2025-03-01")
        val trueMidpoints = DoubleArray(63)
        var phase = 7.0
        for (d in trueMidpoints.indices) {
            trueMidpoints[d] = phase
            phase += when (d) {
                in 0 until 30 -> 0.1
                in 30 until 38 -> 2.0
                else -> 0.1
            }
        }
        val records = trueMidpoints.indices.map { d ->
            val date = startDate.plusDays(d.toLong())
            val midClock = normalize(trueMidpoints[d])
            val midInstant = date.atStartOfDay().toInstant(ZoneOffset.UTC)
                .plusMillis((midClock * 3_600_000.0).toLong())
            val startInstant = midInstant.minus(Duration.ofHours(4))
            val endInstant = midInstant.plus(Duration.ofHours(4))
            makeSleepRecord(
                logId = 500L + d,
                dateOfSleep = startInstant.atOffset(ZoneOffset.UTC).toLocalDate(),
                startTime = startInstant,
                endTime = endInstant,
                durationMs = Duration.ofHours(8).toMillis(),
                durationHours = 8.0,
                sleepScore = 0.9,
                startZoneOffset = ZoneOffset.UTC,
                endZoneOffset = ZoneOffset.UTC,
            )
        }

        val analysis = analyzeCircadianCircularSsm(records)
        val byDate = analysis.days.filterNot { it.isGap || it.isForecast }.associateBy { it.date }
        val errors = trueMidpoints.indices.mapNotNull { d ->
            val day = byDate[startDate.plusDays(d.toLong())] ?: return@mapNotNull null
            abs(circDiff((day.nightStartHour + day.nightEndHour) / 2.0, trueMidpoints[d]))
        }

        assertEquals(trueMidpoints.size, errors.size)
        val maxError = errors.max()
        val meanError = errors.average()
        assertTrue("Scalloped sweep cycle slip: maxError=${maxError}h, meanError=${meanError}h", maxError < 2.5)
        assertTrue("Scalloped sweep mean error ${meanError}h exceeded 0.75h", meanError < 0.75)
    }

    @Test
    fun resistsSingleExtremeEndpointOutlierAndPreservesEdgeContinuity() {
        val base = generateSyntheticRecords(
            SyntheticOptions(days = 80, tau = 24.8, noise = 0.15, seed = 77, quality = 0.9),
        )
        val last = base.last()
        val withOutlier = base.dropLast(1) + last.copy(
            startTime = last.startTime.plus(Duration.ofHours(7)),
            endTime = last.endTime.plus(Duration.ofHours(7)),
        )

        val cleanAnalysis = analyzeCircadianCircularSsm(base, extraDays = 14)
        val outlierAnalysis = analyzeCircadianCircularSsm(withOutlier, extraDays = 14)

        val cleanEdge = cleanAnalysis.days.last { !it.isForecast && !it.isGap }
        val outlierEdge = outlierAnalysis.days.last { !it.isForecast && !it.isGap }
        val edgeShift = abs(
            circDiff(
                (outlierEdge.nightStartHour + outlierEdge.nightEndHour) / 2.0,
                (cleanEdge.nightStartHour + cleanEdge.nightEndHour) / 2.0,
            ),
        )
        val driftShift = abs(outlierEdge.localDrift - cleanEdge.localDrift)
        assertTrue("Single 7h endpoint outlier shifted edge phase by ${edgeShift}h", edgeShift < 1.0)
        assertTrue("Single 7h endpoint outlier shifted edge drift by ${driftShift}h/d", driftShift < 0.25)

        val firstForecast = cleanAnalysis.days.first { it.isForecast }
        val edgeStep = circDiff(
            (firstForecast.nightStartHour + firstForecast.nightEndHour) / 2.0,
            (cleanEdge.nightStartHour + cleanEdge.nightEndHour) / 2.0,
        )
        assertTrue(
            "Edge-to-forecast discontinuity: step=$edgeStep vs localDrift=${cleanEdge.localDrift}",
            abs(edgeStep - cleanEdge.localDrift) < 0.25,
        )
    }

    @Test
    fun recoversFreeRunningDriftAfterTemporaryAlarmTruncation() {
        val start = LocalDate.parse("2025-01-01")
        val records = generateSyntheticRecords(
            SyntheticOptions(days = 110, tau = 25.0, noise = 0.15, seed = 33, startDate = start, quality = 1.0),
        ).map { record ->
            val day = java.time.temporal.ChronoUnit.DAYS.between(start, record.dateOfSleep).toInt()
            if (day !in 60..67) return@map record
            val truncatedDuration = Duration.ofHours(4).plusMinutes(30)
            record.copy(
                endTime = record.startTime.plus(truncatedDuration),
                durationMs = truncatedDuration.toMillis(),
                durationHours = 4.5,
                minutesAsleep = 240,
                minutesAwake = 30,
                sleepScore = 0.45,
            )
        }

        val analysis = analyzeCircadianCircularSsm(records)
        val postRecoveryDrift = analysis.days
            .filter { !it.isGap && !it.isForecast && it.date >= start.plusDays(75) }
            .take(15)
            .map { it.localDrift }
            .average()

        assertTrue("Expected recovered drift > 0.75 h/d, got $postRecoveryDrift", postRecoveryDrift > 0.75)
    }

    @Test
    fun multiSleepDayPreservesTruePhaseWhenSecondaryNapOccurs() {
        val records = generateSyntheticRecords(
            SyntheticOptions(
                days = 60,
                tau = 24.7,
                noise = 0.15,
                seed = 19,
                quality = 0.9,
                napFraction = 0.4,
            ),
        )
        val analysis = analyzeCircadianCircularSsm(records)
        assertTrue(
            "Expected globalTau near 24.7 despite 40% opposite-phase naps, got ${analysis.globalTau}",
            abs(analysis.globalTau - 24.7) < 0.15,
        )
    }

    @Test
    fun adaptsCleanlyAcrossAbruptEntrainmentRelease() {
        val records = generateSyntheticRecords(
            SyntheticOptions(
                days = 110,
                noise = 0.15,
                seed = 55,
                quality = 1.0,
                tauSegments = listOf(TauSegment(75, 24.0), TauSegment(110, 25.0)),
            ),
        )
        val analysis = analyzeCircadianCircularSsm(records, extraDays = 14)
        val observed = analysis.days.filterNot { it.isGap || it.isForecast }
        val entrainedDrift = observed.subList(20, 65).map { it.localDrift }.average()
        val releasedDrift = observed.takeLast(15).map { it.localDrift }.average()

        assertTrue("Expected entrained drift near 0.0, got $entrainedDrift", abs(entrainedDrift) < 0.15)
        assertTrue("Expected released drift > 0.75, got $releasedDrift", releasedDrift > 0.75)
    }

    @Test
    fun startsForecastsAfterTrailingShortSleeps() {
        // 15 days of full 8h sleeps (anchors), followed by 3 days of short (<4h) biphasic sleeps (non-anchors).
        val start = LocalDate.parse("2026-12-08")
        val offset = ZoneOffset.ofHours(2)
        val records = buildList {
            for (day in 0 until 15) {
                val date = start.plusDays(day.toLong())
                val startInstant = date.atTime(4, 0).toInstant(offset)
                add(
                    makeSleepRecord(
                        logId = 1000L + day,
                        dateOfSleep = date,
                        startTime = startInstant,
                        endTime = startInstant.plus(Duration.ofHours(8)),
                        durationMs = Duration.ofHours(8).toMillis(),
                        durationHours = 8.0,
                        sleepScore = 0.9,
                        startZoneOffset = offset,
                        endZoneOffset = offset,
                    ),
                )
            }
            // Dec 23, Dec 24, Dec 25: short sleeps (<4h) that don't qualify as anchors.
            for (day in 15 until 18) {
                val date = start.plusDays(day.toLong())
                val bout1Start = date.atTime(11, 0).toInstant(offset)
                val bout2Start = date.atTime(19, 0).toInstant(offset)
                val shortDuration = Duration.ofMinutes(210)
                add(
                    makeSleepRecord(
                        logId = 2000L + day * 2,
                        dateOfSleep = date,
                        startTime = bout1Start,
                        endTime = bout1Start.plus(shortDuration),
                        durationMs = shortDuration.toMillis(),
                        durationHours = 3.5,
                        sleepScore = 0.6,
                        startZoneOffset = offset,
                        endZoneOffset = offset,
                    ),
                )
                add(
                    makeSleepRecord(
                        logId = 2001L + day * 2,
                        dateOfSleep = date,
                        startTime = bout2Start,
                        endTime = bout2Start.plus(shortDuration),
                        durationMs = shortDuration.toMillis(),
                        durationHours = 3.5,
                        sleepScore = 0.6,
                        isMainSleep = false,
                        startZoneOffset = offset,
                        endZoneOffset = offset,
                    ),
                )
            }
        }

        val extraDays = 7
        val analysis = analyzeCircadianCircularSsm(records, extraDays = extraDays)
        val observed = analysis.days.filterNot { it.isGap || it.isForecast }
        val forecast = analysis.days.filter { it.isForecast }

        assertEquals(LocalDate.parse("2026-12-25"), observed.last().date)
        assertEquals(extraDays, forecast.size)
        assertEquals(LocalDate.parse("2026-12-26"), forecast.first().date)
        assertEquals(LocalDate.parse("2027-01-01"), forecast.last().date)
    }

    @Test
    fun startsForecastsAfterEndDateWhenFinalSleepCrossesMidnight() {
        // 15 days of 18:00-02:00 sleep: midpoint is 22:00 on start date, but sleep ends on the next calendar day.
        val start = LocalDate.parse("2026-12-10")
        val records = (0 until 15).map { day ->
            val date = start.plusDays(day.toLong())
            val startInstant = date.atTime(18, 0).toInstant(ZoneOffset.UTC)
            makeSleepRecord(
                logId = 3000L + day,
                dateOfSleep = date,
                startTime = startInstant,
                endTime = startInstant.plus(Duration.ofHours(8)),
                durationMs = Duration.ofHours(8).toMillis(),
                durationHours = 8.0,
                sleepScore = 0.9,
                startZoneOffset = ZoneOffset.UTC,
                endZoneOffset = ZoneOffset.UTC,
            )
        }

        val extraDays = 5
        val analysis = analyzeCircadianCircularSsm(records, extraDays = extraDays)
        val observed = analysis.days.filterNot { it.isGap || it.isForecast }
        val forecast = analysis.days.filter { it.isForecast }

        // Last sleep starts 2026-12-24 18:00 and ends 2026-12-25 02:00 -> forecast starts 2026-12-26.
        assertEquals(LocalDate.parse("2026-12-25"), observed.last().date)
        assertEquals(extraDays, forecast.size)
        assertEquals(LocalDate.parse("2026-12-26"), forecast.first().date)
        assertEquals(LocalDate.parse("2026-12-30"), forecast.last().date)
    }

    @Test
    fun retainsForecastsWhenTrailingSegmentAfterGapHasTooFewAnchors() {
        val mainSegment = generateSyntheticRecords(
            SyntheticOptions(days = 20, tau = 24.5, noise = 0.1, startDate = LocalDate.parse("2026-01-01")),
        )
        val isolatedDate = LocalDate.parse("2026-02-15")
        val isolatedStart = isolatedDate.atTime(2, 0).toInstant(ZoneOffset.UTC)
        val trailingIsolated = makeSleepRecord(
            logId = 9000L,
            dateOfSleep = isolatedDate,
            startTime = isolatedStart,
            endTime = isolatedStart.plus(Duration.ofHours(8)),
            durationMs = Duration.ofHours(8).toMillis(),
            durationHours = 8.0,
            sleepScore = 0.9,
            startZoneOffset = ZoneOffset.UTC,
            endZoneOffset = ZoneOffset.UTC,
        )

        val extraDays = 7
        val analysis = analyzeCircadianCircularSsm(mainSegment + trailingIsolated, extraDays = extraDays)
        val forecast = analysis.days.filter { it.isForecast }

        assertEquals(extraDays, forecast.size)
    }

    private fun normalize(hour: Double): Double = ((hour % 24.0) + 24.0) % 24.0

    private fun circDiff(a: Double, b: Double): Double {
        var d = normalize(a) - normalize(b)
        if (d > 12.0) d -= 24.0
        if (d <= -12.0) d += 24.0
        return d
    }
}
