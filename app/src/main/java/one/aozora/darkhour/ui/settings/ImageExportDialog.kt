package one.aozora.darkhour.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.export.DEFAULT_EXPORT_FORECAST_DAYS
import one.aozora.darkhour.ui.export.ImageExportLayoutDefaults
import one.aozora.darkhour.ui.export.ImageExportPreviewPane
import one.aozora.darkhour.ui.export.ImageExportRequest
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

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
    availableHistoryDays: Int,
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
    onSave: (effectiveRowHeightDp: Float) -> Unit,
    onShare: (effectiveRowHeightDp: Float) -> Unit,
) {
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    var maxSelectableRowHeightDp by remember { mutableStateOf(MAX_IMAGE_EXPORT_ROW_HEIGHT_DP) }
    var showLimitExplanation by remember { mutableStateOf(false) }
    val effectiveForecastDays = configuredForecastDays.takeIf { it > 0 } ?: DEFAULT_EXPORT_FORECAST_DAYS
    val clampedRowHeightDp = rowHeightDp.coerceIn(
        MIN_IMAGE_EXPORT_ROW_HEIGHT_DP,
        maxSelectableRowHeightDp.coerceAtLeast(MIN_IMAGE_EXPORT_ROW_HEIGHT_DP),
    )
    val effectivePreviewRequest = previewRequest.copy(rowHeightDp = clampedRowHeightDp)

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
                    onShare = { onShare(clampedRowHeightDp) },
                    onSave = { onSave(clampedRowHeightDp) },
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
                                availableHistoryDays = availableHistoryDays,
                                request = effectivePreviewRequest,
                                onSummaryChange = { summary ->
                                    maxSelectableRowHeightDp = summary.maxSelectableRowHeightDp
                                },
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight(),
                            )
                            ImageExportControlsPanel(
                                startDate = startDate,
                                endDate = endDate,
                                customDays = customDays,
                                rowHeightDp = clampedRowHeightDp,
                                maxSelectableRowHeightDp = maxSelectableRowHeightDp,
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
                                onShowLimitInfo = { showLimitExplanation = true },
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
                                availableHistoryDays = availableHistoryDays,
                                request = effectivePreviewRequest,
                                onSummaryChange = { summary ->
                                    maxSelectableRowHeightDp = summary.maxSelectableRowHeightDp
                                },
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
                                rowHeightDp = clampedRowHeightDp,
                                maxSelectableRowHeightDp = maxSelectableRowHeightDp,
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
                                onShowLimitInfo = { showLimitExplanation = true },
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

    if (showLimitExplanation) {
        val maxDp = maxSelectableRowHeightDp.roundToInt()
        AlertDialog(
            onDismissRequest = { showLimitExplanation = false },
            title = { Text("Row height limit") },
            text = {
                Text(
                    "For this date range, row height is capped at $maxDp dp so the exported PNG " +
                        "stays within the %,d px height limit supported by most gallery and messaging apps. "
                            .format(ImageExportLayoutDefaults.MaxTotalHeightPx) +
                        "Select a shorter range or turn off Stats to allow taller rows.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showLimitExplanation = false },
                    modifier = Modifier.testTag("close_row_height_limit_dialog"),
                ) {
                    Text("OK")
                }
            },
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
    maxSelectableRowHeightDp: Float,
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
    onShowLimitInfo: () -> Unit,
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
        val today = LocalDate.now(ZoneId.systemDefault())
        val selectedPreset = resolveMatchingImageExportPreset(
            startDate = startDate,
            endDate = endDate,
            today = today,
            customDays = customDays,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactPresetButton(
                label = "30 days",
                selected = selectedPreset == ImageExportRangePreset.DAYS_30,
                testTag = "image_export_preset_30d",
                onClick = {
                    val now = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(ImageExportRangePreset.DAYS_30.resolveStartDate(now, customDays), now)
                },
            )
            if (customDays !in setOf(30, 180, 365)) {
                CompactPresetButton(
                    label = "$customDays days",
                    selected = selectedPreset == ImageExportRangePreset.CUSTOM_APP_RANGE,
                    testTag = "image_export_preset_custom",
                    onClick = {
                        val now = LocalDate.now(ZoneId.systemDefault())
                        onRangeChange(
                            ImageExportRangePreset.CUSTOM_APP_RANGE.resolveStartDate(now, customDays),
                            now,
                        )
                    },
                )
            }
            CompactPresetButton(
                label = "180 days",
                selected = selectedPreset == ImageExportRangePreset.DAYS_180,
                testTag = "image_export_preset_180d",
                onClick = {
                    val now = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(ImageExportRangePreset.DAYS_180.resolveStartDate(now, customDays), now)
                },
            )
            CompactPresetButton(
                label = "1 year",
                selected = selectedPreset == ImageExportRangePreset.ONE_YEAR,
                testTag = "image_export_preset_1y",
                onClick = {
                    val now = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(ImageExportRangePreset.ONE_YEAR.resolveStartDate(now, customDays), now)
                },
            )
            CompactPresetButton(
                label = "All available",
                selected = selectedPreset == ImageExportRangePreset.ALL_AVAILABLE,
                testTag = "image_export_preset_all",
                onClick = {
                    val now = LocalDate.now(ZoneId.systemDefault())
                    onRangeChange(ImageExportRangePreset.ALL_AVAILABLE.resolveStartDate(now, customDays), now)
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

        // Vertical scale (dedicated export row height, capped to fit image height limit)
        CappedRowHeightSlider(
            valueDp = rowHeightDp,
            maxSelectableDp = maxSelectableRowHeightDp,
            onValueChange = onRowHeightChange,
            onValueChangeFinished = onRowHeightChangeFinished,
            onShowLimitInfo = onShowLimitInfo,
        )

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CappedRowHeightSlider(
    valueDp: Float,
    maxSelectableDp: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onShowLimitInfo: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val safeMaxDp = maxSelectableDp.coerceIn(
        MIN_IMAGE_EXPORT_ROW_HEIGHT_DP,
        MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
    )
    val isCapped = safeMaxDp < MAX_IMAGE_EXPORT_ROW_HEIGHT_DP - 0.5f
    var showCapNotice by remember { mutableStateOf(false) }
    var capNoticeCounter by remember { mutableIntStateOf(0) }
    var hitCapInCurrentDrag by remember { mutableStateOf(false) }

    LaunchedEffect(capNoticeCounter) {
        if (capNoticeCounter > 0) {
            showCapNotice = true
            delay(2600.milliseconds)
            showCapNotice = false
        }
    }
    LaunchedEffect(isCapped) {
        if (!isCapped) showCapNotice = false
    }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveAvailableColor = MaterialTheme.colorScheme.secondaryContainer
    val blockedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val blockedHatchColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val capMarkerColor = MaterialTheme.colorScheme.outline

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Row height",
                    style = MaterialTheme.typography.labelLarge,
                )
                if (isCapped) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        ),
                        modifier = Modifier
                            .testTag("image_export_row_height_max_badge")
                            .clickable(role = Role.Button, onClick = onShowLimitInfo),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Max ${safeMaxDp.roundToInt()} dp",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "Row height limit details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
            Text(
                text = "${valueDp.roundToInt()} dp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        AnimatedVisibility(
            visible = showCapNotice && isCapped,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .testTag("image_export_row_height_limit_notice")
                    .clickable(role = Role.Button, onClick = onShowLimitInfo),
            ) {
                Text(
                    text = "Capped at ${safeMaxDp.roundToInt()} dp to stay under %,d px height. Tap for details."
                        .format(ImageExportLayoutDefaults.MaxTotalHeightPx),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        val rangeSpan = (MAX_IMAGE_EXPORT_ROW_HEIGHT_DP - MIN_IMAGE_EXPORT_ROW_HEIGHT_DP)
            .coerceAtLeast(1f)
        val maxFraction = ((safeMaxDp - MIN_IMAGE_EXPORT_ROW_HEIGHT_DP) / rangeSpan)
            .coerceIn(0f, 1f)
        val clampedValue = valueDp.coerceIn(MIN_IMAGE_EXPORT_ROW_HEIGHT_DP, safeMaxDp)
        val sliderState = remember {
            SliderState(
                value = clampedValue,
                trackRange = MIN_IMAGE_EXPORT_ROW_HEIGHT_DP..MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
            )
        }
        LaunchedEffect(clampedValue) {
            if (sliderState.value != clampedValue) {
                sliderState.value = clampedValue
            }
        }

        Slider(
            state = sliderState,
            onValueChange = { raw ->
                val snapped = raw.roundToInt().toFloat()
                if (isCapped && raw > safeMaxDp + 0.25f) {
                    if (!hitCapInCurrentDrag) {
                        hitCapInCurrentDrag = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        capNoticeCounter += 1
                    }
                    sliderState.value = safeMaxDp
                    onValueChange(safeMaxDp)
                } else {
                    hitCapInCurrentDrag = false
                    val next = snapped.coerceIn(MIN_IMAGE_EXPORT_ROW_HEIGHT_DP, safeMaxDp)
                    sliderState.value = next
                    onValueChange(next)
                }
            },
            onValueChangeFinished = {
                hitCapInCurrentDrag = false
                onValueChangeFinished()
            },
            track = { state ->
                val valueFraction = (
                    (state.value - MIN_IMAGE_EXPORT_ROW_HEIGHT_DP) / rangeSpan
                    ).coerceIn(0f, maxFraction)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp),
                    ) {
                        val trackHeight = 6.dp.toPx()
                        val trackTop = (size.height - trackHeight) / 2f
                        val radius = CornerRadius(trackHeight / 2f)
                        val valueX = size.width * valueFraction
                        val capX = size.width * maxFraction

                        // Full background track: grayed-out blocked region beyond cap
                        drawRoundRect(
                            color = if (isCapped) blockedTrackColor else inactiveAvailableColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(size.width, trackHeight),
                            cornerRadius = radius,
                        )
                        // Subtle diagonal ticks in the unavailable upper segment
                        if (isCapped && size.width - capX > 6.dp.toPx()) {
                            val step = 6.dp.toPx()
                            var hx = capX + step / 2f
                            while (hx < size.width - 2.dp.toPx()) {
                                drawLine(
                                    color = blockedHatchColor,
                                    start = Offset(hx, trackTop + trackHeight - 1f),
                                    end = Offset((hx + 3.dp.toPx()).coerceAtMost(size.width), trackTop + 1f),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                hx += step
                            }
                        }
                        // Available inactive track up to cap
                        if (capX > 0f) {
                            drawRoundRect(
                                color = inactiveAvailableColor,
                                topLeft = Offset(0f, trackTop),
                                size = Size(capX, trackHeight),
                                cornerRadius = radius,
                            )
                        }
                        // Active track up to thumb
                        if (valueX > 0f) {
                            drawRoundRect(
                                color = activeColor,
                                topLeft = Offset(0f, trackTop),
                                size = Size(valueX, trackHeight),
                                cornerRadius = radius,
                            )
                        }
                        // Crisp limit stop marker at capX
                        if (isCapped) {
                            drawLine(
                                color = capMarkerColor,
                                start = Offset(capX, trackTop - 3.dp.toPx()),
                                end = Offset(capX, trackTop + trackHeight + 3.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            },
            modifier = Modifier.testTag("image_export_row_height_slider"),
        )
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
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            },
        ),
        modifier = Modifier
            .height(32.dp)
            .testTag(testTag)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}
