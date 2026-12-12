package one.aozora.darkhour.data

import android.content.Context
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.ZoneId

internal class HealthConnectFileTransferCoordinator(
    private val applicationContext: Context,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val zoneIdProvider: () -> ZoneId,
    private val mutableState: MutableStateFlow<HealthConnectUiState>,
    private val isProviderAvailable: () -> Boolean,
    private val currentFileCapabilities: () -> SleepFileCapabilities,
    private val packageDisplayName: (String) -> String,
    private val onRefreshNeeded: () -> Unit,
) {
    private var fileOperationJob: Job? = null

    fun importSleepFiles(uris: List<Uri>) {
        if (uris.isEmpty() || !beginFileOperation(HealthConnectFileOperation.IMPORTING)) return
        fileOperationJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    importSleepFilesToHealthConnect(
                        client = HealthConnectClient.getOrCreate(applicationContext),
                        contentResolver = applicationContext.contentResolver,
                        uris = uris,
                        fallbackZoneId = zoneIdProvider(),
                        callingPackageName = applicationContext.packageName,
                        verifyExistingHealthConnectRecords = !currentFileCapabilities()
                            .usesLegacyDirectImport,
                    )
                }
                mutableState.update {
                    it.copy(
                        statsAllRecords = null,
                        fileOperation = HealthConnectFileOperation.IDLE,
                        fileImportResult = result,
                        fileOperationMessage = result.summaryText(),
                        fileOperationErrorMessage = result.errorMessage,
                    )
                }
                if (result.committedRecordCount > 0) onRefreshNeeded()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                finishFileOperationWithError(failure, "Sleep file import failed")
            }
        }
    }

    fun prepareSleepExport(range: SleepExportRange) {
        if (!isProviderAvailable() || !beginPreparingExport()) return
        fileOperationJob?.cancel()
        fileOperationJob = scope.launch {
            try {
                val preparation = withContext(Dispatchers.IO) {
                    HealthConnectClient.getOrCreate(applicationContext).prepareSleepExport(
                        range = range,
                        ownedPackageName = applicationContext.packageName,
                        hasCompleteHistoryAccess = mutableState.value.historyPermissionState
                            .hasCompleteHistoryAccess,
                        packageDisplayName = packageDisplayName,
                    )
                }
                mutableState.update {
                    it.copy(
                        fileOperation = HealthConnectFileOperation.IDLE,
                        exportPreparation = preparation,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                finishFileOperationWithError(failure, "Could not prepare sleep export")
            }
        }
    }

    fun cancelSleepExport() {
        if (mutableState.value.fileOperation == HealthConnectFileOperation.PREPARING_EXPORT) {
            fileOperationJob?.cancel()
        }
        mutableState.update {
            it.copy(
                fileOperation = HealthConnectFileOperation.IDLE,
                exportPreparation = null,
            )
        }
    }

    fun exportSleepRecords(uri: Uri, packageNames: Set<String>) {
        val preparation = mutableState.value.exportPreparation ?: return
        if (packageNames.isEmpty() || !beginFileOperation(
                HealthConnectFileOperation.EXPORTING,
                requiresWriteSupport = false,
            )
        ) {
            return
        }
        fileOperationJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    HealthConnectClient.getOrCreate(applicationContext).writeSleepExport(
                        contentResolver = applicationContext.contentResolver,
                        uri = uri,
                        range = preparation.range,
                        packageNames = packageNames,
                        ownedPackageName = applicationContext.packageName,
                        hasCompleteHistoryAccess = mutableState.value.historyPermissionState
                            .hasCompleteHistoryAccess,
                        clock = clock,
                    )
                }
                mutableState.update {
                    it.copy(
                        fileOperation = HealthConnectFileOperation.IDLE,
                        exportPreparation = null,
                        exportResult = result,
                        fileOperationMessage = result.summaryText(),
                        fileOperationErrorMessage = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                runCatching { applicationContext.contentResolver.delete(uri, null, null) }
                finishFileOperationWithError(failure, "Sleep export failed")
            }
        }
    }

    fun deleteOwnedSleepRecords() {
        if (!beginFileOperation(HealthConnectFileOperation.DELETING)) return
        fileOperationJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    HealthConnectClient.getOrCreate(applicationContext).deleteRecords(
                        SleepSessionRecord::class,
                        TimeRangeFilter.before(MAX_HEALTH_CONNECT_EPOCH_MILLI_INSTANT),
                    )
                }
                mutableState.update {
                    it.copy(
                        statsAllRecords = null,
                        fileImportedRecordCount = 0,
                        totalHistoryDays = null,
                        fileOperation = HealthConnectFileOperation.IDLE,
                        fileImportResult = null,
                        fileOperationMessage = "Deleted imported records",
                        fileOperationErrorMessage = null,
                    )
                }
                onRefreshNeeded()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                finishFileOperationWithError(failure, "Imported record deletion failed")
            }
        }
    }

    private fun beginFileOperation(
        operation: HealthConnectFileOperation,
        requiresWriteSupport: Boolean = true,
    ): Boolean {
        val operationWriteSupported = when (operation) {
            HealthConnectFileOperation.IMPORTING -> mutableState.value.fileWriteSupported
            HealthConnectFileOperation.DELETING -> mutableState.value.fileDeletionSupported
            else -> true
        }
        if (!isProviderAvailable() || (requiresWriteSupport && !operationWriteSupported)) {
            return false
        }
        while (true) {
            val current = mutableState.value
            if (current.fileOperation != HealthConnectFileOperation.IDLE) return false
            if (mutableState.compareAndSet(current, current.withFileOperationStarted(operation))) {
                return true
            }
        }
    }

    private fun beginPreparingExport(): Boolean {
        while (true) {
            val current = mutableState.value
            if (current.fileOperation != HealthConnectFileOperation.IDLE &&
                current.fileOperation != HealthConnectFileOperation.PREPARING_EXPORT
            ) {
                return false
            }
            val preparing = current.withFileOperationStarted(
                HealthConnectFileOperation.PREPARING_EXPORT,
            )
            if (mutableState.compareAndSet(current, preparing)) return true
        }
    }

    private fun finishFileOperationWithError(failure: Exception, fallback: String) {
        mutableState.update {
            it.copy(
                fileOperation = HealthConnectFileOperation.IDLE,
                fileOperationErrorMessage = failure.message ?: fallback,
            )
        }
    }
}
