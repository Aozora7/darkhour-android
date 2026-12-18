package one.aozora.darkhour.data.settings

import one.aozora.darkhour.ui.schedule.ScheduleDateRange
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.schedule.ScheduleWeekdays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class ScheduleSerializationTest {
    @Test
    fun legacyEightFieldWeeklyAndDatedEntriesDeserializeWithDefaultConstraints() {
        val weekly = "1|Work|09:00|17:00|1,2,3,4,5||34c759|true".deserializeScheduleEntry()
        assertEquals(
            ScheduleEntry(
                id = 1L,
                label = "Work",
                startTime = LocalTime.of(9, 0),
                endTime = LocalTime.of(17, 0),
                daysOfWeek = ScheduleWeekdays,
                color = 0x34c759L,
                enabled = true,
            ),
            weekly,
        )

        val dated = "2|Dentist|14:00|15:00||2026-06-18|ff6fae|false".deserializeScheduleEntry()
        assertEquals(
            ScheduleEntry(
                id = 2L,
                label = "Dentist",
                startTime = LocalTime.of(14, 0),
                endTime = LocalTime.of(15, 0),
                date = LocalDate.of(2026, 6, 18),
                color = 0xff6faeL,
                enabled = false,
            ),
            dated,
        )
    }

    @Test
    fun unboundedWeeklyEntrySerializesAsEightFields() {
        val entry = ScheduleEntry(
            id = 10L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
            color = 0x34c759L,
            enabled = true,
        )

        val serialized = entry.serialize()
        assertEquals(8, serialized.split("|").size)
        assertEquals(entry, serialized.deserializeScheduleEntry())
    }

    @Test
    fun weeklyEntryWithBoundsAndExclusionsRoundTripsAndNormalizes() {
        val entry = ScheduleEntry(
            id = 11L,
            label = "Shift | A",
            startTime = LocalTime.of(22, 0),
            endTime = LocalTime.of(6, 0),
            daysOfWeek = ScheduleWeekdays,
            color = 0x3fa9f5L,
            enabled = true,
            startDate = LocalDate.of(2026, 1, 5),
            endDate = LocalDate.of(2026, 12, 20),
            exclusions = listOf(
                ScheduleDateRange(LocalDate.of(2026, 7, 15), LocalDate.of(2026, 7, 20)),
                ScheduleDateRange(LocalDate.of(2026, 2, 16)),
                ScheduleDateRange(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 16)),
            ),
        )

        val serialized = entry.serialize()
        assertEquals(11, serialized.split("|").size)

        val deserialized = serialized.deserializeScheduleEntry()
        assertEquals(
            entry.copy(
                exclusions = listOf(
                    ScheduleDateRange(LocalDate.of(2026, 2, 16)),
                    ScheduleDateRange(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 20)),
                ),
            ),
            deserialized,
        )

        val exclusionsOnly = ScheduleEntry(
            id = 12L,
            label = "Gym",
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(8, 0),
            daysOfWeek = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
            exclusions = listOf(ScheduleDateRange(LocalDate.of(2026, 8, 4))),
        )
        assertEquals(exclusionsOnly, exclusionsOnly.serialize().deserializeScheduleEntry())

        val endOnly = ScheduleEntry(
            id = 13L,
            label = "Class",
            startTime = LocalTime.of(13, 0),
            endTime = LocalTime.of(14, 0),
            daysOfWeek = setOf(DayOfWeek.FRIDAY),
            endDate = LocalDate.of(2026, 5, 1),
        )
        assertEquals(endOnly, endOnly.serialize().deserializeScheduleEntry())
    }

    @Test
    fun malformedOrInvalidScheduleSerializationReturnsNullAndDatedStripsConstraints() {
        // Wrong field count
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|2026-01-01".deserializeScheduleEntry())
        // Inverted startDate/endDate
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|2026-05-10|2026-05-01|".deserializeScheduleEntry())
        // Inverted exclusion range
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|||2026-05-10..2026-05-01".deserializeScheduleEntry())
        // Malformed exclusion item
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|||2026-05-01,".deserializeScheduleEntry())
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|||2026-05-01..2026-05-02..2026-05-03".deserializeScheduleEntry())
        // Bad date
        assertNull("1|Work|09:00|17:00|1,2||34c759|true|not-a-date||".deserializeScheduleEntry())

        // Dated entry with trailing constraint fields strips them cleanly
        val datedWithExtras =
            "2|Dentist|14:00|15:00||2026-06-18|ff6fae|true|2026-06-01|2026-06-30|2026-06-18"
                .deserializeScheduleEntry()
        assertEquals(
            ScheduleEntry(
                id = 2L,
                label = "Dentist",
                startTime = LocalTime.of(14, 0),
                endTime = LocalTime.of(15, 0),
                date = LocalDate.of(2026, 6, 18),
                color = 0xff6faeL,
                enabled = true,
            ),
            datedWithExtras,
        )
    }
}
