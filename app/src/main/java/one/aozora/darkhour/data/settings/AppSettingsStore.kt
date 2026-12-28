package one.aozora.darkhour.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.data.HealthDataRange
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.schedule.ScheduleDateRange
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.schedule.normalizeScheduleExclusions
import one.aozora.darkhour.ui.settings.AppSettings
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightSettings
import one.aozora.darkhour.ui.settings.ImageExportSettings
import one.aozora.darkhour.ui.settings.MAX_FORECAST_DAYS
import one.aozora.darkhour.ui.settings.MAX_IMAGE_EXPORT_ROW_HEIGHT_DP
import one.aozora.darkhour.ui.settings.MIN_IMAGE_EXPORT_ROW_HEIGHT_DP
import one.aozora.darkhour.ui.settings.PeriodogramRangeSelection
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class AppSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun read(): AppSettings = preferences.readAppSettings()

    fun readDisplayOptions(): ActogramDisplayOptions = preferences.readActogramDisplayOptions()

    fun readScheduleEntries(): List<ScheduleEntry> = preferences.readScheduleEntries()

    fun readHealthDataRange(): HealthDataRange = preferences.readHealthDataRange()

    fun write(settings: AppSettings) {
        preferences.edit {
            putString(
                CIRCADIAN_ALGORITHM_ID_KEY,
                CircadianAlgorithmRegistry.algorithm(settings.circadianAlgorithmId).id,
            )
                .putBoolean(INCLUDE_NAPS_KEY, settings.includeNaps)
                .putInt(FORECAST_DAYS_KEY, settings.forecastDays.coerceIn(0, MAX_FORECAST_DAYS))
                .putBoolean(USE_ISO_DATE_TIME_KEY, settings.useIsoDateTime)
                .putString(THEME_MODE_KEY, settings.themeMode.name)
                .putBoolean(
                    HISTORY_ACCESS_CALLOUT_DISMISSED_KEY,
                    settings.historyAccessCalloutDismissed,
                )
                .putBoolean(STATS_USE_ALL_DATA_KEY, settings.statsUseAllData)
            if (settings.selectedTauYears == null) {
                remove(SELECTED_TAU_YEARS_KEY)
            } else {
                putStringSet(
                    SELECTED_TAU_YEARS_KEY,
                    settings.selectedTauYears.map(Int::toString).toSet(),
                )
            }
            settings.periodogramRange.newestMonth?.let {
                putString(PERIODOGRAM_NEWEST_MONTH_KEY, it.toString())
            } ?: remove(PERIODOGRAM_NEWEST_MONTH_KEY)
            settings.periodogramRange.oldestMonth?.let {
                putString(PERIODOGRAM_OLDEST_MONTH_KEY, it.toString())
            } ?: remove(PERIODOGRAM_OLDEST_MONTH_KEY)
            putString(DAY_HIGHLIGHT_MODE_KEY, settings.dayHighlights.mode.name)
            putString(
                DAY_HIGHLIGHT_CUSTOM_COLORS_KEY,
                settings.dayHighlights.customColors.serializeDayHighlightColors(),
            )
            putFloat(
                IMAGE_EXPORT_ROW_HEIGHT_DP_KEY,
                settings.imageExport.rowHeightDp.coerceIn(
                    MIN_IMAGE_EXPORT_ROW_HEIGHT_DP,
                    MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
                ),
            )
            putString(IMAGE_EXPORT_WIDTH_KEY, settings.imageExport.width.name)
            putString(IMAGE_EXPORT_RANGE_PRESET_KEY, settings.imageExport.rangePreset.name)
            putBoolean(IMAGE_EXPORT_INCLUDE_STATS_KEY, settings.imageExport.includeStats)
            settings.imageExport.includeForecast?.let {
                putBoolean(IMAGE_EXPORT_INCLUDE_FORECAST_KEY, it)
            } ?: remove(IMAGE_EXPORT_INCLUDE_FORECAST_KEY)
            settings.imageExport.includeSchedule?.let {
                putBoolean(IMAGE_EXPORT_INCLUDE_SCHEDULE_KEY, it)
            } ?: remove(IMAGE_EXPORT_INCLUDE_SCHEDULE_KEY)
            settings.imageExport.doublePlot?.let {
                putBoolean(IMAGE_EXPORT_DOUBLE_PLOT_KEY, it)
            } ?: remove(IMAGE_EXPORT_DOUBLE_PLOT_KEY)
        }
    }

    fun writeDisplayOptions(options: ActogramDisplayOptions) {
        preferences.edit {
            putFloat(ROW_HEIGHT_DP_KEY, options.rowHeightDp.coerceIn(12f, 60f))
                .putBoolean(DOUBLE_PLOT_KEY, options.doublePlot)
                .putBoolean(SHOW_DATE_LABELS_KEY, options.showDateLabels)
                .putBoolean(SHOW_CIRCADIAN_OVERLAY_KEY, options.showCircadianOverlay)
                .putBoolean(SHOW_SCHEDULE_KEY, options.showSchedule)
                .putString(COLOR_MODE_KEY, options.colorMode.name)
                .putString(TIME_SCALE_KEY, options.timeScale.name)
                .putFloat(CUSTOM_HOURS_KEY, options.customHours.coerceIn(22f, 28f))
                .putString(ORDER_KEY, options.order.name)
        }
    }

    fun writeScheduleEntries(entries: List<ScheduleEntry>) {
        preferences.edit {
            putString(SCHEDULE_ENTRIES_KEY, entries.joinToString("\n") { it.serialize() })
        }
    }

    fun writeHealthDataRange(range: HealthDataRange) {
        preferences.edit {
            when (range) {
                HealthDataRange.DefaultPeriod -> putString(
                    HEALTH_DATA_RANGE_OPTION_KEY,
                    HEALTH_DATA_RANGE_DEFAULT,
                )
                HealthDataRange.EntireHistory -> putString(
                    HEALTH_DATA_RANGE_OPTION_KEY,
                    HEALTH_DATA_RANGE_HISTORY,
                )
                is HealthDataRange.Custom -> {
                    putString(HEALTH_DATA_RANGE_OPTION_KEY, HEALTH_DATA_RANGE_CUSTOM)
                    putInt(
                        HEALTH_DATA_RANGE_DAYS_KEY,
                        range.days.coerceAtLeast(HealthDataRange.MINIMUM_CUSTOM_DAYS),
                    )
                }
            }
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "app_settings"
    }
}

