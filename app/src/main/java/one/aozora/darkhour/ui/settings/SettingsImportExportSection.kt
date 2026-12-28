package one.aozora.darkhour.ui.settings

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.BuildConfig
import one.aozora.darkhour.R
import one.aozora.darkhour.data.HealthConnectFileOperation
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.SleepExportPreparation
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.data.SleepFileDecoderRegistry
import one.aozora.darkhour.data.SleepFileFormatInfo
import one.aozora.darkhour.ui.HealthConnectState
import one.aozora.darkhour.ui.LocalActogramDisplay
import one.aozora.darkhour.ui.LocalAppSettings
import one.aozora.darkhour.ui.LocalScheduleState
import one.aozora.darkhour.ui.export.ImageExportDestination
import one.aozora.darkhour.ui.export.ImageExportRequest
import one.aozora.darkhour.ui.theme.DarkHourTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportExportSettingsSection(
    healthConnect: HealthConnectState,
    customDays: Int,
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImageExportDialog by remember { mutableStateOf(false) }
    var showSupportedFormats by remember { mutableStateOf(false) }
    val supportedFormats = remember { SleepFileDecoderRegistry().supportedFormats }
    val settings = LocalAppSettings.current.settings
    val displayOptions = LocalActogramDisplay.current.options
    val scheduleEntries = LocalScheduleState.current.entries
    val isDarkTheme = DarkHourTheme.colors.isDark
    val context = LocalContext.current
    var exportStartDate by remember { mutableStateOf(LocalDate.now().minusDays(29)) }
    var exportEndDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var imageStartDate by remember { mutableStateOf(LocalDate.now().minusDays(29)) }
    var imageEndDate by remember { mutableStateOf(LocalDate.now()) }
    var imageIncludeStats by remember { mutableStateOf(false) }
    var imageIncludeForecast by remember { mutableStateOf(settings.forecastDays > 0) }
    var imageIncludeSchedule by remember { mutableStateOf(displayOptions.showSchedule) }
    val providerAvailable = healthConnect.access.providerAvailable
    val operationIdle = healthConnect.fileOperation == HealthConnectFileOperation.IDLE

    LaunchedEffect(healthConnect.exportPreparation) {
        healthConnect.exportPreparation?.let { preparation ->
            exportStartDate = preparation.range.startDate
            exportEndDate = preparation.range.endDate
            selectedPackages = preparation.packages.mapTo(linkedSetOf()) { it.packageName }
        }
    }

    fun prepareExport(start: LocalDate, end: LocalDate) {
        exportStartDate = start
        exportEndDate = end
        selectedPackages = emptySet()
        healthConnect.onPrepareSleepExport(SleepExportRange(start, end, ZoneId.systemDefault()))
    }

    SettingsSection("Import & export") {
        SettingsControlGroup {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showSupportedFormats = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("supported_import_formats"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Formats")
                }
                OutlinedButton(
                    onClick = healthConnect.onImportSleepFiles,
                    enabled = healthConnect.fileWriteSupported && providerAvailable && operationIdle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_sleep_files"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Import")
                }
            }
            if (!healthConnect.fileWriteSupported) {
                SettingsSupportingText(
                    text = fileImportUnsupportedMessage(Build.VERSION.SDK_INT),
                    modifier = Modifier.testTag("sleep_file_import_unsupported"),
                )
            } else {
                fileImportPermissionNotice(
                    permissionsGranted = healthConnect.fileImportPermissionsGranted,
                    sdkInt = Build.VERSION.SDK_INT,
                    usesLegacyDirectImport = !healthConnect.fileDeletionSupported,
                )?.let { notice ->
                    SettingsSupportingText(
                        text = notice,
                        modifier = Modifier.testTag("sleep_file_import_permissions_required"),
                    )
                } ?: healthConnect.fileImportResult?.issues?.firstOrNull()?.let { issue ->
                    SettingsSupportingText(text = issue)
                }
            }
        }
        SettingsControlGroup {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        showExportDialog = true
                        val today = LocalDate.now(ZoneId.systemDefault())
                        val days = when (val range = healthConnect.dataRange) {
                            HealthDataRange.DefaultPeriod -> 30
                            is HealthDataRange.Custom -> range.days
                            HealthDataRange.EntireHistory -> null
                        }
                        prepareExport(
                            days?.let { today.minusDays(it.toLong() - 1) } ?: LocalDate.ofEpochDay(0),
                            today,
                        )
                    },
                    enabled = providerAvailable && operationIdle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_sleep_records"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Export")
                }
                OutlinedButton(
                    onClick = { showDeleteConfirmation = true },
                    enabled = healthConnect.fileDeletionSupported && providerAvailable && operationIdle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("delete_imported_records"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Delete imports")
                }
            }
            OutlinedButton(
                onClick = {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    val days = when (val range = healthConnect.dataRange) {
                        HealthDataRange.DefaultPeriod -> 30
                        is HealthDataRange.Custom -> range.days
                        HealthDataRange.EntireHistory -> null
                    }
                    imageStartDate = days?.let { today.minusDays(it.toLong() - 1) } ?: LocalDate.ofEpochDay(0)
                    imageEndDate = today
                    imageIncludeStats = false
                    imageIncludeForecast = settings.forecastDays > 0
                    imageIncludeSchedule = displayOptions.showSchedule
                    showImageExportDialog = true
                },
                enabled = providerAvailable && operationIdle,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_image"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Image")
            }
            if (healthConnect.fileWriteSupported) {
                SettingsSupportingText(
                    text = "Imported records in selected range: ${healthConnect.fileImportedRecordCount}",
                    modifier = Modifier.testTag("imported_sleep_record_count"),
                )
            }
            if (healthConnect.fileWriteSupported && !healthConnect.fileDeletionSupported) {
                SettingsSupportingText(
                    text = "Debug import mode: files are upserted directly without checking existing " +
                        "Health Connect records.",
                    modifier = Modifier.testTag("legacy_debug_sleep_import_note"),
                )
            }
        }
        FileOperationStatus(healthConnect)
    }

    if (showExportDialog) {
        SleepExportDialog(
            startDate = exportStartDate,
            endDate = exportEndDate,
            customDays = customDays,
            preparation = healthConnect.exportPreparation,
            isPreparing = healthConnect.fileOperation == HealthConnectFileOperation.PREPARING_EXPORT,
            selectedPackages = selectedPackages,
            onSelectedPackagesChange = { selectedPackages = it },
            onRangeChange = ::prepareExport,
            onDismiss = {
                showExportDialog = false
                healthConnect.onCancelSleepExport()
            },
            onExport = {
                showExportDialog = false
                healthConnect.onCreateSleepExportDocument(selectedPackages)
            },
        )
    }

    if (showImageExportDialog) {
        fun submitImageExport(destination: ImageExportDestination) {
            showImageExportDialog = false
            val appName = context.getString(R.string.app_name)
            val request = ImageExportRequest(
                range = SleepExportRange(
                    startDate = imageStartDate,
                    endDate = imageEndDate,
                    zoneId = ZoneId.systemDefault(),
                ),
                includeStats = imageIncludeStats,
                includeForecast = imageIncludeForecast,
                includeSchedule = imageIncludeSchedule,
                darkTheme = isDarkTheme,
                appVersionLabel = "$appName ${BuildConfig.VERSION_NAME}",
                use24HourTime = DateFormat.is24HourFormat(context),
                settings = settings,
                displayOptions = displayOptions,
                scheduleEntries = scheduleEntries,
            )
            healthConnect.onExportImage(request, destination)
        }

        ImageExportDialog(
            startDate = imageStartDate,
            endDate = imageEndDate,
            customDays = customDays,
            includeStats = imageIncludeStats,
            includeForecast = imageIncludeForecast,
            includeSchedule = imageIncludeSchedule,
            configuredForecastDays = settings.forecastDays,
            onRangeChange = { start, end ->
                imageStartDate = start
                imageEndDate = end
            },
            onIncludeStatsChange = { imageIncludeStats = it },
            onIncludeForecastChange = { imageIncludeForecast = it },
            onIncludeScheduleChange = { imageIncludeSchedule = it },
            onDismiss = { showImageExportDialog = false },
            onSave = { submitImageExport(ImageExportDestination.SAVE_FILE) },
            onShare = { submitImageExport(ImageExportDestination.SHARE) },
        )
    }

    if (showSupportedFormats) {
        SupportedImportFormatsDialog(
            formats = supportedFormats,
            onDismiss = { showSupportedFormats = false },
        )
    }

    if (showDeleteConfirmation && healthConnect.fileDeletionSupported) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete imported records?") },
            text = {
                Text(
                    "This permanently deletes every sleep record imported by this Dark Hour app " +
                        "from Health Connect. Records owned by other apps are not affected.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmation = false
                        healthConnect.onDeleteOwnedSleepRecords()
                    },
                    modifier = Modifier.testTag("confirm_delete_imported_records"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmation = false },
                    modifier = Modifier.testTag("cancel_delete_imported_records"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepExportDialog(
    startDate: LocalDate,
    endDate: LocalDate,
    customDays: Int,
    preparation: SleepExportPreparation?,
    isPreparing: Boolean,
    selectedPackages: Set<String>,
    onSelectedPackagesChange: (Set<String>) -> Unit,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
) {
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export sleep records") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportDateField("Start date", startDate, "export_start_date") { pickingStart = true }
                ExportDateField("End date", endDate, "export_end_date") { pickingStart = false }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val today = LocalDate.now(ZoneId.systemDefault())
                        onRangeChange(today.minusDays(29), today)
                    }) {
                        Text("30 days")
                    }
                    TextButton(onClick = {
                        val today = LocalDate.now(ZoneId.systemDefault())
                        onRangeChange(today.minusDays(customDays.coerceAtLeast(1).toLong() - 1), today)
                    }) {
                        Text("$customDays days")
                    }
                    TextButton(onClick = {
                        val today = LocalDate.now(ZoneId.systemDefault())
                        onRangeChange(LocalDate.ofEpochDay(0), today)
                    }) {
                        Text("All available")
                    }
                }
                when {
                    isPreparing -> FileOperationProgress("Finding source packages…")
                    preparation == null -> Text("Choose a date range to find records.")
                    preparation.packages.isEmpty() -> Text("No sleep records in this date range.")
                    preparation.packages.size == 1 -> {
                        val source = preparation.packages.single()
                        Text("${source.displayName} (${source.packageName}) · ${source.recordCount}")
                    }
                    else -> preparation.packages.forEach { source ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectedPackagesChange(
                                        if (source.packageName in selectedPackages) {
                                            selectedPackages - source.packageName
                                        } else {
                                            selectedPackages + source.packageName
                                        },
                                    )
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            Checkbox(
                                checked = source.packageName in selectedPackages,
                                onCheckedChange = null,
                            )
                            Column {
                                Text(source.displayName)
                                Text(
                                    "${source.packageName} · ${source.recordCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onExport,
                enabled = !isPreparing && preparation != null && selectedPackages.isNotEmpty(),
                modifier = Modifier.testTag("confirm_sleep_export"),
            ) { Text("Create file") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    pickingStart?.let { isStart ->
        val selected = if (isStart) startDate else endDate
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = null },
            confirmButton = {
                TextButton(onClick = {
                    val date = pickerState.selectedDateMillis?.let { millis ->
                        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    if (date != null) {
                        if (isStart && !date.isAfter(endDate)) onRangeChange(date, endDate)
                        if (!isStart && !date.isBefore(startDate)) onRangeChange(startDate, date)
                    }
                    pickingStart = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingStart = null }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun ExportDateField(
    label: String,
    date: LocalDate,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedTextField(
        value = date.toString(),
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick),
    )
}

@Composable
private fun FileOperationProgress(label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator()
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SupportedImportFormatsDialog(
    formats: List<SleepFileFormatInfo>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supported import formats") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                formats.forEach { format ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.testTag("supported_import_format_${format.key}"),
                    ) {
                        Text(
                            "${format.name} (${format.fileExtensions.joinToString { ".$it" }})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            format.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_supported_import_formats"),
            ) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun FileOperationStatus(healthConnect: HealthConnectState) {
    fileOperationProgressLabel(
        operation = healthConnect.fileOperation,
        fileWriteSupported = healthConnect.fileWriteSupported,
    )?.let { label -> FileOperationProgress(label) }
    healthConnect.fileOperationMessage?.let { message ->
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("sleep_file_operation_message"),
        )
    }
    healthConnect.fileOperationError?.let { error ->
        Text(
            error,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("sleep_file_operation_error"),
        )
    }
}

internal fun fileOperationProgressLabel(
    operation: HealthConnectFileOperation,
    fileWriteSupported: Boolean,
): String? = when (operation) {
    HealthConnectFileOperation.PREPARING_EXPORT -> "Preparing sleep export…"
    HealthConnectFileOperation.EXPORTING -> "Exporting sleep records…"
    HealthConnectFileOperation.EXPORTING_IMAGE -> "Exporting image…"
    HealthConnectFileOperation.IMPORTING -> if (fileWriteSupported) "Importing sleep files…" else null
    HealthConnectFileOperation.DELETING -> if (fileWriteSupported) "Deleting imported records…" else null
    HealthConnectFileOperation.IDLE -> null
}

internal fun fileImportPermissionNotice(
    permissionsGranted: Boolean?,
    sdkInt: Int,
    usesLegacyDirectImport: Boolean,
): String? {
    if (permissionsGranted != false) return null
    if (usesLegacyDirectImport) {
        return "Import requires sleep write access. Permission will be requested before import."
    }
    val access = if (sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        "sleep read, past-data, and sleep write access"
    } else {
        "sleep read and sleep write access"
    }
    return "Import requires $access. Permissions will be requested before import."
}

internal fun fileImportUnsupportedMessage(sdkInt: Int): String =
    if (sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        "Import requires past data access missing in the current Health Connect provider. " +
            "Updating the Health Connect app may enable it."
    } else {
        "Import requires past data access missing in the current Health Connect provider. " +
            "A Google Play system update may enable it."
    }
