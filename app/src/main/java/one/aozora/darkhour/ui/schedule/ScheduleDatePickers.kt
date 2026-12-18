package one.aozora.darkhour.ui.schedule

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private val DatePickerTitlePadding = PaddingValues(start = 24.dp, end = 12.dp, top = 16.dp)
private val DateRangeHeadlinePadding = PaddingValues(start = 24.dp, end = 12.dp, bottom = 12.dp)

internal fun LocalDate.toUtcEpochMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun Long.toUtcLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun ScheduleDatePickerDialog(
    title: String,
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.toUtcEpochMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = datePickerState.selectedDateMillis != null,
                onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        onConfirm(millis.toUtcLocalDate())
                    }
                },
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    ) {
        DatePicker(
            state = datePickerState,
            title = {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(DatePickerTitlePadding),
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleExclusionRangePickerDialog(
    initialRange: ScheduleDateRange?,
    initialDisplayDate: LocalDate,
    locale: Locale,
    useIsoDateTime: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ScheduleDateRange) -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialRange?.start?.toUtcEpochMillis(),
        initialSelectedEndDateMillis = initialRange?.end?.toUtcEpochMillis(),
        initialDisplayedMonthMillis = (initialRange?.start ?: initialDisplayDate).toUtcEpochMillis(),
    )
    val selectedStart = state.selectedStartDateMillis?.toUtcLocalDate()
    val selectedEnd = state.selectedEndDateMillis?.toUtcLocalDate()
    val headlineText = when {
        selectedStart == null -> "Tap a date, or start and end"
        (selectedEnd == null) || (selectedEnd == selectedStart) ->
            "${formatScheduleDate(selectedStart, locale, useIsoDateTime)} (single day)"
        else -> "${formatScheduleDate(selectedStart, locale, useIsoDateTime)} – " +
            formatScheduleDate(selectedEnd, locale, useIsoDateTime)
    }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = selectedStart != null,
                modifier = Modifier.testTag("schedule_exclusion_picker_confirm"),
                onClick = {
                    selectedStart?.let { start ->
                        onConfirm(scheduleDateRangeOf(start, selectedEnd ?: start))
                    }
                },
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            title = {
                Text(
                    "Exclude date or range",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(DatePickerTitlePadding),
                )
            },
            headline = {
                Text(
                    headlineText,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(DateRangeHeadlinePadding),
                )
            },
        )
    }
}
