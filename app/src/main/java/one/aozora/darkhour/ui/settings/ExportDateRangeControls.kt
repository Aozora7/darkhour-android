package one.aozora.darkhour.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
internal fun ExportDateRangeFields(
    startDate: LocalDate,
    endDate: LocalDate,
    customDays: Int,
    startDateTestTag: String,
    endDateTestTag: String,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    preset30dTestTag: String? = null,
    presetCustomTestTag: String? = null,
    presetAllTestTag: String? = null,
) {
    ExportDateField(
        label = "Start date",
        value = if (startDate == LocalDate.ofEpochDay(0)) "All available" else startDate.toString(),
        testTag = startDateTestTag,
        onClick = onPickStartDate,
    )
    ExportDateField(
        label = "End date",
        value = endDate.toString(),
        testTag = endDateTestTag,
        onClick = onPickEndDate,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
            onClick = {
                val today = LocalDate.now(ZoneId.systemDefault())
                onRangeChange(today.minusDays(29), today)
            },
            modifier = preset30dTestTag?.let { Modifier.testTag(it) } ?: Modifier,
        ) {
            Text("30 days")
        }
        TextButton(
            onClick = {
                val today = LocalDate.now(ZoneId.systemDefault())
                onRangeChange(today.minusDays(customDays.coerceAtLeast(1).toLong() - 1), today)
            },
            modifier = presetCustomTestTag?.let { Modifier.testTag(it) } ?: Modifier,
        ) {
            Text("$customDays days")
        }
        TextButton(
            onClick = {
                val today = LocalDate.now(ZoneId.systemDefault())
                onRangeChange(LocalDate.ofEpochDay(0), today)
            },
            modifier = presetAllTestTag?.let { Modifier.testTag(it) } ?: Modifier,
        ) {
            Text("All available")
        }
    }
}

@Composable
internal fun ExportRangeDatePickerDialog(
    pickingStart: Boolean,
    startDate: LocalDate,
    endDate: LocalDate,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val selected = if (pickingStart) {
        if (startDate == LocalDate.ofEpochDay(0)) endDate.minusDays(29) else startDate
    } else {
        endDate
    }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val date = pickerState.selectedDateMillis?.let { millis ->
                        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    if (date != null) {
                        if (pickingStart && !date.isAfter(endDate)) onRangeChange(date, endDate)
                        if (!pickingStart && !date.isBefore(startDate)) onRangeChange(startDate, date)
                    }
                    onDismiss()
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
        DatePicker(state = pickerState)
    }
}

@Composable
private fun ExportDateField(
    label: String,
    value: String,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        enabled = false,
        label = { Text(label) },
        colors = OutlinedTextFieldDefaults.colors(
            disabledTextColor = MaterialTheme.colorScheme.onSurface,
            disabledBorderColor = MaterialTheme.colorScheme.outline,
            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick),
    )
}
