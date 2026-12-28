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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import java.time.LocalDate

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
                ExportDateRangeFields(
                    startDate = startDate,
                    endDate = endDate,
                    customDays = customDays,
                    startDateTestTag = "image_export_start_date",
                    endDateTestTag = "image_export_end_date",
                    preset30dTestTag = "image_export_preset_30d",
                    presetCustomTestTag = "image_export_preset_custom",
                    presetAllTestTag = "image_export_preset_all",
                    onPickStartDate = { pickingStart = true },
                    onPickEndDate = { pickingStart = false },
                    onRangeChange = onRangeChange,
                )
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
        ExportRangeDatePickerDialog(
            pickingStart = isStart,
            startDate = startDate,
            endDate = endDate,
            onRangeChange = onRangeChange,
            onDismiss = { pickingStart = null },
        )
    }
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
