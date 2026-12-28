package one.aozora.darkhour.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.export.DEFAULT_EXPORT_FORECAST_DAYS
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageExportDialog(
    startDate: LocalDate,
    endDate: LocalDate,
    customDays: Int,
    includeStats: Boolean,
    includeForecast: Boolean,
    includeSchedule: Boolean,
    configuredForecastDays: Int,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onIncludeStatsChange: (Boolean) -> Unit,
    onIncludeForecastChange: (Boolean) -> Unit,
    onIncludeScheduleChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    val effectiveForecastDays = configuredForecastDays.takeIf { it > 0 } ?: DEFAULT_EXPORT_FORECAST_DAYS
    val forecastLabel = if (effectiveForecastDays == 1) {
        "Include forecast (1 day)"
    } else {
        "Include forecast ($effectiveForecastDays days)"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export image") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ImageExportDateField(
                    label = "Start date",
                    value = if (startDate == LocalDate.ofEpochDay(0)) "All available" else startDate.toString(),
                    testTag = "image_export_start_date",
                    onClick = { pickingStart = true },
                )
                ImageExportDateField(
                    label = "End date",
                    value = endDate.toString(),
                    testTag = "image_export_end_date",
                    onClick = { pickingStart = false },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            val today = LocalDate.now(ZoneId.systemDefault())
                            onRangeChange(today.minusDays(29), today)
                        },
                        modifier = Modifier.testTag("image_export_preset_30d"),
                    ) {
                        Text("30 days")
                    }
                    TextButton(
                        onClick = {
                            val today = LocalDate.now(ZoneId.systemDefault())
                            onRangeChange(today.minusDays(customDays.coerceAtLeast(1).toLong() - 1), today)
                        },
                        modifier = Modifier.testTag("image_export_preset_custom"),
                    ) {
                        Text("$customDays days")
                    }
                    TextButton(
                        onClick = {
                            val today = LocalDate.now(ZoneId.systemDefault())
                            onRangeChange(LocalDate.ofEpochDay(0), today)
                        },
                        modifier = Modifier.testTag("image_export_preset_all"),
                    ) {
                        Text("All available")
                    }
                }
                ImageExportCheckboxRow(
                    label = "Include stats",
                    checked = includeStats,
                    testTag = "image_export_include_stats",
                    onCheckedChange = onIncludeStatsChange,
                )
                ImageExportCheckboxRow(
                    label = forecastLabel,
                    checked = includeForecast,
                    testTag = "image_export_include_forecast",
                    onCheckedChange = onIncludeForecastChange,
                )
                ImageExportCheckboxRow(
                    label = "Include schedule",
                    checked = includeSchedule,
                    testTag = "image_export_include_schedule",
                    onCheckedChange = onIncludeScheduleChange,
                )
                Text(
                    text = "Uses your current theme and actogram display options.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("share_image_export"),
                ) {
                    Text("Share")
                }
                TextButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("save_image_export"),
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_image_export"),
            ) {
                Text("Cancel")
            }
        },
    )

    pickingStart?.let { isStart ->
        val selected = if (isStart) {
            if (startDate == LocalDate.ofEpochDay(0)) endDate.minusDays(29) else startDate
        } else {
            endDate
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val date = pickerState.selectedDateMillis?.let { millis ->
                            Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        if (date != null) {
                            if (isStart && !date.isAfter(endDate)) onRangeChange(date, endDate)
                            if (!isStart && !date.isBefore(startDate)) onRangeChange(startDate, date)
                        }
                        pickingStart = null
                    },
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = null }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun ImageExportDateField(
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

@Composable
private fun ImageExportCheckboxRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
