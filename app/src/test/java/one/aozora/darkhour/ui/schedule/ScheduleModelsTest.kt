package one.aozora.darkhour.ui.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class ScheduleModelsTest {
    @Test(expected = IllegalArgumentException::class)
    fun scheduleDateRangeRejectsInvertedBounds() {
        ScheduleDateRange(
            start = LocalDate.of(2026, 7, 10),
            end = LocalDate.of(2026, 7, 9),
        )
    }

    @Test
    fun scheduleDateRangeContainsCompareAndFactoryWork() {
        val single = ScheduleDateRange(LocalDate.of(2026, 7, 5))
        assertTrue(single.isSingleDate)
        assertTrue(LocalDate.of(2026, 7, 5) in single)
        assertFalse(LocalDate.of(2026, 7, 6) in single)

        val reversed = scheduleDateRangeOf(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 6))
        assertEquals(ScheduleDateRange(LocalDate.of(2026, 7, 6), LocalDate.of(2026, 7, 10)), reversed)
        assertFalse(reversed.isSingleDate)
        assertTrue(LocalDate.of(2026, 7, 6) in reversed)
        assertTrue(LocalDate.of(2026, 7, 8) in reversed)
        assertTrue(LocalDate.of(2026, 7, 10) in reversed)
        assertFalse(LocalDate.of(2026, 7, 5) in reversed)
        assertFalse(LocalDate.of(2026, 7, 11) in reversed)
        assertTrue(single < reversed)
    }

    @Test
    fun normalizeScheduleExclusionsSortsMergesOverlapsAndKeepsAdjacentDistinct() {
        val input = listOf(
            ScheduleDateRange(LocalDate.of(2026, 7, 12), LocalDate.of(2026, 7, 15)),
            ScheduleDateRange(LocalDate.of(2026, 7, 5)),
            ScheduleDateRange(LocalDate.of(2026, 7, 6)),
            ScheduleDateRange(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 13)),
            ScheduleDateRange(LocalDate.of(2026, 7, 5)),
            ScheduleDateRange(LocalDate.of(2026, 7, 14)),
        )

        val normalized = normalizeScheduleExclusions(input)

        assertEquals(
            listOf(
                ScheduleDateRange(LocalDate.of(2026, 7, 5)),
                ScheduleDateRange(LocalDate.of(2026, 7, 6)),
                ScheduleDateRange(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 15)),
            ),
            normalized,
        )
    }

    @Test
    fun appliesOnEvaluatesBoundsExclusionsEnabledAndDatedEntries() {
        val monday = LocalDate.of(2026, 6, 15)
        val wednesday = LocalDate.of(2026, 6, 17)
        val friday = LocalDate.of(2026, 6, 19)

        val unbounded = weeklyEntry(days = ScheduleWeekdays)
        assertFalse(unbounded.hasDateConstraints)
        assertTrue(unbounded.appliesOn(monday))
        assertFalse(unbounded.appliesOn(LocalDate.of(2026, 6, 14)))

        val boundedAndExcluded = weeklyEntry(
            days = ScheduleEveryDay,
            startDate = monday,
            endDate = friday,
            exclusions = listOf(
                ScheduleDateRange(LocalDate.of(2026, 6, 16)),
                ScheduleDateRange(wednesday, LocalDate.of(2026, 6, 18)),
            ),
        )
        assertTrue(boundedAndExcluded.hasDateConstraints)
        assertFalse(boundedAndExcluded.appliesOn(monday.minusDays(1)))
        assertTrue(boundedAndExcluded.appliesOn(monday))
        assertFalse(boundedAndExcluded.appliesOn(LocalDate.of(2026, 6, 16)))
        assertFalse(boundedAndExcluded.appliesOn(wednesday))
        assertFalse(boundedAndExcluded.appliesOn(LocalDate.of(2026, 6, 18)))
        assertTrue(boundedAndExcluded.appliesOn(friday))
        assertFalse(boundedAndExcluded.appliesOn(friday.plusDays(1)))

        val singleActiveDay = weeklyEntry(
            days = ScheduleEveryDay,
            startDate = wednesday,
            endDate = wednesday,
        )
        assertFalse(singleActiveDay.appliesOn(wednesday.minusDays(1)))
        assertTrue(singleActiveDay.appliesOn(wednesday))
        assertFalse(singleActiveDay.appliesOn(wednesday.plusDays(1)))

        val disabled = boundedAndExcluded.copy(enabled = false)
        assertFalse(disabled.appliesOn(monday))

        val dated = ScheduleEntry(
            id = 2L,
            label = "Appointment",
            startTime = LocalTime.of(10, 0),
            endTime = LocalTime.of(11, 0),
            date = wednesday,
        )
        assertFalse(dated.hasDateConstraints)
        assertTrue(dated.appliesOn(wednesday))
        assertFalse(dated.appliesOn(monday))
    }

    @Test
    fun dateConstraintsFormattingSupportsLocalizedAndIsoCombinations() {
        val locale = Locale.US
        val start = LocalDate.of(2026, 1, 12)
        val end = LocalDate.of(2026, 5, 8)
        val singleExclusion = ScheduleDateRange(LocalDate.of(2026, 2, 16))
        val vacationExclusion = ScheduleDateRange(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 20))

        assertEquals("Feb 16, 2026", formatScheduleDateRange(singleExclusion, locale, useIsoDateTime = false))
        assertEquals("2026-02-16", formatScheduleDateRange(singleExclusion, locale, useIsoDateTime = true))
        assertEquals(
            "Mar 16, 2026 – Mar 20, 2026",
            formatScheduleDateRange(vacationExclusion, locale, useIsoDateTime = false),
        )
        assertEquals(
            "2026-03-16 – 2026-03-20",
            formatScheduleDateRange(vacationExclusion, locale, useIsoDateTime = true),
        )

        assertNull(weeklyEntry(days = ScheduleWeekdays).dateConstraintsLabel(locale))
        assertEquals(
            "From Jan 12, 2026",
            weeklyEntry(days = ScheduleWeekdays, startDate = start).dateConstraintsLabel(locale),
        )
        assertEquals(
            "Until 2026-05-08",
            weeklyEntry(days = ScheduleWeekdays, endDate = end).dateConstraintsLabel(locale, useIsoDateTime = true),
        )
        assertEquals(
            "On 2026-01-12",
            weeklyEntry(days = ScheduleWeekdays, startDate = start, endDate = start)
                .dateConstraintsLabel(locale, useIsoDateTime = true),
        )
        assertEquals(
            "Except Mar 16, 2026 – Mar 20, 2026",
            weeklyEntry(days = ScheduleWeekdays, exclusions = listOf(vacationExclusion))
                .dateConstraintsLabel(locale),
        )
        assertEquals(
            "2026-01-12 – 2026-05-08 · 2 exclusions",
            weeklyEntry(
                days = ScheduleWeekdays,
                startDate = start,
                endDate = end,
                exclusions = listOf(singleExclusion, vacationExclusion),
            ).dateConstraintsLabel(locale, useIsoDateTime = true),
        )
    }

    private fun weeklyEntry(
        days: Set<DayOfWeek>,
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        exclusions: List<ScheduleDateRange> = emptyList(),
    ): ScheduleEntry = ScheduleEntry(
        id = 1L,
        label = "Work",
        startTime = LocalTime.of(9, 0),
        endTime = LocalTime.of(17, 0),
        daysOfWeek = days,
        startDate = startDate,
        endDate = endDate,
        exclusions = exclusions,
    )
}
