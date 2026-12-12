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
        daysOfWeek = setOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        ),
        color = 0xFF38BDF8L,
        enabled = true,
    )
    val dated = ScheduleEntry(
        id = 2L,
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
