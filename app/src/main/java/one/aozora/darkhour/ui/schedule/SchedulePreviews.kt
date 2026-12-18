package one.aozora.darkhour.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.theme.DarkHourTheme
import one.aozora.darkhour.ui.theme.LightDarkPreviews
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@LightDarkPreviews
@Composable
private fun ScheduleRowsPreview() {
    val weekly = ScheduleEntry(
        id = 1L,
        label = "Work",
        startTime = LocalTime.of(9, 0),
        endTime = LocalTime.of(17, 30),
        daysOfWeek = ScheduleWeekdays,
        color = 0xFF38BDF8L,
        enabled = true,
    )
    val constrained = ScheduleEntry(
        id = 2L,
        label = "University lecture",
        startTime = LocalTime.of(10, 0),
        endTime = LocalTime.of(12, 0),
        daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
        color = 0xFF20E0B8L,
        enabled = true,
        startDate = LocalDate.of(2026, 1, 12),
        endDate = LocalDate.of(2026, 5, 8),
        exclusions = listOf(
            ScheduleDateRange(LocalDate.of(2026, 2, 16)),
            ScheduleDateRange(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 20)),
        ),
    )
    val dated = ScheduleEntry(
        id = 3L,
        label = "Dentist appointment",
        startTime = LocalTime.of(14, 0),
        endTime = LocalTime.of(15, 0),
        date = LocalDate.of(2026, 6, 18),
        color = 0xFFF472B6L,
        enabled = false,
    )

    DarkHourTheme {
        Surface {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ScheduleRow(
                    entry = weekly,
                    locale = Locale.US,
                    use24HourTime = true,
                    onToggle = {},
                    onEdit = {},
                )
                ScheduleRow(
                    entry = constrained,
                    locale = Locale.US,
                    use24HourTime = true,
                    onToggle = {},
                    onEdit = {},
                )
                ScheduleRow(
                    entry = dated,
                    locale = Locale.US,
                    use24HourTime = true,
                    onToggle = {},
                    onEdit = {},
                )
                EmptySchedule()
            }
        }
    }
}

@LightDarkPreviews
@Composable
private fun ScheduleEntryFormPreview() {
    val entry = ScheduleEntry(
        id = 1L,
        label = "Work",
        startTime = LocalTime.of(9, 0),
        endTime = LocalTime.of(17, 0),
        daysOfWeek = ScheduleWeekdays,
        color = DEFAULT_SCHEDULE_COLOR,
        enabled = true,
        startDate = LocalDate.of(2026, 1, 12),
        endDate = LocalDate.of(2026, 12, 18),
        exclusions = listOf(
            ScheduleDateRange(LocalDate.of(2026, 4, 3)),
            ScheduleDateRange(LocalDate.of(2026, 7, 13), LocalDate.of(2026, 7, 19)),
        ),
    )

    DarkHourTheme {
        Surface {
            ScheduleEntryForm(
                entry = entry,
                useIsoDateTime = false,
                onDismiss = {},
                onDelete = {},
                onSave = {},
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}