private const val CIRCADIAN_ALGORITHM_ID_KEY = "circadian_algorithm_id"
private const val INCLUDE_NAPS_KEY = "include_naps"
private const val FORECAST_DAYS_KEY = "forecast_days"
private const val USE_ISO_DATE_TIME_KEY = "use_iso_date_time"
private const val THEME_MODE_KEY = "theme_mode"
private const val HISTORY_ACCESS_CALLOUT_DISMISSED_KEY = "history_access_callout_dismissed"
private const val STATS_USE_ALL_DATA_KEY = "stats_use_all_data"
private const val SELECTED_TAU_YEARS_KEY = "stats_selected_tau_years"
private const val PERIODOGRAM_NEWEST_MONTH_KEY = "stats_periodogram_newest_month"
private const val PERIODOGRAM_OLDEST_MONTH_KEY = "stats_periodogram_oldest_month"
private const val DAY_HIGHLIGHT_MODE_KEY = "actogram_day_highlight_mode"
private const val DAY_HIGHLIGHT_CUSTOM_COLORS_KEY = "actogram_day_highlight_custom_colors"
private const val IMAGE_EXPORT_ROW_HEIGHT_DP_KEY = "image_export_row_height_dp"
private const val IMAGE_EXPORT_WIDTH_KEY = "image_export_width"
private const val IMAGE_EXPORT_RANGE_PRESET_KEY = "image_export_range_preset"
private const val IMAGE_EXPORT_INCLUDE_STATS_KEY = "image_export_include_stats"
private const val IMAGE_EXPORT_INCLUDE_FORECAST_KEY = "image_export_include_forecast"
private const val IMAGE_EXPORT_INCLUDE_SCHEDULE_KEY = "image_export_include_schedule"
private const val IMAGE_EXPORT_DOUBLE_PLOT_KEY = "image_export_double_plot"
private const val ROW_HEIGHT_DP_KEY = "actogram_row_height_dp"
private const val DOUBLE_PLOT_KEY = "actogram_double_plot"
private const val SHOW_DATE_LABELS_KEY = "actogram_show_date_labels"
private const val SHOW_CIRCADIAN_OVERLAY_KEY = "actogram_show_circadian_overlay"
private const val SHOW_SCHEDULE_KEY = "actogram_show_schedule"
private const val COLOR_MODE_KEY = "actogram_color_mode"
private const val TIME_SCALE_KEY = "actogram_time_scale"
private const val CUSTOM_HOURS_KEY = "actogram_custom_hours"
private const val ORDER_KEY = "actogram_order"
private const val SCHEDULE_ENTRIES_KEY = "schedule_entries"
private const val HEALTH_DATA_RANGE_OPTION_KEY = "health_data_range_option"
private const val HEALTH_DATA_RANGE_DAYS_KEY = "health_data_range_days"
private const val HEALTH_DATA_RANGE_DEFAULT = "default"
private const val HEALTH_DATA_RANGE_CUSTOM = "custom"
private const val HEALTH_DATA_RANGE_HISTORY = "history"

