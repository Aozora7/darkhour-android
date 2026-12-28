package one.aozora.darkhour.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.data.HealthConnectAccess
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.HealthImportPhase
import one.aozora.darkhour.data.HealthConnectFileOperation
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.data.SleepFileImportResult
import one.aozora.darkhour.data.SleepExportPreparation
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.data.SleepExportResult
import one.aozora.darkhour.data.SleepRecordDisplayMetadata
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.actogram.ActogramLayout
import one.aozora.darkhour.ui.export.ImageExportDestination
import one.aozora.darkhour.ui.export.ImageExportRequest
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.AppSettings
import java.time.LocalDate

@Immutable
data class SleepAnalysisState(
    val records: List<SleepRecord>,
    val analysis: CircadianAnalysis,
    val periodogram: PeriodogramResult,
)

@Immutable
data class AppSettingsState(
    val settings: AppSettings,
    val onSettingsChange: (AppSettings) -> Unit,
)

@Immutable
data class ActogramDisplayState(
    val layout: ActogramLayout,
    val options: ActogramDisplayOptions,
    val onOptionsChange: (ActogramDisplayOptions) -> Unit,
    val recordMetadata: Map<Long, SleepRecordDisplayMetadata> = emptyMap(),
    val isForecastMode: Boolean = false,
    val canEnterForecastMode: Boolean = false,
    val forecastBaseDate: LocalDate? = null,
    val layoutForecastDays: Int = 0,
    val onEnterForecastMode: () -> Unit = {},
    val onCommitForecastMode: (Int) -> Unit = {},
    val onCancelForecastMode: () -> Unit = {},
)

@Immutable
data class ScheduleState(
    val entries: List<ScheduleEntry>,
    val pendingEditId: Long?,
    val onEntriesChange: (List<ScheduleEntry>) -> Unit,
    val onEditConsumed: () -> Unit,
    val onEditEntry: (Long) -> Unit,
)

@Immutable
data class HealthConnectState(
    val access: HealthConnectAccess,
    val dataRange: HealthDataRange,
    val historyPermissionState: HistoryPermissionState,
    val statsAllRecords: List<SleepRecord>?,
    val isRefreshing: Boolean,
    val isStatsAllDataRefreshing: Boolean,
    val importedRecordCount: Int,
    val expectedRecordCount: Int?,
    val isImportPartial: Boolean,
    val importPhase: HealthImportPhase,
    val importError: String?,
    val statsAllDataError: String?,
    val totalHistoryDays: Int?,
    val availableHistoryDays: Int,
    val fileWriteSupported: Boolean,
    val fileDeletionSupported: Boolean,
    val fileImportPermissionsGranted: Boolean?,
    val fileImportedRecordCount: Int,
    val fileOperation: HealthConnectFileOperation,
    val fileImportResult: SleepFileImportResult?,
    val exportPreparation: SleepExportPreparation?,
    val exportResult: SleepExportResult?,
    val fileOperationMessage: String?,
    val fileOperationError: String?,
    val onRequestHealthPermissions: () -> Unit,
    val onRequestHistoryPermission: () -> Unit,
    val onInstallHealthConnect: () -> Unit,
    val onOpenHealthConnect: () -> Unit,
    val onRequestStatsAllData: () -> Unit,
    val onDataRangeChange: (HealthDataRange) -> Unit,
    val onImportSleepFiles: () -> Unit,
    val onDeleteOwnedSleepRecords: () -> Unit,
    val onPrepareSleepExport: (SleepExportRange) -> Unit,
    val onCreateSleepExportDocument: (Set<String>) -> Unit,
    val onCancelSleepExport: () -> Unit,
    val onExportImage: (ImageExportRequest, ImageExportDestination) -> Unit = { _, _ -> },
)

val LocalSleepAnalysis = compositionLocalOf<SleepAnalysisState> {
    error("LocalSleepAnalysis was not provided")
}

val LocalAppSettings = compositionLocalOf<AppSettingsState> {
    error("LocalAppSettings was not provided")
}

val LocalActogramDisplay = compositionLocalOf<ActogramDisplayState> {
    error("LocalActogramDisplay was not provided")
}

val LocalScheduleState = compositionLocalOf<ScheduleState> {
    error("LocalScheduleState was not provided")
}

val LocalHealthConnectState = compositionLocalOf<HealthConnectState> {
    error("LocalHealthConnectState was not provided")
}

@Composable
fun DarkHourStateProvider(
    sleepAnalysis: SleepAnalysisState,
    appSettings: AppSettingsState,
    actogramDisplay: ActogramDisplayState,
    schedule: ScheduleState,
    healthConnect: HealthConnectState,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSleepAnalysis provides sleepAnalysis,
        LocalAppSettings provides appSettings,
        LocalActogramDisplay provides actogramDisplay,
        LocalScheduleState provides schedule,
        LocalHealthConnectState provides healthConnect,
        content = content,
    )
}
