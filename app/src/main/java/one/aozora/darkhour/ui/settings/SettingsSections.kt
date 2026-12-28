package one.aozora.darkhour.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.R
import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.data.HealthConnectAccess
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.ui.HealthConnectState
import kotlin.math.roundToInt

@Composable
internal fun AnalysisSettingsSection(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    var pendingForecastDays by remember(settings.forecastDays) {
        mutableFloatStateOf(settings.forecastDays.toFloat())
    }
    val displayedForecastDays = pendingForecastDays.roundToInt()

    val selectedAlgorithmId = CircadianAlgorithmRegistry.algorithm(settings.circadianAlgorithmId).id

    SettingsSection("Analysis") {
        SettingsControlGroup {
            Text("Circadian model", style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(
                    CircadianAlgorithmRegistry.CSF_ID to "Classic",
                    CircadianAlgorithmRegistry.CIRCULAR_SSM_ID to "Experimental",
                )
                options.forEachIndexed { index, (algorithmId, label) ->
                    SegmentedButton(
                        selected = selectedAlgorithmId == algorithmId,
                        onClick = {
                            if (selectedAlgorithmId != algorithmId) {
                                onSettingsChange(settings.copy(circadianAlgorithmId = algorithmId))
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                        modifier = Modifier.testTag("circadian_algorithm_$algorithmId"),
                    ) {
                        Text(label)
                    }
                }
            }
            SettingsSupportingText(
                if (selectedAlgorithmId == CircadianAlgorithmRegistry.CIRCULAR_SSM_ID) {
                    "New experimental model for shifting schedules and irregular sleep."
                } else {
                    "Original circadian estimation model."
                },
            )
        }
        SettingsSwitch("Include naps", settings.includeNaps) {
            onSettingsChange(settings.copy(includeNaps = it))
        }
        Text("Forecast: $displayedForecastDays days", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = pendingForecastDays,
            onValueChange = { pendingForecastDays = it.roundToInt().toFloat() },
            onValueChangeFinished = {
                val updatedDays = pendingForecastDays.roundToInt()
                if (updatedDays != settings.forecastDays) {
                    onSettingsChange(settings.copy(forecastDays = updatedDays))
                }
            },
            valueRange = 0f..MAX_FORECAST_DAYS.toFloat(),
        )
    }
}

@Composable
internal fun AppearanceSettingsSection(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    var showDayHighlightSheet by remember { mutableStateOf(false) }

    SettingsSection("Appearance") {
        SettingsControlGroup {
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onSettingsChange(settings.copy(themeMode = mode)) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}"),
                    ) {
                        Text(
                            when (mode) {
                                ThemeMode.SYSTEM -> "System"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.DARK -> "Dark"
                            },
                        )
                    }
                }
            }
        }
        SettingsControlGroup {
            SettingsSwitch(
                label = "ISO date and time",
                checked = settings.useIsoDateTime,
                testTag = "iso_date_time_toggle",
            ) {
                onSettingsChange(settings.copy(useIsoDateTime = it))
            }
            SettingsSupportingText(
                if (settings.useIsoDateTime) {
                    "Example: 2026-06-04 12:34"
                } else {
                    "Example: Jun 4, 2026 12:34"
                },
            )
        }
        SettingsControlGroup {
            Text("Day highlights", style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                DayOfWeekHighlightMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.dayHighlights.mode == mode,
                        onClick = {
                            onSettingsChange(
                                settings.copy(
                                    dayHighlights = settings.dayHighlights.copy(mode = mode),
                                ),
                            )
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index,
                            DayOfWeekHighlightMode.entries.size,
                        ),
                        modifier = Modifier.testTag("day_highlight_mode_${mode.name.lowercase()}"),
                    ) {
                        Text(
                            when (mode) {
                                DayOfWeekHighlightMode.WEEKENDS -> "Weekends"
                                DayOfWeekHighlightMode.NONE -> "None"
                                DayOfWeekHighlightMode.CUSTOM -> "Custom"
                            },
                        )
                    }
                }
            }
            when (settings.dayHighlights.mode) {
                DayOfWeekHighlightMode.WEEKENDS -> SettingsSupportingText(
                    "Highlights Saturday and Sunday in the actogram date column.",
                )
                DayOfWeekHighlightMode.NONE -> SettingsSupportingText(
                    "No days highlighted in the actogram date column.",
                )
                DayOfWeekHighlightMode.CUSTOM -> {
                    DayHighlightPreviewStrip(
                        customColors = settings.dayHighlights.customColors,
                        onClick = { showDayHighlightSheet = true },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    OutlinedButton(
                        onClick = { showDayHighlightSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag("day_highlight_customize"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Customize days")
                    }
                }
            }
        }
    }

    if (showDayHighlightSheet) {
        DayHighlightSheet(
            customColors = settings.dayHighlights.customColors,
            onCustomColorsChange = { updated ->
                onSettingsChange(
                    settings.copy(
                        dayHighlights = settings.dayHighlights.copy(customColors = updated),
                    ),
                )
            },
            onDismiss = { showDayHighlightSheet = false },
        )
    }
}