private fun SharedPreferences.readAppSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        circadianAlgorithmId = CircadianAlgorithmRegistry.algorithm(
            getString(CIRCADIAN_ALGORITHM_ID_KEY, defaults.circadianAlgorithmId)
                ?: defaults.circadianAlgorithmId,
        ).id,
        includeNaps = getBoolean(INCLUDE_NAPS_KEY, defaults.includeNaps),
        forecastDays = getInt(FORECAST_DAYS_KEY, defaults.forecastDays).coerceIn(0, MAX_FORECAST_DAYS),
        useIsoDateTime = getBoolean(USE_ISO_DATE_TIME_KEY, defaults.useIsoDateTime),
        themeMode = getEnum(THEME_MODE_KEY, defaults.themeMode),
        historyAccessCalloutDismissed = getBoolean(
            HISTORY_ACCESS_CALLOUT_DISMISSED_KEY,
            defaults.historyAccessCalloutDismissed,
        ),
        statsUseAllData = getBoolean(STATS_USE_ALL_DATA_KEY, defaults.statsUseAllData),
        selectedTauYears = if (contains(SELECTED_TAU_YEARS_KEY)) {
            getStringSet(SELECTED_TAU_YEARS_KEY, emptySet())
                .orEmpty()
                .mapNotNull(String::toIntOrNull)
                .toSet()
        } else {
            defaults.selectedTauYears
        },
        periodogramRange = PeriodogramRangeSelection(
            newestMonth = getString(PERIODOGRAM_NEWEST_MONTH_KEY, null)?.toYearMonthOrNull(),
            oldestMonth = getString(PERIODOGRAM_OLDEST_MONTH_KEY, null)?.toYearMonthOrNull(),
        ),
        dayHighlights = DayOfWeekHighlightSettings(
            mode = getEnum(DAY_HIGHLIGHT_MODE_KEY, defaults.dayHighlights.mode),
            customColors = if (contains(DAY_HIGHLIGHT_CUSTOM_COLORS_KEY)) {
                getString(DAY_HIGHLIGHT_CUSTOM_COLORS_KEY, null)
                    ?.deserializeDayHighlightColors()
                    ?: emptyMap()
            } else {
                defaults.dayHighlights.customColors
            },
        ),
        imageExport = ImageExportSettings(
            rowHeightDp = getFloat(
                IMAGE_EXPORT_ROW_HEIGHT_DP_KEY,
                defaults.imageExport.rowHeightDp,
            ).coerceIn(MIN_IMAGE_EXPORT_ROW_HEIGHT_DP, MAX_IMAGE_EXPORT_ROW_HEIGHT_DP),
            width = getEnum(IMAGE_EXPORT_WIDTH_KEY, defaults.imageExport.width),
            rangePreset = getEnum(IMAGE_EXPORT_RANGE_PRESET_KEY, defaults.imageExport.rangePreset),
            includeStats = getBoolean(
                IMAGE_EXPORT_INCLUDE_STATS_KEY,
                defaults.imageExport.includeStats,
            ),
            includeForecast = if (contains(IMAGE_EXPORT_INCLUDE_FORECAST_KEY)) {
                getBoolean(IMAGE_EXPORT_INCLUDE_FORECAST_KEY, false)
            } else {
                defaults.imageExport.includeForecast
            },
            includeSchedule = if (contains(IMAGE_EXPORT_INCLUDE_SCHEDULE_KEY)) {
                getBoolean(IMAGE_EXPORT_INCLUDE_SCHEDULE_KEY, false)
            } else {
                defaults.imageExport.includeSchedule
            },
            doublePlot = if (contains(IMAGE_EXPORT_DOUBLE_PLOT_KEY)) {
                getBoolean(IMAGE_EXPORT_DOUBLE_PLOT_KEY, false)
            } else {
                defaults.imageExport.doublePlot
            },
        ),
    )
}

