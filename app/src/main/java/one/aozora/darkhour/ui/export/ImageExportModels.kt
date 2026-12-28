package one.aozora.darkhour.ui.export

import androidx.compose.runtime.Immutable
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.AppSettings
import java.time.LocalDate

internal const val DEFAULT_EXPORT_FORECAST_DAYS: Int = 2

enum class ImageExportDestination {
    SAVE_FILE,
    SHARE,
}

@Immutable
data class ImageExportRequest(
    val range: SleepExportRange,
    val includeStats: Boolean,
    val includeForecast: Boolean,
    val includeSchedule: Boolean,
    val darkTheme: Boolean,
    val appVersionLabel: String,
    val use24HourTime: Boolean,
    val settings: AppSettings,
    val displayOptions: ActogramDisplayOptions,
    val scheduleEntries: List<ScheduleEntry>,
    val widthDp: Float = ImageExportLayoutDefaults.WidthDp,
    val rowHeightDp: Float = displayOptions.rowHeightDp,
    val doublePlot: Boolean = displayOptions.doublePlot,
)

@Immutable
data class ImageExportResult(
    val widthPx: Int,
    val heightPx: Int,
    val recordCount: Int,
    val includesStats: Boolean,
    val destination: ImageExportDestination,
) {
    fun summaryText(): String {
        val verb = when (destination) {
            ImageExportDestination.SAVE_FILE -> "Exported"
            ImageExportDestination.SHARE -> "Prepared"
        }
        val scope = if (includesStats) "actogram and stats" else "actogram"
        val recordsLabel = if (recordCount == 1) "1 sleep record" else "$recordCount sleep records"
        return "$verb $scope PNG (${widthPx}×${heightPx} px, $recordsLabel)"
    }
}

internal fun suggestedImageExportFileName(
    range: SleepExportRange,
    includeStats: Boolean,
    today: LocalDate = LocalDate.now(range.zoneId),
): String {
    val kind = if (includeStats) "actogram-stats" else "actogram"
    val suffix = if (range.startDate == LocalDate.ofEpochDay(0)) {
        "all-to-${range.endDate}"
    } else if (range.startDate == range.endDate) {
        range.startDate.toString()
    } else {
        "${range.startDate}-to-${range.endDate}"
    }
    return "darkhour-$kind-${suffix.ifBlank { today.toString() }}.png"
}
