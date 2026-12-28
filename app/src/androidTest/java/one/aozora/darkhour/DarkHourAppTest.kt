package one.aozora.darkhour

import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import one.aozora.darkhour.ui.DarkHourApp
import one.aozora.darkhour.ui.DemoData
import one.aozora.darkhour.ui.export.ImageExportDestination
import one.aozora.darkhour.ui.export.ImageExportRequest
import one.aozora.darkhour.ui.theme.DarkHourTheme
import one.aozora.darkhour.ui.settings.AppSettings
import one.aozora.darkhour.ui.settings.DEFAULT_DAY_HIGHLIGHT_COLOR
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightMode
import one.aozora.darkhour.ui.settings.ThemeMode
import one.aozora.darkhour.data.HealthConnectAccess
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.data.SleepExportPackage
import one.aozora.darkhour.data.SleepExportPreparation
import one.aozora.darkhour.data.SleepExportRange
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DarkHourAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomNavigationSelectsAllDestinations() {
        setContent()

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Circadian stats").assertIsDisplayed()
        composeRule.onNodeWithText("Time in bed per day").assertIsDisplayed()
        composeRule.onNodeWithText("Cumulative shift").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sleep score").assertCountEquals(0)
        composeRule.onAllNodesWithText("Confidence").assertCountEquals(0)
        composeRule.onAllNodesWithText("Anchors").assertCountEquals(0)

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("destination_actogram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("actogram_canvas").assertIsDisplayed()
    }

    @Test
    fun pagerSwipeMovesToStats() {
        setContent()

        composeRule.onNodeWithTag("main_pager").performTouchInput {
            swipe(
                start = Offset(width * 0.9f, centerY),
                end = Offset(width * 0.1f, centerY),
                durationMillis = 600,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("destination_stats").assertIsSelected()
    }

    @Test
    fun horizontalSwipeOnPeriodogramRemainsPagerNavigation() {
        setContent()
        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("periodogram_chart").performTouchInput {
            swipe(
                start = Offset(width * 0.9f, centerY),
                end = Offset(width * 0.1f, centerY),
                durationMillis = 80,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_screen").assertIsDisplayed()
    }

    @Test
    fun slowHorizontalDragOnPeriodogramRemainsValueInspection() {
        setContent()
        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("periodogram_chart").performTouchInput {
            swipe(
                start = Offset(width * 0.1f, centerY),
                end = Offset(width * 0.9f, centerY),
                durationMillis = 3_000,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Circadian stats").assertIsDisplayed()
    }

    @Test
    fun slowHorizontalDragOnYearSelectorRemainsOnStats() {
        setContent()
        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_all").performClick()
        composeRule.onNodeWithTag("tau_year_selector").performScrollTo()

        composeRule.onNodeWithTag("tau_year_selector").performTouchInput {
            swipe(
                start = Offset(width * 0.1f, centerY),
                end = Offset(width * 0.9f, centerY),
                durationMillis = 3_000,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("destination_stats").assertIsSelected()
    }

    @Test
    fun horizontalSwipeOutsideInteractiveChartsNavigatesPager() {
        setContent()
        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("stats_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.9f, centerY),
                end = Offset(width * 0.1f, centerY),
                durationMillis = 300,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_screen").assertIsDisplayed()
    }

    @Test
    fun actogramUsesFloatingOptionsWithoutTopBar() {
        setContent()

        composeRule.onAllNodesWithTag("actogram_top_bar").assertCountEquals(0)
        composeRule.onNodeWithTag("bottom_navigation").assertIsDisplayed()
        composeRule.onNodeWithTag("actogram_options").assertIsDisplayed()
    }

    @Test
    fun visualizationOptionsOpenInBottomSheet() {
        setContent()

        composeRule.onNodeWithTag("actogram_options").performClick()

        composeRule.onNodeWithTag("actogram_options_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Double plot").assertIsDisplayed()
        composeRule.onNodeWithTag("order_newest").assertIsSelected()
        composeRule.onNodeWithText("Vertical scale").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun circadianModelCanBeSwitchedInSettings() {
        setContent()

        composeRule.onAllNodesWithTag("circadian_developer_tools").assertCountEquals(0)

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("circadian_algorithm_csf-v1").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("circadian_algorithm_circular-ssm-v1").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("circadian_algorithm_circular-ssm-v1").assertIsSelected()
        composeRule.onNodeWithText(
            "New experimental model for shifting schedules and irregular sleep.",
        ).assertIsDisplayed()
    }

    @Test
    fun visualizationOrderCanBeChanged() {
        setContent()

        composeRule.onNodeWithTag("actogram_options").performClick()
        composeRule.onNodeWithTag("order_oldest").performClick()

        composeRule.onNodeWithTag("order_oldest").assertIsSelected()
    }

    @Test
    fun isoDateTimeCanBeEnabledInSettings() {
        setContent()

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Dynamic color").assertCountEquals(0)
        composeRule.onNodeWithText("Example: Jun 4, 2026 12:34").assertIsDisplayed()

        composeRule.onNodeWithTag("iso_date_time_toggle").performClick()

        composeRule.onNodeWithText("Example: 2026-06-04 12:34").assertIsDisplayed()
    }

    @Test
    fun themeModeCanBeChangedInSettings() {
        var savedSettings by mutableStateOf(AppSettings())
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    initialSettings = savedSettings,
                    onAppSettingsChange = { savedSettings = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_mode_system").assertIsSelected()

        composeRule.onNodeWithTag("theme_mode_light").performClick()
        composeRule.onNodeWithTag("theme_mode_light").assertIsSelected()
        composeRule.runOnIdle { assertEquals(ThemeMode.LIGHT, savedSettings.themeMode) }

        composeRule.onNodeWithTag("theme_mode_dark").performClick()
        composeRule.onNodeWithTag("theme_mode_dark").assertIsSelected()
        composeRule.runOnIdle { assertEquals(ThemeMode.DARK, savedSettings.themeMode) }
    }

    @Test
    fun dayOfWeekHighlightsCanBeCustomizedInSettings() {
        var savedSettings by mutableStateOf(AppSettings())
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    initialSettings = savedSettings,
                    onAppSettingsChange = { savedSettings = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("day_highlight_mode_weekends")
            .performScrollTo()
            .assertIsSelected()

        composeRule.onNodeWithTag("day_highlight_mode_none").performClick()
        composeRule.onNodeWithTag("day_highlight_mode_none").assertIsSelected()
        composeRule.runOnIdle {
            assertEquals(DayOfWeekHighlightMode.NONE, savedSettings.dayHighlights.mode)
        }

        composeRule.onNodeWithTag("day_highlight_mode_custom").performClick()
        composeRule.onNodeWithTag("day_highlight_mode_custom").assertIsSelected()
        composeRule.onNodeWithTag("day_highlight_customize")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("day_highlight_row_monday").performClick()
        composeRule.onNodeWithTag("day_highlight_swatch_monday_blue")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("day_highlight_clear_sunday")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("day_highlight_done")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(DayOfWeekHighlightMode.CUSTOM, savedSettings.dayHighlights.mode)
            assertEquals(
                mapOf(
                    DayOfWeek.MONDAY to 0xFF3FA9F5L,
                    DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                ),
                savedSettings.dayHighlights.customColors,
            )
        }
    }

    @Test
    fun pinchChangesActogramVerticalScale() {
        setContent()
        val rowHeight = SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription,
            "Row height 22.0",
        )
        composeRule.onNodeWithTag("actogram_canvas").assert(rowHeight)

        composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
            val center = this.center
            pinch(
                start0 = Offset(center.x - 30f, center.y),
                start1 = Offset(center.x + 30f, center.y),
                end0 = Offset(center.x - 90f, center.y),
                end1 = Offset(center.x + 90f, center.y),
                durationMillis = 300,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("actogram_canvas").assert(
            SemanticsMatcher("row height changed") {
                it.config[SemanticsProperties.StateDescription] != "Row height 22.0"
            },
        )
    }

    @Test
    fun missingPermissionReplacesActogramWithPermissionOffer() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = emptyList(),
                    healthConnectAccess = HealthConnectAccess.PERMISSION_REQUIRED,
                )
            }
        }

        composeRule.onNodeWithTag("health_connect_gate").assertIsDisplayed()
        composeRule.onNodeWithTag("request_health_permissions").assertIsDisplayed()
        composeRule.onAllNodesWithTag("actogram_canvas").assertCountEquals(0)
    }

    @Test
    fun missingProviderOffersInstallation() {
        var installRequested = false
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = emptyList(),
                    healthConnectAccess = HealthConnectAccess.INSTALL_REQUIRED,
                    onInstallHealthConnect = { installRequested = true },
                )
            }
        }

        composeRule.onNodeWithTag("install_health_connect").assertIsDisplayed().performClick()

        composeRule.runOnIdle { assertTrue(installRequested) }
    }

    @Test
    fun missingProviderDisablesHealthConnectSettings() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = emptyList(),
                    healthConnectAccess = HealthConnectAccess.INSTALL_REQUIRED,
                    historyPermissionState = HistoryPermissionState.UNAVAILABLE,
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.onNodeWithTag("health_range_history").assertIsNotEnabled()
        composeRule.onAllNodesWithTag("request_history_permission").assertCountEquals(0)
        composeRule.onNodeWithTag("export_sleep_records").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun incompleteProviderSetupOffersHealthConnectOnboarding() {
        var openRequested = false
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = emptyList(),
                    healthConnectAccess = HealthConnectAccess.SETUP_REQUIRED,
                    onOpenHealthConnect = { openRequested = true },
                )
            }
        }

        composeRule.onNodeWithText("Set up Health Connect").assertIsDisplayed()
        composeRule.onNodeWithTag("open_health_connect").assertIsDisplayed().performClick()

        composeRule.runOnIdle { assertTrue(openRequested) }
    }

    @Test
    fun healthConnectRangeCanBeChangedInSettings() {
        var selectedRange by mutableStateOf(HealthDataRange.DEFAULT_PERIOD)
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    healthDataRange = selectedRange,
                    onHealthDataRangeChange = { selectedRange = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("health_range_history").performScrollTo().performClick()

        composeRule.onNodeWithTag("health_range_history").assertIsSelected()
    }

    @Test
    fun horizontalDragOnPeriodogramRangeRemainsOnStats() {
        setContent()
        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_all").performClick()

        composeRule.onNodeWithTag("periodogram_month_range").performTouchInput {
            swipe(
                start = Offset(width * 0.05f, centerY),
                end = Offset(width * 0.35f, centerY),
                durationMillis = 600,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("destination_stats").assertIsSelected()
    }

    @Test
    fun customRangeDefaultsToObservedThirtyDayMaximum() {
        var selectedRange by mutableStateOf(HealthDataRange.DEFAULT_PERIOD)
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records.take(30),
                    healthDataRange = selectedRange,
                    availableHistoryDays = 30,
                    onHealthDataRangeChange = { selectedRange = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.onNodeWithTag("health_range_custom").performScrollTo().performClick()

        composeRule.runOnIdle { assertTrue(selectedRange == HealthDataRange.custom(30)) }
        composeRule.onAllNodesWithTag("health_range_custom_days").assertCountEquals(0)
    }

    @Test
    fun shorteningCustomRangeDoesNotShrinkSliderMaximum() {
        var selectedRange by mutableStateOf<HealthDataRange>(HealthDataRange.custom(90))
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    healthDataRange = selectedRange,
                    availableHistoryDays = 120,
                    onHealthDataRangeChange = { selectedRange = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.onNodeWithTag("health_range_custom_days").performScrollTo().performTouchInput {
            swipe(
                start = Offset(width * 0.67f, centerY),
                end = Offset(width * 0.05f, centerY),
                durationMillis = 500,
            )
        }
        composeRule.waitForIdle()

        var shortenedDays = 0
        composeRule.runOnIdle {
            shortenedDays = (selectedRange as HealthDataRange.Custom).days
            assertTrue(shortenedDays < 90)
        }
        composeRule.onNodeWithTag("health_range_custom_days").assertIsDisplayed()
            .performTouchInput {
                swipe(
                    start = Offset(width * 0.05f, centerY),
                    end = Offset(width * 0.95f, centerY),
                    durationMillis = 500,
                )
            }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertTrue((selectedRange as HealthDataRange.Custom).days > shortenedDays)
        }
    }

    @Test
    fun historyPermissionCanBeRequestedFromSettings() {
        var requested = false
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    historyPermissionState = HistoryPermissionState.AVAILABLE_NOT_GRANTED,
                    onRequestHistoryPermission = { requested = true },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("request_history_permission").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertTrue(requested)
        }
    }

    @Test
    fun unavailableHistoryFeatureExplainsAccessibleHistoryWithoutAction() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    healthDataRange = HealthDataRange.ENTIRE_HISTORY,
                    historyPermissionState = HistoryPermissionState.UNAVAILABLE,
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_permission_unavailable")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals(
                "All available shows every record Health Connect currently makes available " +
                    "to Dark Hour. Older records, including Dark Hour imports, may be " +
                    "unavailable on this device.",
            )
        composeRule.onAllNodesWithTag("request_history_permission").assertCountEquals(0)
    }

    @Test
    fun sleepFileActionsStayAlignedAndUnsupportedActionsAreDisabled() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = false,
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sleep_file_import_unsupported").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_sleep_records").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("import_sleep_files").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("delete_imported_records").assertIsDisplayed().assertIsNotEnabled()

        composeRule.onNodeWithTag("export_image").performScrollTo().assertIsDisplayed().assertIsEnabled()
        val formats = composeRule.onNodeWithTag("supported_import_formats").fetchSemanticsNode().boundsInRoot
        val import = composeRule.onNodeWithTag("import_sleep_files").fetchSemanticsNode().boundsInRoot
        val export = composeRule.onNodeWithTag("export_sleep_records").fetchSemanticsNode().boundsInRoot
        val delete = composeRule.onNodeWithTag("delete_imported_records").fetchSemanticsNode().boundsInRoot
        val image = composeRule.onNodeWithTag("export_image").fetchSemanticsNode().boundsInRoot
        composeRule.runOnIdle {
            assertTrue(formats.top == import.top)
            assertTrue(export.top == delete.top)
            assertTrue(export.top > formats.bottom)
            assertTrue(image.top > export.bottom)
        }
    }

    @Test
    fun imageExportDialogSubmitsSelectedOptionsForSaveAndShare() {
        var lastRequest: ImageExportRequest? = null
        var lastDestination: ImageExportDestination? = null
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    onExportImage = { request, destination ->
                        lastRequest = request
                        lastDestination = destination
                    },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_image").performScrollTo().performClick()
        composeRule.onNodeWithTag("image_export_fullscreen_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("image_export_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("image_export_preset_180d").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("image_export_preset_1y").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("image_export_preset_1y").assertIsSelected()
        composeRule.onNodeWithTag("image_export_width_wide").performClick()
        composeRule.onNodeWithTag("image_export_include_stats").performClick()
        composeRule.onNodeWithTag("image_export_include_forecast").performClick()
        composeRule.onNodeWithTag("image_export_double_plot").performClick()
        composeRule.onNodeWithTag("save_image_export").performClick()

        composeRule.runOnIdle {
            assertEquals(ImageExportDestination.SAVE_FILE, lastDestination)
            assertTrue(lastRequest?.includeStats == true)
            assertTrue(lastRequest?.includeForecast == false)
            assertTrue(lastRequest?.includeSchedule == true)
            assertTrue(lastRequest?.doublePlot == true)
            assertEquals(1000f, lastRequest?.widthDp)
            val range = lastRequest?.range
            assertEquals(LocalDate.now(), range?.endDate)
            assertEquals(LocalDate.now().minusYears(1).plusDays(1), range?.startDate)
        }

        // Reopening the dialog remembers persisted export preferences including range preset
        composeRule.onNodeWithTag("export_image").performScrollTo().performClick()
        composeRule.onNodeWithTag("image_export_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("image_export_preset_1y").assertIsSelected()
        composeRule.onNodeWithTag("share_image_export").performClick()

        composeRule.runOnIdle {
            assertEquals(ImageExportDestination.SHARE, lastDestination)
            assertTrue(lastRequest?.includeStats == true)
            assertTrue(lastRequest?.includeForecast == false)
            assertTrue(lastRequest?.doublePlot == true)
            assertEquals(1000f, lastRequest?.widthDp)
            assertEquals(LocalDate.now().minusYears(1).plusDays(1), lastRequest?.range?.startDate)
        }
    }

    @Test
    fun sleepExportSelectsAllAvailablePackages() {
        var exportedPackages: Set<String> = emptySet()
        val range = SleepExportRange(
            LocalDate.parse("2026-07-01"),
            LocalDate.parse("2026-07-15"),
            ZoneId.of("UTC"),
        )
        val packages = listOf(
            SleepExportPackage("example.one", "Example One", 4),
            SleepExportPackage("example.two", "Example Two", 3),
        )
        var preparation by mutableStateOf<SleepExportPreparation?>(null)
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = false,
                    exportPreparation = preparation,
                    onPrepareSleepExport = { requestedRange ->
                        preparation = SleepExportPreparation(requestedRange, packages)
                    },
                    onCreateSleepExportDocument = { exportedPackages = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_sleep_records").performScrollTo().performClick()
        composeRule.onNodeWithText("Example One").assertIsDisplayed()
        composeRule.onNodeWithText("Example Two").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_sleep_export").performClick()

        composeRule.runOnIdle {
            assertTrue(exportedPackages == setOf("example.one", "example.two"))
        }
    }

    @Test
    fun sleepFileImportUsesSingleSettingsCallback() {
        var imports = 0
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = true,
                    onImportSleepFiles = { imports += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_sleep_files").performScrollTo().performClick()

        composeRule.runOnIdle { assertTrue(imports == 1) }
    }

    @Test
    fun supportedImportFormatsDialogIsGeneratedFromDecoderMetadata() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = false,
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("supported_import_formats").performScrollTo().performClick()

        composeRule.onNodeWithTag("supported_import_format_plees-tracker").assertIsDisplayed()
        composeRule.onNodeWithTag("supported_import_format_fitbit").assertIsDisplayed()
        composeRule.onNodeWithTag("supported_import_format_google-health").assertIsDisplayed()
        composeRule.onNodeWithTag("supported_import_format_health-connect").assertIsDisplayed()
        composeRule.onNodeWithText("Plees Tracker (.csv)").assertIsDisplayed()
        composeRule.onNodeWithText("Fitbit (.json)").assertIsDisplayed()
        composeRule.onNodeWithTag("close_supported_import_formats").performClick()
    }

    @Test
    fun feedbackActionsShareACompactRow() {
        setContent()

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("github_issues_button").performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("GitHub")
        composeRule.onNodeWithTag("support_email_button")
            .assertIsDisplayed()
            .assertTextEquals("Email")

        val github = composeRule.onNodeWithTag("github_issues_button").fetchSemanticsNode().boundsInRoot
        val email = composeRule.onNodeWithTag("support_email_button").fetchSemanticsNode().boundsInRoot
        composeRule.runOnIdle { assertTrue(github.top == email.top) }
    }

    @Test
    fun legacyDebugImportIsShownWithoutDeletion() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = true,
                    fileDeletionSupported = false,
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_sleep_files").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("legacy_debug_sleep_import_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("delete_imported_records").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun ownedSleepDeletionRequiresConfirmation() {
        var deletions = 0
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    fileWriteSupported = true,
                    fileImportedRecordCount = 7,
                    onDeleteOwnedSleepRecords = { deletions += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("imported_sleep_record_count").performScrollTo()
            .assertTextEquals("Imported records in selected range: 7")
        composeRule.onNodeWithTag("delete_imported_records").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("cancel_delete_imported_records")
                .fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithTag("cancel_delete_imported_records").performClick()
        composeRule.runOnIdle { assertTrue(deletions == 0) }

        composeRule.onNodeWithTag("delete_imported_records").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("confirm_delete_imported_records")
                .fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithTag("confirm_delete_imported_records").performClick()
        composeRule.runOnIdle { assertTrue(deletions == 1) }
    }

    @Test
    fun statsCanSwitchBetweenSelectedPeriodAndAllData() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records.take(8),
                    statsAllRecords = DemoData.records,
                    healthDataRange = HealthDataRange.custom(90),
                )
            }
        }

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_selected").assertIsSelected()
        composeRule.onNodeWithText("Health Connect · Last 90 days", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("periodogram_range_control").assertCountEquals(0)

        composeRule.onNodeWithTag("stats_scope_all").performClick()

        composeRule.onNodeWithTag("stats_scope_all").assertIsSelected()
        composeRule.onNodeWithText("Health Connect · All available data", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("periodogram_range_control").assertIsDisplayed()
        composeRule.onNodeWithTag("tau_year_chart").assertIsDisplayed()
    }

    @Test
    fun statsScopeToggleIsHiddenWhenAllHistoryIsSelected() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    statsAllRecords = DemoData.records,
                    healthDataRange = HealthDataRange.ENTIRE_HISTORY,
                )
            }
        }

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("stats_scope_selected").assertCountEquals(0)
        composeRule.onAllNodesWithTag("stats_scope_all").assertCountEquals(0)
        composeRule.onNodeWithText("Health Connect · All available", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("periodogram_range_control").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_stages_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_episodes_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weekday_sleep_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("monthly_sleep_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("hourly_sleep_profile_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bedtime_sleep_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun statsAllDataUsesCacheWhenSwitchingBack() {
        var allDataRequests = 0
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records.take(8),
                    statsAllRecords = DemoData.records,
                    healthDataRange = HealthDataRange.custom(90),
                    onRequestStatsAllData = { allDataRequests++ },
                )
            }
        }

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_all").performClick()
        composeRule.onNodeWithTag("stats_scope_selected").performClick()
        composeRule.onNodeWithTag("stats_scope_all").performClick()

        composeRule.runOnIdle {
            assertTrue(allDataRequests == 0)
        }
    }

    @Test
    fun statsAllDataLoadsAccessibleHistoryWithoutChangingRange() {
        var historyRequested = false
        var allDataRequests = 0
        var selectedRange by mutableStateOf(HealthDataRange.DEFAULT_PERIOD)
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    statsAllRecords = null,
                    healthDataRange = selectedRange,
                    historyPermissionState = HistoryPermissionState.AVAILABLE_NOT_GRANTED,
                    onRequestHistoryPermission = { historyRequested = true },
                    onRequestStatsAllData = { allDataRequests += 1 },
                    onHealthDataRangeChange = { selectedRange = it },
                )
            }
        }

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_all").performClick()

        composeRule.runOnIdle {
            assertTrue(!historyRequested)
            assertTrue(allDataRequests > 0)
            assertTrue(selectedRange == HealthDataRange.DEFAULT_PERIOD)
        }
    }

    @Test
    fun statsAllDataShowsLoadingBeforeRefreshStateArrives() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records.take(8),
                    statsAllRecords = null,
                    healthDataRange = HealthDataRange.custom(90),
                    historyPermissionState = HistoryPermissionState.GRANTED,
                )
            }
        }

        composeRule.onNodeWithTag("destination_stats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_scope_all").performClick()

        composeRule.onNodeWithTag("stats_all_data_loading").assertIsDisplayed()
        composeRule.onAllNodesWithTag("periodogram_chart").assertCountEquals(0)
    }

    @Test
    fun historyPermissionCalloutIsNotShownForLastThirtyDays() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    healthDataRange = HealthDataRange.DEFAULT_PERIOD,
                    historyPermissionState = HistoryPermissionState.AVAILABLE_NOT_GRANTED,
                )
            }
        }

        composeRule.onAllNodesWithTag("actogram_history_callout").assertCountEquals(0)
    }

    @Test
    fun historyPermissionCalloutRequestsPermissionWhenAllHistoryAlreadySelected() {
        var requested = false
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    healthDataRange = HealthDataRange.ENTIRE_HISTORY,
                    historyPermissionState = HistoryPermissionState.AVAILABLE_NOT_GRANTED,
                    onRequestHistoryPermission = { requested = true },
                )
            }
        }

        composeRule.onNodeWithTag("actogram_request_history_permission").performClick()

        composeRule.runOnIdle {
            assertTrue(requested)
        }
    }

    @Test
    fun historyPermissionCalloutCanBeDismissed() {
        var settings by mutableStateOf(AppSettings())
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(
                    records = DemoData.records,
                    initialSettings = settings,
                    onAppSettingsChange = { settings = it },
                    healthDataRange = HealthDataRange.ENTIRE_HISTORY,
                    historyPermissionState = HistoryPermissionState.AVAILABLE_NOT_GRANTED,
                )
            }
        }

        composeRule.onNodeWithTag("actogram_history_callout").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_history_callout").performClick()

        composeRule.onAllNodesWithTag("actogram_history_callout").assertCountEquals(0)
        composeRule.runOnIdle {
            assertTrue(settings.historyAccessCalloutDismissed)
        }
    }

    private fun setContent() {
        composeRule.setContent {
            DarkHourTheme {
                DarkHourApp(records = DemoData.records)
            }
        }
    }
}