internal fun Map<DayOfWeek, Long>.serializeDayHighlightColors(): String =
    entries
        .sortedBy { it.key.value }
        .joinToString(",") { (day, color) ->
            "${day.value}:${(color and 0xFFFFFFFFL).toString(16)}"
        }

internal fun String.deserializeDayHighlightColors(): Map<DayOfWeek, Long> {
    if (isBlank()) return emptyMap()
    val result = LinkedHashMap<DayOfWeek, Long>()
    split(",").forEach { token ->
        val parts = token.trim().split(":")
        if (parts.size != 2) return@forEach
        runCatching {
            val day = DayOfWeek.of(parts[0].toInt())
            val color = parts[1].toLong(16) and 0xFFFFFFFFL
            result[day] = color
        }
    }
    return result
}

private fun String.toYearMonthOrNull(): YearMonth? = runCatching(YearMonth::parse).getOrNull()

private fun SharedPreferences.readActogramDisplayOptions(): ActogramDisplayOptions {
    val defaults = ActogramDisplayOptions()
    return ActogramDisplayOptions(
        rowHeightDp = getFloat(ROW_HEIGHT_DP_KEY, defaults.rowHeightDp).coerceIn(12f, 60f),
        doublePlot = getBoolean(DOUBLE_PLOT_KEY, defaults.doublePlot),
        showDateLabels = getBoolean(SHOW_DATE_LABELS_KEY, defaults.showDateLabels),
        showCircadianOverlay = getBoolean(
            SHOW_CIRCADIAN_OVERLAY_KEY,
            defaults.showCircadianOverlay,
        ),
        showSchedule = getBoolean(SHOW_SCHEDULE_KEY, defaults.showSchedule),
        colorMode = getEnum(COLOR_MODE_KEY, defaults.colorMode),
        timeScale = getEnum(TIME_SCALE_KEY, defaults.timeScale),
        customHours = getFloat(CUSTOM_HOURS_KEY, defaults.customHours).coerceIn(22f, 28f),
        order = getEnum(ORDER_KEY, defaults.order),
    )
}

private fun SharedPreferences.readScheduleEntries(): List<ScheduleEntry> =
    getString(SCHEDULE_ENTRIES_KEY, null)
        ?.lineSequence()
        ?.mapNotNull { it.deserializeScheduleEntry() }
        ?.toList()
        ?: emptyList()

