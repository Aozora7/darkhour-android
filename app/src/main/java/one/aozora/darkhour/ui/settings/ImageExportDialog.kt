package one.aozora.darkhour.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.export.DEFAULT_EXPORT_FORECAST_DAYS
import one.aozora.darkhour.ui.export.ImageExportPreviewPane
import one.aozora.darkhour.ui.export.ImageExportRequest
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
internal fun ImageExportDialog(
    startDate: LocalDate,
    endDate: LocalDate,
    customDays: Int,
    rowHeightDp: Float,
    width: ImageExportWidth,
    includeStats: Boolean,
    includeForecast: Boolean,
    includeSchedule: Boolean,
    doublePlot: Boolean,
    configuredForecastDays: Int,
    loadedRecords: List<SleepRecord>,
    allLoadedRecords: List<SleepRecord>?,
    previewRequest: ImageExportRequest,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onRowHeightChange: (Float) -> Unit,
    onRowHeightChangeFinished: () -> Unit,
    onWidthChange: (ImageExportWidth) -> Unit,
    onIncludeStatsChange: (Boolean) -> Unit,
    onIncludeForecastChange: (Boolean) -> Unit,
    onIncludeScheduleChange: (Boolean) -> Unit,
    onDoublePlotChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    val effectiveForecastDays = configuredForecastDays.takeIf { it > 0 } ?: DEFAULT_EXPORT_FORECAST_DAYS

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("image_export_fullscreen_dialog"),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                ImageExportTopBar(
                    onDismiss = onDismiss,
                    onShare = onShare,
                    onSave = onSave,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    val wide = maxWidth >= 600.dp
                    if (wide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            ImageExportPreviewPane(
                                loadedRecords = loadedRecords,
                                allLoadedRecords = allLoadedRecords,
                                request = previewRequest,
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight(),
                            )
                            ImageExportControlsPanel(
                                startDate = startDate,
                                endDate = endDate,
                                customDays = customDays,
                                rowHeightDp = rowHeightDp,
                                width = width,
                                includeStats = includeStats,
                                includeForecast = includeForecast,
                                includeSchedule = includeSchedule,
                                doublePlot = doublePlot,
                                effectiveForecastDays = effectiveForecastDays,
                                onPickStartDate = { pickingStart = true },
                                onPickEndDate = { pickingStart = false },
                                onRangeChange = onRangeChange,
                                onRowHeightChange = onRowHeightChange,
                                onRowHeightChangeFinished = onRowHeightChangeFinished,
                                onWidthChange = onWidthChange,
                                onIncludeStatsChange = onIncludeStatsChange,
                                onIncludeForecastChange = onIncludeForecastChange,
                                onIncludeScheduleChange = onIncludeScheduleChange,
                                onDoublePlotChange = onDoublePlotChange,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ImageExportPreviewPane(
                                loadedRecords = loadedRecords,
                                allLoadedRecords = allLoadedRecords,
                                request = previewRequest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .heightIn(min = 180.dp),
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                            ImageExportControlsPanel(
                                startDate = startDate,
                                endDate = endDate,
                                customDays = customDays,
                                rowHeightDp = rowHeightDp,
                                width = width,
                                includeStats = includeStats,
                                includeForecast = includeForecast,
                                includeSchedule = includeSchedule,
                                doublePlot = doublePlot,
                                effectiveForecastDays = effectiveForecastDays,
                                onPickStartDate = { pickingStart = true },
                                onPickEndDate = { pickingStart = false },
                                onRangeChange = onRangeChange,
                                onRowHeightChange = onRowHeightChange,
                                onRowHeightChangeFinished = onRowHeightChangeFinished,
                                onWidthChange = onWidthChange,
                                onIncludeStatsChange = onIncludeStatsChange,
                                onIncludeForecastChange = onIncludeForecastChange,
                                onIncludeScheduleChange = onIncludeScheduleChange,
                                onDoublePlotChange = onDoublePlotChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }
    }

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
private fun ImageExportTopBar(
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("cancel_image_export"),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Close",
            )
        }
        Text(
            text = "Export image",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onShare,
            modifier = Modifier.testTag("share_image_export"),
        ) {
            Text("Share")
        }
        Button(
            onClick = onSave,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier
                .padding(end = 4.dp)
                .testTag("save_image_export"),
        ) {
            Text("Save")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageExportControlsPanel(
    startDate: LocalDate,
    endDate: LocalDate,
    customDays: Int,
    rowHeightDp: Float,
    width: ImageExportWidth,
    includeStats: Boolean,
    includeForecast: Boolean,
    includeSchedule: Boolean,
    doublePlot: Boolean,
    effectiveForecastDays: Int,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onRowHeightChange: (Float) -> Unit,
    onRowHeightChangeFinished: () -> Unit,
    onWidthChange: (ImageExportWidth) -> Unit,
    onIncludeStatsChange: (Boolean) -> Unit,
    onIncludeForecastChange: (Boolean) -> Unit,
    onIncludeScheduleChange: (Boolean) -> Unit,
    onDoublePlotChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Dense side-by-side date fields
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactDateField(
                label = "Start",
                value = if (startDate == LocalDate.ofEpochDay(0)) "All available" else startDate.toString(),
                testTag = "image_export_start_date",
                onClick = onPickStartDate,
                modifier = Modifier.weight(1f),
            )
            CompactDateField(
                label = "End",
                value = endDate.toString(),
                testTag = "image_export_end_date",
                onClick = onPickEndDate,
                modifier = Modifier.weight(1f),
            )
        }

        // Quick date range presets
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CompactPresetButton(
                label = "30 days",
                testTag = "image_export_preset_30d",
                onClick = {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(today.minusDays(29), today)
                },
            )
            if (customDays !in setOf(30, 180, 365)) {
                CompactPresetButton(
                    label = "$customDays days",
                    testTag = "image_export_preset_custom",
                    onClick = {
                        val today = LocalDate.now(ZoneId.systemDefault())
                        onRangeChange(today.minusDays(customDays.coerceAtLeast(1).toLong() - 1), today)
                    },
                )
            }
            CompactPresetButton(
                label = "180 days",
                testTag = "image_export_preset_180d",
                onClick = {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(today.minusDays(179), today)
                },
            )
            CompactPresetButton(
                label = "1 year",
                testTag = "image_export_preset_1y",
                onClick = {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(today.minusYears(1).plusDays(1), today)
                },
            )
            CompactPresetButton(
                label = "All available",
                testTag = "image_export_preset_all",
                onClick = {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(LocalDate.ofEpochDay(0), today)
                },
            )
        }

        // Horizontal scale (export width preset)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Width",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "${(width.widthDp * 2f).roundToInt()} px",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ImageExportWidth.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = width == option,
                        onClick = { onWidthChange(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, ImageExportWidth.entries.size),
                        modifier = Modifier.testTag("image_export_width_${option.name.lowercase()}"),
                    ) {
                        Text(option.label)
                    }
                }
            }
        }

        // Vertical scale (dedicated export row height)
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Row height",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "${rowHeightDp.roundToInt()} dp",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = rowHeightDp.coerceIn(
                    MIN_IMAGE_EXPORT_ROW_HEIGHT_DP,
                    MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
                ),
                onValueChange = { onRowHeightChange(it.roundToInt().toFloat()) },
                onValueChangeFinished = onRowHeightChangeFinished,
                valueRange = MIN_IMAGE_EXPORT_ROW_HEIGHT_DP..MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
                modifier = Modifier.testTag("image_export_row_height_slider"),
            )
        }

        // Dense option chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = includeStats,
                onClick = { onIncludeStatsChange(!includeStats) },
                label = { Text("Stats") },
                modifier = Modifier.testTag("image_export_include_stats"),
            )
            FilterChip(
                selected = includeForecast,
                onClick = { onIncludeForecastChange(!includeForecast) },
                label = { Text("Forecast (${effectiveForecastDays}d)") },
                modifier = Modifier.testTag("image_export_include_forecast"),
            )
            FilterChip(
                selected = includeSchedule,
                onClick = { onIncludeScheduleChange(!includeSchedule) },
                label = { Text("Schedule") },
                modifier = Modifier.testTag("image_export_include_schedule"),
            )
            FilterChip(
                selected = doublePlot,
                onClick = { onDoublePlotChange(!doublePlot) },
                label = { Text("Double plot") },
                modifier = Modifier.testTag("image_export_double_plot"),
            )
        }
    }
}

@Composable
private fun CompactDateField(
    label: String,
    value: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        enabled = false,
        singleLine = true,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(
            disabledTextColor = MaterialTheme.colorScheme.onSurface,
            disabledBorderColor = MaterialTheme.colorScheme.outline,
            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = modifier
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun CompactPresetButton(
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier
            .height(34.dp)
            .testTag(testTag),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
