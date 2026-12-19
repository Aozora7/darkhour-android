package one.aozora.darkhour.ui.actogram

import androidx.compose.ui.graphics.Color
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightMode
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightSettings
import one.aozora.darkhour.ui.theme.DarkHourDarkColors
import one.aozora.darkhour.ui.theme.DarkHourLightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class ActogramCurrentTimeTest {
    @Test
    fun `calendar mode matches only current local date with fractional hour`() {
        val yesterday = calendarRow(LocalDate.of(2026, 6, 15))
        val today = calendarRow(LocalDate.of(2026, 6, 16))
        val tomorrow = calendarRow(LocalDate.of(2026, 6, 17))
        val now = Instant.parse("2026-06-16T14:30:00Z")

        assertNull(resolveRowCurrentTimeHour(yesterday, 24.0, now, ZoneOffset.UTC))
        assertEquals(
            14.5,
            resolveRowCurrentTimeHour(today, 24.0, now, ZoneOffset.UTC) ?: Double.NaN,
            1e-9,
        )
        assertNull(resolveRowCurrentTimeHour(tomorrow, 24.0, now, ZoneOffset.UTC))
    }

    @Test
    fun `calendar mode handles exact midnight and late night boundaries`() {
        val yesterday = calendarRow(LocalDate.of(2026, 6, 15))
        val today = calendarRow(LocalDate.of(2026, 6, 16))
        val midnight = Instant.parse("2026-06-16T00:00:00Z")
        val lateNight = Instant.parse("2026-06-16T23:59:30Z")

        assertNull(resolveRowCurrentTimeHour(yesterday, 24.0, midnight, ZoneOffset.UTC))
        assertEquals(
            0.0,
            resolveRowCurrentTimeHour(today, 24.0, midnight, ZoneOffset.UTC) ?: Double.NaN,
            1e-9,
        )
        assertEquals(
            23.0 + 59.5 / 60.0,
            resolveRowCurrentTimeHour(today, 24.0, lateNight, ZoneOffset.UTC) ?: Double.NaN,
            1e-9,
        )
    }

    @Test
    fun `calendar mode uses provided timezone when local date differs from UTC`() {
        val utcDay = calendarRow(LocalDate.of(2026, 6, 15))
        val localDay = calendarRow(LocalDate.of(2026, 6, 16))
        val zonePlusTwo = ZoneOffset.ofHours(2)
        val now = Instant.parse("2026-06-15T22:30:00Z")

        assertNull(resolveRowCurrentTimeHour(utcDay, 24.0, now, zonePlusTwo))
        assertEquals(
            0.5,
            resolveRowCurrentTimeHour(localDay, 24.0, now, zonePlusTwo) ?: Double.NaN,
            1e-9,
        )
    }

    @Test
    fun `calendar mode handles DST spring-forward day using local clock hour`() {
        val zone = ZoneId.of("America/New_York")
        val dstDay = calendarRow(LocalDate.of(2026, 3, 8))
        val previousDay = calendarRow(LocalDate.of(2026, 3, 7))
        val nextDay = calendarRow(LocalDate.of(2026, 3, 9))
        // 2026-03-08 03:30 EDT == 07:30 UTC (after clocks spring forward from 02:00 EST to 03:00 EDT)
        val now = Instant.parse("2026-03-08T07:30:00Z")

        assertNull(resolveRowCurrentTimeHour(previousDay, 24.0, now, zone))
        assertEquals(
            3.5,
            resolveRowCurrentTimeHour(dstDay, 24.0, now, zone) ?: Double.NaN,
            1e-9,
        )
        assertNull(resolveRowCurrentTimeHour(nextDay, 24.0, now, zone))
    }

    @Test
    fun `fixed duration tau mode matches exact elapsed window and boundaries`() {
        val rowHours = 24.6
        val rowDurationMs = 88_560_000L
        val firstStart = Instant.parse("2026-06-15T00:00:00Z")
        val secondStart = firstStart.plusMillis(rowDurationMs)
        val firstRow = fixedRow(firstStart)
        val secondRow = fixedRow(secondStart)

        assertEquals(
            0.0,
            resolveRowCurrentTimeHour(firstRow, rowHours, firstStart, ZoneOffset.UTC) ?: Double.NaN,
            1e-9,
        )
        assertEquals(
            12.3,
            resolveRowCurrentTimeHour(
                firstRow,
                rowHours,
                firstStart.plusMillis(rowDurationMs / 2),
                ZoneOffset.UTC,
            ) ?: Double.NaN,
            1e-9,
        )
        assertNull(resolveRowCurrentTimeHour(firstRow, rowHours, secondStart, ZoneOffset.UTC))
        assertEquals(
            0.0,
            resolveRowCurrentTimeHour(secondRow, rowHours, secondStart, ZoneOffset.UTC) ?: Double.NaN,
            1e-9,
        )
    }

    @Test
    fun `elapsed background returns empty at or before zero elapsed time`() {
        val overlays = listOf(overlayBlock(2.0, 8.0, isForecast = true))
        assertEquals(
            emptyList<ElapsedTimeSpan>(),
            resolveElapsedBackgroundSpans(0.0, overlays, showCircadianOverlay = true),
        )
        assertEquals(
            emptyList<ElapsedTimeSpan>(),
            resolveElapsedBackgroundSpans(-1.0, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `elapsed background returns full elapsed span when circadian overlay is hidden or absent`() {
        val overlays = listOf(
            overlayBlock(2.0, 8.0, isForecast = false),
            overlayBlock(11.0, 18.5, isForecast = true),
        )
        assertEquals(
            listOf(ElapsedTimeSpan(0.0, 14.5)),
            resolveElapsedBackgroundSpans(14.5, emptyList(), showCircadianOverlay = true),
        )
        assertEquals(
            listOf(ElapsedTimeSpan(0.0, 14.5)),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = false),
        )
    }

    @Test
    fun `elapsed background omits forecast overlay overlapping current time`() {
        val overlays = listOf(overlayBlock(11.0, 18.5, isForecast = true))
        assertEquals(
            listOf(ElapsedTimeSpan(0.0, 11.0)),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `elapsed background splits around observed circadian night before current time`() {
        val overlays = listOf(overlayBlock(2.0, 9.5, isForecast = false))
        assertEquals(
            listOf(
                ElapsedTimeSpan(0.0, 2.0),
                ElapsedTimeSpan(9.5, 14.5),
            ),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `elapsed background handles wrapped midnight and multiple unsorted overlays`() {
        val overlays = listOf(
            overlayBlock(13.0, 20.0, isForecast = true),
            overlayBlock(0.0, 3.0, isForecast = false),
        )
        assertEquals(
            listOf(ElapsedTimeSpan(3.0, 13.0)),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `elapsed background returns empty when overlays cover entire elapsed window`() {
        val overlays = listOf(overlayBlock(0.0, 16.0, isForecast = true))
        assertEquals(
            emptyList<ElapsedTimeSpan>(),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `elapsed background ignores gap overlays and future overlays after current time`() {
        val overlays = listOf(
            overlayBlock(2.0, 8.0, isForecast = false, isGap = true),
            overlayBlock(16.0, 23.0, isForecast = true),
        )
        assertEquals(
            listOf(ElapsedTimeSpan(0.0, 14.5)),
            resolveElapsedBackgroundSpans(14.5, overlays, showCircadianOverlay = true),
        )
    }

    @Test
    fun `date column background only highlights weekends by default`() {
        val weekday = LocalDate.of(2026, 6, 16) // Tuesday
        val saturday = LocalDate.of(2026, 6, 13)
        val sunday = LocalDate.of(2026, 6, 14)

        assertNull(dateColumnBackgroundColor(weekday, DarkHourDarkColors))
        assertNull(dateColumnBackgroundColor(weekday, DarkHourLightColors))
        assertEquals(
            DarkHourDarkColors.actogramWeekendHighlight.value.toLong(),
            dateColumnBackgroundColor(saturday, DarkHourDarkColors)?.value?.toLong(),
        )
        assertEquals(
            DarkHourDarkColors.actogramWeekendHighlight.value.toLong(),
            dateColumnBackgroundColor(sunday, DarkHourDarkColors)?.value?.toLong(),
        )
        assertEquals(
            DarkHourLightColors.actogramWeekendHighlight.value.toLong(),
            dateColumnBackgroundColor(saturday, DarkHourLightColors)?.value?.toLong(),
        )
        assertEquals(
            DarkHourLightColors.actogramWeekendHighlight.value.toLong(),
            dateColumnBackgroundColor(sunday, DarkHourLightColors)?.value?.toLong(),
        )
    }

    @Test
    fun `date column background honors none and custom highlight modes`() {
        val monday = LocalDate.of(2026, 6, 15)
        val tuesday = LocalDate.of(2026, 6, 16)
        val saturday = LocalDate.of(2026, 6, 13)
        val noneSettings = DayOfWeekHighlightSettings(mode = DayOfWeekHighlightMode.NONE)
        val customSettings = DayOfWeekHighlightSettings(
            mode = DayOfWeekHighlightMode.CUSTOM,
            customColors = mapOf(DayOfWeek.MONDAY to 0xFF3FA9F5L),
        )

        assertNull(dateColumnBackgroundColor(monday, DarkHourDarkColors, noneSettings))
        assertNull(dateColumnBackgroundColor(saturday, DarkHourDarkColors, noneSettings))
        assertNull(dateColumnBackgroundColor(saturday, DarkHourLightColors, noneSettings))

        assertNull(dateColumnBackgroundColor(tuesday, DarkHourDarkColors, customSettings))
        assertNull(dateColumnBackgroundColor(saturday, DarkHourDarkColors, customSettings))
        assertEquals(
            Color(0xFF3FA9F5L).copy(alpha = DarkHourDarkColors.actogramDayHighlightAlpha).value.toLong(),
            dateColumnBackgroundColor(monday, DarkHourDarkColors, customSettings)?.value?.toLong(),
        )
        assertEquals(
            Color(0xFF3FA9F5L).copy(alpha = DarkHourLightColors.actogramDayHighlightAlpha).value.toLong(),
            dateColumnBackgroundColor(monday, DarkHourLightColors, customSettings)?.value?.toLong(),
        )
    }

    private fun calendarRow(date: LocalDate, offset: ZoneOffset = ZoneOffset.UTC): ActogramRow =
        ActogramRow(
            date = date,
            startTime = date.atStartOfDay().toInstant(offset),
            zoneOffset = offset,
            sleeps = emptyList(),
            overlays = emptyList(),
            schedules = emptyList(),
        )

    private fun fixedRow(startTime: Instant, offset: ZoneOffset = ZoneOffset.UTC): ActogramRow =
        ActogramRow(
            date = startTime.atOffset(offset).toLocalDate(),
            startTime = startTime,
            zoneOffset = offset,
            sleeps = emptyList(),
            overlays = emptyList(),
            schedules = emptyList(),
        )

    private fun overlayBlock(
        startHour: Double,
        endHour: Double,
        isForecast: Boolean,
        isGap: Boolean = false,
    ): ActogramOverlayBlock {
        val date = LocalDate.of(2026, 6, 16)
        val start = date.atStartOfDay().toInstant(ZoneOffset.UTC)
            .plusSeconds((startHour * 3600.0).toLong())
        val end = date.atStartOfDay().toInstant(ZoneOffset.UTC)
            .plusSeconds((endHour * 3600.0).toLong())
        return ActogramOverlayBlock(
            startHour = startHour,
            endHour = endHour,
            confidence = 0.85,
            isForecast = isForecast,
            isGap = isGap,
            selection = ActogramSelection.Circadian(
                date = date,
                startTime = start,
                endTime = end,
                zoneOffset = ZoneOffset.UTC,
                confidence = 0.85,
                isForecast = isForecast,
            ),
        )
    }
}