@Composable
internal fun DataSettingsSection(
    healthConnect: HealthConnectState,
    healthDataRange: HealthDataRange,
    pendingCustomDays: Float,
    maxCustomDays: Int,
    visibleRecordCount: Int,
    onPendingCustomDaysChange: (Float) -> Unit,
) {
    val providerAvailable = healthConnect.access.providerAvailable
    SettingsSection("Data") {
        Text("Health Connect", style = MaterialTheme.typography.titleMedium)
        SettingsControlGroup {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                HealthDataRangeOptions.forEachIndexed { index, option ->
                    val selected = option.isSelected(healthDataRange)
                    SegmentedButton(
                        selected = selected,
                        onClick = {
                            healthConnect.onDataRangeChange(
                                option.toRange(pendingCustomDays.roundToInt()),
                            )
                        },
                        enabled = providerAvailable,
                        shape = SegmentedButtonDefaults.itemShape(index, HealthDataRangeOptions.size),
                        modifier = Modifier.testTag(option.testTag),
                    ) {
                        Text(
                            text = option.compactLabel,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = option.label
                            },
                        )
                    }
                }
            }
            if (healthDataRange is HealthDataRange.Custom) {
                Text("Last ${pendingCustomDays.roundToInt()} days", style = MaterialTheme.typography.bodyLarge)
                if (maxCustomDays > HealthDataRange.MINIMUM_CUSTOM_DAYS) {
                    Slider(
                        value = pendingCustomDays,
                        onValueChange = { onPendingCustomDaysChange(it.roundToInt().toFloat()) },
                        onValueChangeFinished = {
                            healthConnect.onDataRangeChange(
                                HealthDataRange.custom(pendingCustomDays.roundToInt()),
                            )
                        },
                        valueRange = HealthDataRange.MINIMUM_CUSTOM_DAYS.toFloat()..maxCustomDays.toFloat(),
                        modifier = Modifier.testTag("health_range_custom_days"),
                        enabled = providerAvailable,
                    )
                }
            }
            SettingsSupportingText(
                text = settingsImportStatusText(
                    healthConnect = healthConnect,
                    visibleRecordCount = visibleRecordCount,
                ),
            )
            if (healthConnect.historyPermissionState.canRequestPermission && providerAvailable) {
                OutlinedButton(
                    onClick = healthConnect.onRequestHistoryPermission,
                    modifier = Modifier.testTag("request_history_permission"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Allow history access")
                }
            } else if (
                healthConnect.historyPermissionState == HistoryPermissionState.UNAVAILABLE &&
                providerAvailable &&
                healthDataRange.extendsBeyondDefaultPeriod
            ) {
                SettingsSupportingText(
                    text = "All available shows every record Health Connect currently makes available " +
                        "to Dark Hour. Older records, including Dark Hour imports, may be " +
                        "unavailable on this device.",
                    modifier = Modifier.testTag("history_permission_unavailable"),
                )
            }
        }
    }
}

@Composable
internal fun PrivacySettingsSection(
    uriHandler: UriHandler,
) {
    val privacyPolicyUrl = stringResource(R.string.privacy_policy_url)
    SettingsSection("Privacy") {
        SettingsControlGroup {
            OutlinedButton(
                onClick = { uriHandler.openUri(privacyPolicyUrl) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_policy_button"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Open privacy policy")
            }
            SettingsSupportingText("Updated December 28, 2026")
        }
    }
}

@Composable
internal fun FeedbackSettingsSection(
    uriHandler: UriHandler,
) {
    val githubIssuesUrl = stringResource(R.string.github_issues_url)
    val supportEmail = stringResource(R.string.support_email)
    SettingsSection("Feedback") {
        SettingsControlGroup {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { uriHandler.openUri(githubIssuesUrl) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("github_issues_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("GitHub")
                }
                OutlinedButton(
                    onClick = { uriHandler.openUri("mailto:$supportEmail") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("support_email_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Email")
                }
            }
            SettingsSupportingText(
                "Report bugs or request features through GitHub Issues or $supportEmail.",
            )
        }
    }
}

private fun settingsImportStatusText(
    healthConnect: HealthConnectState,
    visibleRecordCount: Int,
): String =
    when {
        healthConnect.importError != null -> healthConnect.importError
        healthConnect.access == HealthConnectAccess.PERMISSION_REQUIRED ->
            "Permission required"
        healthConnect.access == HealthConnectAccess.SETUP_REQUIRED ->
            "Health Connect setup required"
        healthConnect.access == HealthConnectAccess.UPDATE_REQUIRED ->
            "Provider update required"
        healthConnect.access == HealthConnectAccess.INSTALL_REQUIRED ->
            "Health Connect is not installed"
        healthConnect.access == HealthConnectAccess.UNAVAILABLE ->
            "Unavailable on this device"
        healthConnect.isRefreshing -> importStatusText(
            importPhase = healthConnect.importPhase,
            importedRecordCount = healthConnect.importedRecordCount,
            expectedRecordCount = healthConnect.expectedRecordCount,
            isImportPartial = healthConnect.isImportPartial,
            visibleRecordCount = visibleRecordCount,
        )
        else -> "$visibleRecordCount sleep records imported"
    }
