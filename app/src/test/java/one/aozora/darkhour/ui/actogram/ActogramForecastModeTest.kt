package one.aozora.darkhour.ui.actogram

import one.aozora.darkhour.core.circadian.CircadianConfidence
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.actogramForecastDays
import one.aozora.darkhour.ui.withHiddenActogramForecastTail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

class ActogramForecastModeTest {

    @Test
    fun pullResistanceDampsLinearlyAndCapsOvershoot() {
        val threshold = 100f
        assertEquals(0f, pullToForecastResistance(0f, threshold), 0.001f)
        assertEquals(0f, pullToForecastResistance(-20f, threshold), 0.001f)

        val halfwayRaw = threshold / (2f * ActogramForecastDefaults.PullResistanceFactor)
        assertEquals(50f, pullToForecastResistance(halfwayRaw, threshold), 0.01f)

        val exactThresholdRaw = threshold / ActogramForecastDefaults.PullResistanceFactor
        assertEquals(threshold, pullToForecastResistance(exactThresholdRaw, threshold), 0.01f)

        val hugeOvershoot = pullToForecastResistance(10_000f, threshold)
        assertEquals(
            threshold * ActogramForecastDefaults.MaxIndicatorFraction,
            hugeOvershoot,
            0.01f,
        )
    }

