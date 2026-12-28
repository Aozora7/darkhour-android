package one.aozora.darkhour

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import one.aozora.darkhour.data.HealthConnectDataController
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.data.SleepFileDecoderRegistry
import one.aozora.darkhour.data.shouldOfferHealthConnectSetup
import one.aozora.darkhour.data.settings.AppSettingsStore
import one.aozora.darkhour.ui.DarkHourApp
import one.aozora.darkhour.ui.DemoData
import one.aozora.darkhour.ui.export.ImageExportDestination
import one.aozora.darkhour.ui.export.ImageExportRequest
import one.aozora.darkhour.ui.export.buildShareImageIntent
import one.aozora.darkhour.ui.export.cleanupSharedImageExports
import one.aozora.darkhour.ui.export.suggestedImageExportFileName
import one.aozora.darkhour.ui.theme.DarkHourTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var healthConnect: HealthConnectDataController
    private lateinit var appSettings: AppSettingsStore
    private var skipNextResumeRefresh: Boolean = false
    private var pendingSleepWriteAction: SleepWriteAction? = null
    private var pendingSleepExportRange: SleepExportRange? = null
    private var pendingSleepExportPackages: Set<String>? = null
    private var pendingImageExportRequest: ImageExportRequest? = null
    private var pendingImageExportDestination: ImageExportDestination? = null
    private var lastHealthPermissionRequest: PendingHealthPermissionRequest? = null
    private var resumePermissionRequestAfterSetup: PendingHealthPermissionRequest? = null
    private val sleepFileDecoderRegistry = SleepFileDecoderRegistry()
    private val requestHealthPermissions = registerForActivityResult(
        HealthConnectDataController.permissionContract,
    ) { granted ->
        val request = lastHealthPermissionRequest
        val requestKind = request?.kind
        if ((requestKind == HealthPermissionRequestKind.GENERAL ||
                requestKind == HealthPermissionRequestKind.FILE_IMPORT_READ) &&
            shouldOfferHealthConnectSetup(
                grantedPermissions = granted,
                providerAvailable = healthConnect.isProviderAvailable,
                resumedAfterSetup = request.resumedAfterSetup,
            )
        ) {
            healthConnect.reportSetupRequired()
        } else if (requestKind == HealthPermissionRequestKind.FILE_IMPORT_READ ||
            requestKind == HealthPermissionRequestKind.FILE_IMPORT_HISTORY
        ) {
            lastHealthPermissionRequest = null
            val action = pendingSleepWriteAction
            if (action == SleepWriteAction.IMPORT &&
                granted.containsAll(request.permissions)
            ) {
                beginSleepWriteAction(action)
            } else {
                pendingSleepWriteAction = null
                if (requestKind == HealthPermissionRequestKind.FILE_IMPORT_READ) {
                    healthConnect.reportSleepFileImportReadPermissionDenied()
                } else {
                    healthConnect.reportSleepFileImportHistoryPermissionDenied()
                }
                healthConnect.refresh()
            }
        } else {
            lastHealthPermissionRequest = null
            val exportRange = pendingSleepExportRange
            pendingSleepExportRange = null
            val imageRequest = pendingImageExportRequest
            val imageDestination = pendingImageExportDestination
            pendingImageExportRequest = null
            pendingImageExportDestination = null
            if (exportRange != null) {
                if (granted.containsAll(healthConnect.exportPermissions())) {
                    healthConnect.prepareSleepExport(exportRange)
                } else {
                    healthConnect.reportSleepExportPermissionDenied()
                }
            }
            if (imageRequest != null && imageDestination != null) {
                if (granted.containsAll(healthConnect.exportPermissions())) {
                    executeImageExport(imageRequest, imageDestination)
                } else {
                    healthConnect.reportSleepExportPermissionDenied()
                }
            }
            healthConnect.clearSetupRequired()
            healthConnect.refresh()
        }
    }
    private val openSleepFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (::healthConnect.isInitialized && uris.isNotEmpty()) {
            healthConnect.importSleepFiles(uris)
        }
    }
    private val requestSleepFilePermissions = registerForActivityResult(
        HealthConnectDataController.permissionContract,
    ) { granted ->
        val action = pendingSleepWriteAction
        val requestedPermissions = lastHealthPermissionRequest?.permissions.orEmpty()
        if (action != null && granted.containsAll(requestedPermissions)) {
            pendingSleepWriteAction = null
            lastHealthPermissionRequest = null
            runSleepWriteAction(action)
        } else if (shouldOfferHealthConnectSetup(
                grantedPermissions = granted,
                providerAvailable = healthConnect.isProviderAvailable,
                resumedAfterSetup = lastHealthPermissionRequest?.resumedAfterSetup == true,
            )
        ) {
            healthConnect.reportSetupRequired()
        } else if (::healthConnect.isInitialized) {
            pendingSleepWriteAction = null
            lastHealthPermissionRequest = null
            healthConnect.reportSleepWritePermissionDenied()
            healthConnect.refresh()
        }
    }
    private val createSleepExport = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val packages = pendingSleepExportPackages
        pendingSleepExportPackages = null
        if (uri != null && !packages.isNullOrEmpty()) {
            healthConnect.exportSleepRecords(uri, packages)
        } else if (::healthConnect.isInitialized) {
            healthConnect.cancelSleepExport()
        }
    }
    private val createImageExport = registerForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val request = pendingImageExportRequest
        pendingImageExportRequest = null
        pendingImageExportDestination = null
        if (uri != null && request != null && ::healthConnect.isInitialized) {
            healthConnect.exportImageToUri(
                uri = uri,
                request = request,
                demoRecords = if (BuildConfig.USE_DEMO_DATA) DemoData.records else null,
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            cleanupSharedImageExports(applicationContext)
        }
        appSettings = AppSettingsStore(this)
        val startupSettings = appSettings.read()
        val startupDisplayOptions = appSettings.readDisplayOptions()
        val hostViewModel = ViewModelProvider(this)[HealthConnectHostViewModel::class.java]
        healthConnect = hostViewModel.getOrCreateController(
            context = applicationContext,
            initialDataRange = appSettings.readHealthDataRange(),
            initialImportDuration = initialVisibleImportDuration(
                viewportHeightDp = resources.displayMetrics.heightPixels / resources.displayMetrics.density,
                options = startupDisplayOptions,
            ),
            allowLegacyFileImport = BuildConfig.DEBUG,
        )
        skipNextResumeRefresh =
            savedInstanceState != null && healthConnect.state.value.records.isNotEmpty()
        val startupSystemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        applyEdgeToEdgeForTheme(startupSettings.themeMode.isDarkTheme(startupSystemDark))
        setContent {
            val healthState by healthConnect.state.collectAsState()
            val initialSettings = remember { startupSettings }
            var themeMode by remember { mutableStateOf(initialSettings.themeMode) }
            val darkTheme = themeMode.isDarkTheme(isSystemInDarkTheme())
            DisposableEffect(darkTheme) {
                applyEdgeToEdgeForTheme(darkTheme)
                onDispose {}
            }
            val initialDisplayOptions = remember { startupDisplayOptions }
            val initialScheduleEntries = remember { appSettings.readScheduleEntries() }
            val records = if (BuildConfig.USE_DEMO_DATA) DemoData.records else healthState.records
            val recordMetadata = if (BuildConfig.USE_DEMO_DATA) {
                emptyMap()
            } else {
                healthState.recordMetadata
            }
            val analysisRecords = if (BuildConfig.USE_DEMO_DATA) {
                DemoData.records
            } else {
                healthState.analysisRecords
            }
            val healthConnectAccess = if (BuildConfig.USE_DEMO_DATA) {
                one.aozora.darkhour.data.HealthConnectAccess.CONNECTED
            } else {
                healthState.access
            }
            DarkHourTheme(darkTheme = darkTheme) {
                DarkHourApp(
                    records = records,
                    recordMetadata = recordMetadata,
                    analysisRecords = analysisRecords,
                    initialSettings = initialSettings,
                    onAppSettingsChange = { updated ->
                        themeMode = updated.themeMode
                        appSettings.write(updated)
                    },
                    initialDisplayOptions = initialDisplayOptions,
                    onDisplayOptionsChange = appSettings::writeDisplayOptions,
                    initialScheduleEntries = initialScheduleEntries,
                    onScheduleEntriesChange = appSettings::writeScheduleEntries,
                    healthConnectAccess = healthConnectAccess,
                    healthDataRange = healthState.dataRange,
                    historyPermissionState = if (BuildConfig.USE_DEMO_DATA) {
                        HistoryPermissionState.GRANTED
                    } else {
                        healthState.historyPermissionState
                    },
                    statsAllRecords = if (BuildConfig.USE_DEMO_DATA) DemoData.records else healthState.statsAllRecords,
                    isRefreshing = !BuildConfig.USE_DEMO_DATA && healthState.isRefreshing,
                    isStatsAllDataRefreshing = !BuildConfig.USE_DEMO_DATA && healthState.isStatsAllDataRefreshing,
                    importedRecordCount = healthState.importedRecordCount,
                    expectedRecordCount = healthState.expectedRecordCount,
                    isImportPartial = healthState.isImportPartial,
                    importPhase = healthState.importPhase,
                    importError = if (BuildConfig.USE_DEMO_DATA) null else healthState.errorMessage,
                    statsAllDataError = if (BuildConfig.USE_DEMO_DATA) null else healthState.statsAllDataErrorMessage,
                    totalHistoryDays = healthState.totalHistoryDays,
                    availableHistoryDays = healthState.availableHistoryDays,
                    fileWriteSupported = !BuildConfig.USE_DEMO_DATA && healthState.fileWriteSupported,
                    fileDeletionSupported = !BuildConfig.USE_DEMO_DATA && healthState.fileDeletionSupported,
                    fileImportPermissionsGranted = if (BuildConfig.USE_DEMO_DATA) {
                        null
                    } else {
                        healthState.fileImportPermissionsGranted
                    },
                    fileImportedRecordCount = healthState.fileImportedRecordCount,
                    fileOperation = healthState.fileOperation,
                    fileImportResult = healthState.fileImportResult,
                    exportPreparation = healthState.exportPreparation,
                    exportResult = healthState.exportResult,
                    fileOperationMessage = healthState.fileOperationMessage,
                    fileOperationError = healthState.fileOperationErrorMessage,
                    onRequestHealthPermissions = {
                        if (!BuildConfig.USE_DEMO_DATA) {
                            launchHealthConnectPermissions()
                        }
                    },
                    onRequestHistoryPermission = {
                        if (!BuildConfig.USE_DEMO_DATA) {
                            val permissions = healthConnect.historyPermissionRequest()
                            if (permissions.isNotEmpty()) launchHistoryPermissionRequest(permissions)
                        }
                    },
                    onInstallHealthConnect = ::openHealthConnectProviderListing,
                    onOpenHealthConnect = ::openHealthConnect,
                    onRequestStatsAllData = {
                        if (!BuildConfig.USE_DEMO_DATA) {
                            healthConnect.refreshStatsAllData()
                        }
                    },
                    onHealthDataRangeChange = { range ->
                        if (BuildConfig.USE_DEMO_DATA) {
                            appSettings.writeHealthDataRange(range)
                        } else if (healthConnect.isProviderAvailable) {
                            appSettings.writeHealthDataRange(range)
                            healthConnect.setDataRange(range)
                        }
                    },
                    onImportSleepFiles = {
                        beginSleepWriteAction(SleepWriteAction.IMPORT)
                    },
                    onDeleteOwnedSleepRecords = {
                        beginSleepWriteAction(SleepWriteAction.DELETE)
                    },
                    onPrepareSleepExport = ::beginSleepExportPreparation,
                    onCreateSleepExportDocument = { packages ->
                        if (BuildConfig.USE_DEMO_DATA || healthConnect.isProviderAvailable) {
                            pendingSleepExportPackages = packages
                            createSleepExport.launch("darkhour-health-connect-sleep-${java.time.LocalDate.now()}.json")
                        }
                    },
                    onCancelSleepExport = healthConnect::cancelSleepExport,
                    onExportImage = ::beginImageExport,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::healthConnect.isInitialized && !BuildConfig.USE_DEMO_DATA) {
            if (skipNextResumeRefresh) {
                skipNextResumeRefresh = false
            } else {
                healthConnect.refresh()
            }
            resumePermissionRequestAfterSetup?.let { request ->
                resumePermissionRequestAfterSetup = null
                launchHealthPermissionRequest(request.copy(resumedAfterSetup = true))
            }
        }
    }

    private fun beginSleepWriteAction(action: SleepWriteAction) {
        if (BuildConfig.USE_DEMO_DATA || !::healthConnect.isInitialized) return
        val actionSupported = when (action) {
            SleepWriteAction.IMPORT -> healthConnect.isFileWriteSupported
            SleepWriteAction.DELETE -> healthConnect.isFileDeletionSupported
        }
        if (
            !healthConnect.isProviderAvailable ||
            !actionSupported
        ) {
            return
        }
        lifecycleScope.launch {
            val permissions = when (action) {
                SleepWriteAction.IMPORT -> healthConnect.fileImportPermissions()
                SleepWriteAction.DELETE -> healthConnect.fileDeletionPermissions()
            }
            val grantedPermissions = healthConnect.grantedPermissions()
            val missingPermissions = permissions - grantedPermissions
            if (missingPermissions.isEmpty()) {
                runSleepWriteAction(action)
            } else if (healthConnect.isProviderAvailable) {
                pendingSleepWriteAction = action
                val missingReadPermissions = if (action == SleepWriteAction.IMPORT) {
                    healthConnect.fileImportReadPermissions() - grantedPermissions
                } else {
                    emptySet()
                }
                val missingHistoryPermissions = if (action == SleepWriteAction.IMPORT) {
                    healthConnect.fileImportHistoryPermissions() - grantedPermissions
                } else {
                    emptySet()
                }
                launchHealthPermissionRequest(
                    PendingHealthPermissionRequest(
                        permissions = when {
                            missingReadPermissions.isNotEmpty() -> missingReadPermissions
                            missingHistoryPermissions.isNotEmpty() -> missingHistoryPermissions
                            else -> missingPermissions
                        },
                        kind = when {
                            missingReadPermissions.isNotEmpty() ->
                                HealthPermissionRequestKind.FILE_IMPORT_READ
                            missingHistoryPermissions.isNotEmpty() ->
                                HealthPermissionRequestKind.FILE_IMPORT_HISTORY
                            else -> HealthPermissionRequestKind.FILE_WRITE
                        },
                    ),
                )
            }
        }
    }

    private fun runSleepWriteAction(action: SleepWriteAction) {
        when (action) {
            SleepWriteAction.IMPORT -> openSleepFiles.launch(
                sleepFileDecoderRegistry.supportedMimeTypes.toTypedArray(),
            )
            SleepWriteAction.DELETE -> healthConnect.deleteOwnedSleepRecords()
        }
    }

    private fun beginSleepExportPreparation(range: SleepExportRange) {
        if (
            BuildConfig.USE_DEMO_DATA ||
            !::healthConnect.isInitialized ||
            !healthConnect.isProviderAvailable
        ) {
            return
        }
        lifecycleScope.launch {
            val permissions = healthConnect.exportPermissions()
            if (healthConnect.hasPermissions(permissions)) {
                healthConnect.prepareSleepExport(range)
            } else {
                healthConnect.cancelSleepExport()
                pendingSleepExportRange = range
                launchHealthConnectPermissions(permissions)
            }
        }
    }

    private fun beginImageExport(
        request: ImageExportRequest,
        destination: ImageExportDestination,
    ) {
        if (!::healthConnect.isInitialized) return
        if (BuildConfig.USE_DEMO_DATA) {
            executeImageExport(request, destination)
            return
        }
        if (!healthConnect.isProviderAvailable) return
        lifecycleScope.launch {
            val permissions = healthConnect.exportPermissions()
            if (healthConnect.hasPermissions(permissions)) {
                executeImageExport(request, destination)
            } else {
                pendingImageExportRequest = request
                pendingImageExportDestination = destination
                launchHealthConnectPermissions(permissions)
            }
        }
    }

    private fun executeImageExport(
        request: ImageExportRequest,
        destination: ImageExportDestination,
    ) {
        when (destination) {
            ImageExportDestination.SAVE_FILE -> {
                pendingImageExportRequest = request
                pendingImageExportDestination = destination
                val suggestedName = suggestedImageExportFileName(
                    range = request.range,
                    includeStats = request.includeStats,
                )
                createImageExport.launch(suggestedName)
            }
            ImageExportDestination.SHARE -> {
                healthConnect.exportImageForShare(
                    request = request,
                    demoRecords = if (BuildConfig.USE_DEMO_DATA) DemoData.records else null,
                    onReadyToShare = ::launchShareImageIntent,
                )
            }
        }
    }

    private fun launchShareImageIntent(file: File) {
        runCatching {
            startActivity(buildShareImageIntent(this, file))
        }
    }

    private fun launchHealthConnectPermissions() {
        launchHealthConnectPermissions(healthConnect.requiredPermissions())
    }

    private fun launchHealthConnectPermissions(permissions: Set<String>) {
        launchHealthPermissionRequest(
            PendingHealthPermissionRequest(
                permissions = permissions,
                kind = HealthPermissionRequestKind.GENERAL,
            ),
        )
    }

    private fun launchHistoryPermissionRequest(permissions: Set<String>) {
        launchHealthPermissionRequest(
            PendingHealthPermissionRequest(
                permissions = permissions,
                kind = HealthPermissionRequestKind.HISTORY,
            ),
        )
    }

    private fun launchHealthPermissionRequest(request: PendingHealthPermissionRequest) {
        if (!::healthConnect.isInitialized || !healthConnect.isProviderAvailable) {
            if (::healthConnect.isInitialized) healthConnect.refresh()
            return
        }
        lastHealthPermissionRequest = request
        runCatching {
            when (request.kind) {
                HealthPermissionRequestKind.GENERAL,
                HealthPermissionRequestKind.HISTORY,
                HealthPermissionRequestKind.FILE_IMPORT_READ,
                HealthPermissionRequestKind.FILE_IMPORT_HISTORY,
                ->
                    requestHealthPermissions.launch(request.permissions)
                HealthPermissionRequestKind.FILE_WRITE ->
                    requestSleepFilePermissions.launch(request.permissions)
            }
        }.onFailure {
            lastHealthPermissionRequest = null
            when (request.kind) {
                HealthPermissionRequestKind.GENERAL -> {
                    pendingSleepExportRange = null
                    pendingImageExportRequest = null
                    pendingImageExportDestination = null
                }
                HealthPermissionRequestKind.HISTORY -> Unit
                HealthPermissionRequestKind.FILE_IMPORT_READ,
                HealthPermissionRequestKind.FILE_IMPORT_HISTORY -> {
                    pendingSleepWriteAction = null
                }
                HealthPermissionRequestKind.FILE_WRITE -> pendingSleepWriteAction = null
            }
            healthConnect.refresh()
        }
    }

    private fun openHealthConnectProviderListing() {
        val providerPackageName = getString(R.string.health_connect_provider_package_name)
        val marketUri = Uri.parse("market://details?id=$providerPackageName")
        val webUri = Uri.parse(
            "https://play.google.com/store/apps/details?id=$providerPackageName",
        )
        val marketIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
            setPackage(getString(R.string.google_play_package_name))
        }
        if (runCatching { startActivity(marketIntent) }.isFailure) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
        }
    }

    private fun openHealthConnect() {
        val providerPackageName = getString(R.string.health_connect_provider_package_name)
        val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).apply {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                setPackage(providerPackageName)
            }
        }
        if (runCatching { startActivity(intent) }.isSuccess) {
            resumePermissionRequestAfterSetup = lastHealthPermissionRequest
            healthConnect.clearSetupRequired()
        } else {
            openHealthConnectProviderListing()
        }
    }

    private fun applyEdgeToEdgeForTheme(darkTheme: Boolean) {
        val barStyle = if (darkTheme) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle,
        )
    }
}

private enum class SleepWriteAction {
    IMPORT,
    DELETE,
}

private data class PendingHealthPermissionRequest(
    val permissions: Set<String>,
    val kind: HealthPermissionRequestKind,
    val resumedAfterSetup: Boolean = false,
)

private enum class HealthPermissionRequestKind {
    GENERAL,
    HISTORY,
    FILE_IMPORT_READ,
    FILE_IMPORT_HISTORY,
    FILE_WRITE,
}

internal class HealthConnectHostViewModel : ViewModel() {
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: HealthConnectDataController? = null

    fun getOrCreateController(
        context: android.content.Context,
        initialDataRange: HealthDataRange,
        initialImportDuration: java.time.Duration,
        allowLegacyFileImport: Boolean,
    ): HealthConnectDataController = controller ?: HealthConnectDataController(
        context = context,
        scope = controllerScope,
        initialDataRange = initialDataRange,
        initialImportDuration = initialImportDuration,
        allowLegacyFileImport = allowLegacyFileImport,
    ).also { controller = it }

    override fun onCleared() {
        controllerScope.cancel()
    }
}

