package one.aozora.darkhour.ui.settings

import android.os.Build
import one.aozora.darkhour.data.HealthConnectFileOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SettingsSectionsTest {
    @Test
    fun themeModeResolvesDarkThemeCorrectly() {
        assertTrue(ThemeMode.SYSTEM.isDarkTheme(systemInDarkTheme = true))
        assertFalse(ThemeMode.SYSTEM.isDarkTheme(systemInDarkTheme = false))
        assertFalse(ThemeMode.LIGHT.isDarkTheme(systemInDarkTheme = true))
        assertFalse(ThemeMode.LIGHT.isDarkTheme(systemInDarkTheme = false))
        assertTrue(ThemeMode.DARK.isDarkTheme(systemInDarkTheme = true))
        assertTrue(ThemeMode.DARK.isDarkTheme(systemInDarkTheme = false))
    }
    @Test
    fun healthDataRangeOptionsUseCompactControlLabels() {
        assertEquals(
            listOf("30 days", "Custom", "All"),
            HealthDataRangeOptions.map { it.compactLabel },
        )
        assertEquals(
            listOf("Last 30 days", "Custom", "All available"),
            HealthDataRangeOptions.map { it.label },
        )
    }

    @Test
    fun exportProgressIsAvailableWithoutFileImportSupport() {
        assertEquals(
            "Preparing sleep export…",
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.PREPARING_EXPORT,
                fileWriteSupported = false,
            ),
        )
        assertEquals(
            "Exporting sleep records…",
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.EXPORTING,
                fileWriteSupported = false,
            ),
        )
        assertEquals(
            "Exporting image…",
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.EXPORTING_IMAGE,
                fileWriteSupported = false,
            ),
        )
    }

    @Test
    fun importProgressRequiresFileImportSupport() {
        assertNull(
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.IMPORTING,
                fileWriteSupported = false,
            ),
        )
        assertEquals(
            "Importing sleep files…",
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.IMPORTING,
                fileWriteSupported = true,
            ),
        )
    }

    @Test
    fun idleHasNoProgressLabel() {
        assertNull(
            fileOperationProgressLabel(
                operation = HealthConnectFileOperation.IDLE,
                fileWriteSupported = true,
            ),
        )
    }

    @Test
    fun missingImportPermissionsExplainTheDialogSequence() {
        assertEquals(
            "Import requires sleep read, past-data, and sleep write access. Permissions will " +
                "be requested before import.",
            fileImportPermissionNotice(
                permissionsGranted = false,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                usesLegacyDirectImport = false,
            ),
        )
        assertEquals(
            "Import requires sleep read and sleep write access. Permissions will be requested " +
                "before import.",
            fileImportPermissionNotice(
                permissionsGranted = false,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                usesLegacyDirectImport = false,
            ),
        )
        assertEquals(
            "Import requires sleep write access. Permission will be requested before import.",
            fileImportPermissionNotice(
                permissionsGranted = false,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                usesLegacyDirectImport = true,
            ),
        )
        assertNull(
            fileImportPermissionNotice(
                permissionsGranted = true,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                usesLegacyDirectImport = false,
            ),
        )
    }

    @Test
    fun unavailableHistoryCapabilitySuggestsTheApplicableUpdate() {
        assertEquals(
            "Import requires past data access missing in the current Health Connect provider. " +
                "Updating the Health Connect app may enable it.",
            fileImportUnsupportedMessage(Build.VERSION_CODES.TIRAMISU),
        )
        assertEquals(
            "Import requires past data access missing in the current Health Connect provider. " +
                "A Google Play system update may enable it.",
            fileImportUnsupportedMessage(Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
        )
    }

    @Test
    fun imageExportRangePresetDefaultsTo180DaysAndMatchesSelectedDates() {
        assertEquals(ImageExportRangePreset.DAYS_180, ImageExportSettings().rangePreset)
        val today = LocalDate.of(2026, 12, 28)

        assertEquals(
            ImageExportRangePreset.DAYS_30,
            resolveMatchingImageExportPreset(today.minusDays(29), today, today, customDays = 90),
        )
        assertEquals(
            ImageExportRangePreset.CUSTOM_APP_RANGE,
            resolveMatchingImageExportPreset(today.minusDays(89), today, today, customDays = 90),
        )
        assertEquals(
            ImageExportRangePreset.DAYS_180,
            resolveMatchingImageExportPreset(today.minusDays(179), today, today, customDays = 90),
        )
        assertEquals(
            ImageExportRangePreset.ONE_YEAR,
            resolveMatchingImageExportPreset(today.minusYears(1).plusDays(1), today, today, customDays = 90),
        )
        assertEquals(
            ImageExportRangePreset.ALL_AVAILABLE,
            resolveMatchingImageExportPreset(LocalDate.ofEpochDay(0), today, today, customDays = 90),
        )
        assertNull(
            resolveMatchingImageExportPreset(today.minusDays(45), today, today, customDays = 90),
        )
        assertNull(
            resolveMatchingImageExportPreset(today.minusDays(179), today.minusDays(1), today, customDays = 90),
        )
    }
}