    @Test
    fun pullStateTriggersOnDownwardPullInNewestFirstAndUnwindsOnUpwardDrag() {
        val state = PullToForecastState(initialThresholdPx = 100f)

        // Upward drag with no active pull is ignored.
        assertEquals(
            0f,
            state.onPostScrollDelta(-40f, ActogramOrder.NEWEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertFalse(state.isPulling)

        // Side-effect (fling) overscroll never activates pull.
        assertEquals(
            0f,
            state.onPostScrollDelta(200f, ActogramOrder.NEWEST_FIRST, enabled = true, isUserInput = false),
            0.001f,
        )
        assertFalse(state.isPulling)

        // User pulls down past threshold.
        assertEquals(
            200f,
            state.onPostScrollDelta(200f, ActogramOrder.NEWEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertTrue(state.isPulling)
        assertTrue(state.isThresholdReached)

        // User drags back up below threshold before releasing.
        assertEquals(
            -120f,
            state.onPreScrollDelta(-120f, ActogramOrder.NEWEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertFalse(state.isThresholdReached)
        assertFalse(state.consumeRelease(enabled = true))

        // Pulling back past threshold triggers release.
        state.onPostScrollDelta(140f, ActogramOrder.NEWEST_FIRST, enabled = true, isUserInput = true)
        assertTrue(state.isThresholdReached)
        assertTrue(state.consumeRelease(enabled = true))
    }

    @Test
    fun pullStateTriggersOnUpwardPullInOldestFirst() {
        val state = PullToForecastState(initialThresholdPx = 100f)

        // Downward pull does not activate in oldest-first mode.
        assertEquals(
            0f,
            state.onPostScrollDelta(200f, ActogramOrder.OLDEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertFalse(state.isPulling)

        // Upward pull at bottom edge activates and triggers.
        assertEquals(
            -200f,
            state.onPostScrollDelta(-200f, ActogramOrder.OLDEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertTrue(state.isThresholdReached)
        assertTrue(state.consumeRelease(enabled = true))

        // Downward drag unwinds pull.
        assertEquals(
            150f,
            state.onPreScrollDelta(150f, ActogramOrder.OLDEST_FIRST, enabled = true, isUserInput = true),
            0.001f,
        )
        assertFalse(state.isThresholdReached)
        assertFalse(state.consumeRelease(enabled = true))
    }

    @Test
    fun pullStateDoesNothingWhenDisabled() {
        val state = PullToForecastState(initialThresholdPx = 100f)
        assertEquals(
            0f,
            state.onPostScrollDelta(300f, ActogramOrder.NEWEST_FIRST, enabled = false, isUserInput = true),
            0.001f,
        )
        assertFalse(state.isPulling)
        assertFalse(state.consumeRelease(enabled = false))
    }

    @Test
    fun visibleForecastDaysTracksFurthestVisibleDayInNewestFirst() {
        val baseDate = LocalDate.of(2026, 6, 15)
        val layout = buildForecastLayout(baseDate = baseDate, forecastDays = 30)
        val displayedRows = layout.rowsForDisplay(
            order = ActogramOrder.NEWEST_FIRST,
            minimumRows = 0,
            includeLegend = true,
        )
        val axisHeightPx = 60f
        val rowHeightPx = 40f
        val viewportHeightPx = axisHeightPx + rowHeightPx * 10 // 10 rows visible

        // Top of actogram shows forecast day 30 down to day 21 -> commits 30.
        assertEquals(
            30,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = 0f,
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )

        // Scrolled down 23 rows -> top visible row is forecast day 7 -> commits 7.
        assertEquals(
            7,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = 23f * rowHeightPx,
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )

        // Scrolled down 30 rows -> top visible row is baseDate (observed) -> commits 0.
        assertEquals(
            0,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = 30f * rowHeightPx,
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )
    }

    @Test
    fun visibleForecastDaysTracksFurthestVisibleDayInOldestFirst() {
        val baseDate = LocalDate.of(2026, 6, 15)
        val layout = buildForecastLayout(baseDate = baseDate, forecastDays = 30)
        val displayedRows = layout.rowsForDisplay(
            order = ActogramOrder.OLDEST_FIRST,
            minimumRows = 0,
            includeLegend = true,
        )
        val axisHeightPx = 60f
        val rowHeightPx = 40f
        val viewportHeightPx = axisHeightPx + rowHeightPx * 10
        val maxScrollPx = calculateActogramMaxScrollOffset(
            realRowCount = displayedRows.size,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = 240f,
        )

        // Bottom of oldest-first shows forecast day 30 -> commits 30.
        assertEquals(
            30,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = maxScrollPx,
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )

        // Scrolled up 23 rows from bottom -> bottom visible row is forecast day 7 -> commits 7.
        assertEquals(
            7,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = maxScrollPx - 23f * rowHeightPx,
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )

        // Scrolled up past all 30 forecast rows -> commits 0.
        assertEquals(
            0,
            calculateVisibleForecastDays(
                displayedRows = displayedRows,
                rowHours = layout.rowHours,
                forecastBaseDate = baseDate,
                scrollOffsetPx = (maxScrollPx - 30f * rowHeightPx).coerceAtLeast(0f),
                viewportHeightPx = viewportHeightPx,
                axisHeightPx = axisHeightPx,
                rowHeightPx = rowHeightPx,
            ),
        )
    }

    @Test
    fun scrollAnchorPreservesPositionOnEnterCommitAndClampsOnCancel() {
        val baseDate = LocalDate.of(2026, 6, 15)
        val rowHeightPx = 40f
        val axisHeightPx = 60f
        val viewportHeightPx = axisHeightPx + rowHeightPx * 10

        val layout2 = buildForecastLayout(baseDate = baseDate, forecastDays = 2)
        val layout7 = buildForecastLayout(baseDate = baseDate, forecastDays = 7)
        val layout30 = buildForecastLayout(baseDate = baseDate, forecastDays = 30)

        val rows2 = layout2.rowsForDisplay(ActogramOrder.NEWEST_FIRST, 0, includeLegend = true)
        val rows7 = layout7.rowsForDisplay(ActogramOrder.NEWEST_FIRST, 0, includeLegend = true)
        val rows30 = layout30.rowsForDisplay(ActogramOrder.NEWEST_FIRST, 0, includeLegend = true)

        val maxScroll30 = calculateActogramMaxScrollOffset(
            realRowCount = rows30.size,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = 240f,
        )
        val maxScroll7 = calculateActogramMaxScrollOffset(
            realRowCount = rows7.size,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = 240f,
        )
        val maxScroll2 = calculateActogramMaxScrollOffset(
            realRowCount = rows2.size,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = 240f,
        )

        // 1. Entering forecast mode from top of 2-day layout keeps D+2 anchored at index 28.
        val enterAnchor = captureTopRowAnchor(rows2, scrollOffsetPx = 0f, rowHeightPx = rowHeightPx)
        assertNotNull(enterAnchor)
        val anchoredOnEnter = calculateAnchoredScrollOffset(
            displayedRows = rows30,
            order = ActogramOrder.NEWEST_FIRST,
            anchor = enterAnchor!!,
            rowHeightPx = rowHeightPx,
            maxScrollOffsetPx = maxScroll30,
        )
        assertEquals(28f * rowHeightPx, anchoredOnEnter, 0.01f)

        // 2. Committing 7 days while scrolled to D+7 lands cleanly at 0f with zero jump.
        val commitAnchor = captureTopRowAnchor(
            rows30,
            scrollOffsetPx = 23f * rowHeightPx,
            rowHeightPx = rowHeightPx,
        )
        assertNotNull(commitAnchor)
        val anchoredOnCommit = calculateAnchoredScrollOffset(
            displayedRows = rows7,
            order = ActogramOrder.NEWEST_FIRST,
            anchor = commitAnchor!!,
            rowHeightPx = rowHeightPx,
            maxScrollOffsetPx = maxScroll7,
        )
        assertEquals(0f, anchoredOnCommit, 0.01f)

        // 3. Cancelling from D+25 back to 2-day layout clamps cleanly to future edge (0f).
        val cancelAnchor = captureTopRowAnchor(
            rows30,
            scrollOffsetPx = 5f * rowHeightPx,
            rowHeightPx = rowHeightPx,
        )
        assertNotNull(cancelAnchor)
        val anchoredOnCancel = calculateAnchoredScrollOffset(
            displayedRows = rows2,
            order = ActogramOrder.NEWEST_FIRST,
            anchor = cancelAnchor!!,
            rowHeightPx = rowHeightPx,
            maxScrollOffsetPx = maxScroll2,
        )
        assertEquals(0f, anchoredOnCancel, 0.01f)
    }

    @Test
    fun scrollAnchorHandlesLegendRowsAndCancelInOldestFirst() {
        val baseDate = LocalDate.of(2026, 6, 15)
        val rowHeightPx = 40f
        val axisHeightPx = 60f
        val viewportHeightPx = axisHeightPx + rowHeightPx * 10

        val layout2 = buildForecastLayout(baseDate = baseDate, forecastDays = 2)
        val layout30 = buildForecastLayout(baseDate = baseDate, forecastDays = 30)
        val rows2 = layout2.rowsForDisplay(ActogramOrder.OLDEST_FIRST, 0, includeLegend = true)
        val rows30 = layout30.rowsForDisplay(ActogramOrder.OLDEST_FIRST, 0, includeLegend = true)

        val maxScroll2 = calculateActogramMaxScrollOffset(
            realRowCount = rows2.size,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = 240f,
        )

        // Legend rows sit at indices 0..1 in oldest-first; anchoring from scrollOffset 0 still resolves cleanly.
        val topAnchor = captureTopRowAnchor(rows2, scrollOffsetPx = 0f, rowHeightPx = rowHeightPx)
        assertNotNull(topAnchor)
        assertEquals(
            0f,
            calculateAnchoredScrollOffset(
                displayedRows = rows30,
                order = ActogramOrder.OLDEST_FIRST,
                anchor = topAnchor!!,
                rowHeightPx = rowHeightPx,
                maxScrollOffsetPx = 2000f,
            ),
            0.01f,
        )

        // Cancelling from far future (anchored at D+20) back to 2-day layout clamps to maxScroll2.
        val d20Index = rows30.indexOfFirst {
            it is ActogramDisplayRow.Data && it.date == baseDate.plusDays(20)
        }
        assertTrue(d20Index >= 0)
        val cancelAnchor = captureTopRowAnchor(
            rows30,
            scrollOffsetPx = d20Index * rowHeightPx,
            rowHeightPx = rowHeightPx,
        )
        assertNotNull(cancelAnchor)
        assertEquals(
            maxScroll2,
            calculateAnchoredScrollOffset(
                displayedRows = rows2,
                order = ActogramOrder.OLDEST_FIRST,
                anchor = cancelAnchor!!,
                rowHeightPx = rowHeightPx,
                maxScrollOffsetPx = maxScroll2,
            ),
            0.01f,
        )
    }

    private fun buildForecastLayout(
        baseDate: LocalDate,
        forecastDays: Int,
        observedDays: Int = 15,
    ): ActogramLayout {
        val firstDate = baseDate.minusDays((observedDays - 1).toLong())
        val records = (0 until observedDays).map { dayOffset ->
            val date = firstDate.plusDays(dayOffset.toLong())
            val start = date.atTime(1, 0).toInstant(ZoneOffset.UTC)
            val end = start.plus(Duration.ofHours(8))
            SleepRecord(
                logId = dayOffset.toLong() + 1L,
                dateOfSleep = date,
                startTime = start,
                endTime = end,
                durationMs = Duration.ofHours(8).toMillis(),
                durationHours = 8.0,
                efficiency = 90,
                minutesAsleep = 440,
                minutesAwake = 40,
                isMainSleep = true,
                startZoneOffset = ZoneOffset.UTC,
                endZoneOffset = ZoneOffset.UTC,
            )
        }
        val extraDays = actogramForecastDays(forecastDays)
        val circadianDays = (0 until observedDays + extraDays).map { index ->
            val date = firstDate.plusDays(index.toLong())
            val isForecast = index >= observedDays
            CircadianDay(
                date = date,
                nightStartHour = 1.0,
                nightEndHour = 9.0,
                confidenceScore = if (isForecast) 0.5 else 0.9,
                confidence = if (isForecast) CircadianConfidence.MEDIUM else CircadianConfidence.HIGH,
                localTau = 24.0,
                localDrift = 0.0,
                isForecast = isForecast,
                isGap = false,
            )
        }
        return ActogramLayoutEngine.build(
            records = records,
            circadianDays = circadianDays,
            rowHours = 24.0,
            minimumRows = 7,
            referenceDate = baseDate,
        ).withHiddenActogramForecastTail(extraDays > forecastDays)
    }
}
