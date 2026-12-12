package one.aozora.darkhour.data

import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Instant

internal fun HealthConnectClient.historyPermissionState(
    grantedPermissions: Set<String>,
): HistoryPermissionState = historyPermissionState(
    grantedPermissions = grantedPermissions,
    featureAvailable = features.getFeatureStatus(
        HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY,
    ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE,
)

internal fun historyPermissionState(
    grantedPermissions: Set<String>,
    featureAvailable: Boolean,
): HistoryPermissionState = when {
    HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grantedPermissions ->
        HistoryPermissionState.GRANTED
    featureAvailable -> HistoryPermissionState.AVAILABLE_NOT_GRANTED
    else -> HistoryPermissionState.UNAVAILABLE
}

/**
 * Health Connect transports instant bounds as epoch milliseconds. [Instant.MAX] cannot be
 * represented by a [Long] in that form and causes `long overflow` before the provider is called.
 */
internal val MAX_HEALTH_CONNECT_EPOCH_MILLI_INSTANT: Instant =
    Instant.ofEpochMilli(Long.MAX_VALUE)

internal fun isLegacyDirectFileImportSupported(
    allowLegacyFileImport: Boolean,
    sdkInt: Int,
): Boolean = allowLegacyFileImport &&
    sdkInt in Build.VERSION_CODES.P until Build.VERSION_CODES.UPSIDE_DOWN_CAKE

internal data class SleepFileCapabilities(
    val importSupported: Boolean,
    val deletionSupported: Boolean,
    val usesLegacyDirectImport: Boolean,
    val importRequiresHistoryPermission: Boolean,
)

internal fun sleepFileCapabilities(
    sdkInt: Int,
    historyPermissionState: HistoryPermissionState,
    allowLegacyFileImport: Boolean,
): SleepFileCapabilities {
    if (historyPermissionState != HistoryPermissionState.UNAVAILABLE) {
        return SleepFileCapabilities(
            importSupported = true,
            deletionSupported = true,
            usesLegacyDirectImport = false,
            importRequiresHistoryPermission =
                sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        )
    }
    val legacyDirectImport = isLegacyDirectFileImportSupported(
        allowLegacyFileImport = allowLegacyFileImport,
        sdkInt = sdkInt,
    )
    return SleepFileCapabilities(
        importSupported = legacyDirectImport,
        deletionSupported = false,
        usesLegacyDirectImport = legacyDirectImport,
        importRequiresHistoryPermission = false,
    )
}

internal fun sleepFileImportPermissions(
    capabilities: SleepFileCapabilities,
): Set<String> = buildSet {
    if (!capabilities.usesLegacyDirectImport) {
        add(HealthPermission.getReadPermission(SleepSessionRecord::class))
    }
    add(HealthPermission.getWritePermission(SleepSessionRecord::class))
    if (capabilities.importRequiresHistoryPermission) {
        add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
    }
}