private fun SharedPreferences.readHealthDataRange(): HealthDataRange =
    when (getString(HEALTH_DATA_RANGE_OPTION_KEY, HEALTH_DATA_RANGE_DEFAULT)) {
        HEALTH_DATA_RANGE_CUSTOM -> HealthDataRange.custom(
            getInt(HEALTH_DATA_RANGE_DAYS_KEY, HealthDataRange.DEFAULT_CUSTOM_DAYS),
        )
        HEALTH_DATA_RANGE_HISTORY -> HealthDataRange.ENTIRE_HISTORY
        else -> HealthDataRange.DEFAULT_PERIOD
    }

internal fun ScheduleEntry.serialize(): String {
    val base = listOf(
        id.toString(),
        label.encodeScheduleField(),
        startTime.toString(),
        endTime.toString(),
        daysOfWeek.map { it.value }.sorted().joinToString(","),
        date?.toString().orEmpty(),
        color.toString(16),
        enabled.toString(),
    )
    val fields = if (hasDateConstraints) {
        base + listOf(
            startDate?.toString().orEmpty(),
            endDate?.toString().orEmpty(),
            normalizeScheduleExclusions(exclusions).joinToString(",") { range ->
                if (range.isSingleDate) range.start.toString() else "${range.start}..${range.end}"
            },
        )
    } else {
        base
    }
    return fields.joinToString("|")
}

internal fun String.deserializeScheduleEntry(): ScheduleEntry? {
    val parts = split("|")
    if (parts.size != 8 && parts.size != 11) return null
    return runCatching {
        val daysOfWeek = parts[4]
            .split(",")
            .filter { it.isNotBlank() }
            .map { DayOfWeek.of(it.toInt()) }
            .toSet()
        val isWeekly = daysOfWeek.isNotEmpty()
        val startDate = if (parts.size == 11) {
            parts[8].takeIf { it.isNotBlank() }?.let(LocalDate::parse)
        } else {
            null
        }
        val endDate = if (parts.size == 11) {
            parts[9].takeIf { it.isNotBlank() }?.let(LocalDate::parse)
        } else {
            null
        }
        val exclusions = if (parts.size == 11) {
            parts[10].deserializeScheduleExclusions()
        } else {
            emptyList()
        }
        ScheduleEntry(
            id = parts[0].toLong(),
            label = parts[1].decodeScheduleField(),
            startTime = LocalTime.parse(parts[2]),
            endTime = LocalTime.parse(parts[3]),
            daysOfWeek = daysOfWeek,
            date = parts[5].takeIf { it.isNotBlank() }?.let(LocalDate::parse),
            color = parts[6].toLong(16),
            enabled = parts[7].toBooleanStrictOrNull() ?: true,
            startDate = if (isWeekly) startDate else null,
            endDate = if (isWeekly) endDate else null,
            exclusions = if (isWeekly) exclusions else emptyList(),
        )
    }.getOrNull()?.takeIf { entry ->
        (entry.daysOfWeek.isNotEmpty() xor (entry.date != null)) &&
            (entry.startDate == null || entry.endDate == null || !entry.endDate.isBefore(entry.startDate))
    }
}

private fun String.deserializeScheduleExclusions(): List<ScheduleDateRange> {
    if (isBlank()) return emptyList()
    val ranges = split(",").map { token ->
        require(token.isNotBlank()) { "Blank exclusion token" }
        if (".." in token) {
            val bounds = token.split("..")
            require(bounds.size == 2) { "Invalid exclusion range: $token" }
            ScheduleDateRange(
                start = LocalDate.parse(bounds[0]),
                end = LocalDate.parse(bounds[1]),
            )
        } else {
            ScheduleDateRange(LocalDate.parse(token))
        }
    }
    return normalizeScheduleExclusions(ranges)
}

private fun String.encodeScheduleField(): String =
    replace("%", "%25").replace("|", "%7C").replace("\n", "%0A")

private fun String.decodeScheduleField(): String =
    replace("%0A", "\n").replace("%7C", "|").replace("%25", "%")

private inline fun <reified T : Enum<T>> SharedPreferences.getEnum(
    key: String,
    defaultValue: T,
): T = getString(key, null)
    ?.let { saved -> enumValues<T>().firstOrNull { it.name == saved } }
    ?: defaultValue
