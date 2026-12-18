package one.aozora.darkhour.ui.schedule

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal fun ScheduleEntry.recurrenceLabel(
    locale: Locale,
    useIsoDateTime: Boolean = false,
): String {
    date?.let { return formatScheduleDate(it, locale, useIsoDateTime) }
    val ordered = DayOfWeek.entries.filter { it in daysOfWeek }
    if (ordered.size == 7) return "Every day"
    return ordered.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
}

internal fun formatScheduleDate(
    date: LocalDate,
    locale: Locale,
    useIsoDateTime: Boolean = false,
): String = if (useIsoDateTime) {
    date.format(DateTimeFormatter.ISO_LOCAL_DATE)
} else {
    date.format(scheduleDateFormatter(locale))
}

internal fun formatScheduleDateRange(
    range: ScheduleDateRange,
    locale: Locale,
    useIsoDateTime: Boolean = false,
): String = if (range.isSingleDate) {
    formatScheduleDate(range.start, locale, useIsoDateTime)
} else {
    "${formatScheduleDate(range.start, locale, useIsoDateTime)} – ${formatScheduleDate(range.end, locale, useIsoDateTime)}"
}

internal fun ScheduleEntry.dateConstraintsLabel(
    locale: Locale,
    useIsoDateTime: Boolean = false,
): String? {
    if (!hasDateConstraints) return null
    val boundsPart = when {
        startDate != null && endDate != null -> if (startDate == endDate) {
            "On ${formatScheduleDate(startDate, locale, useIsoDateTime)}"
        } else {
            "${formatScheduleDate(startDate, locale, useIsoDateTime)} – ${formatScheduleDate(endDate, locale, useIsoDateTime)}"
        }
        startDate != null -> "From ${formatScheduleDate(startDate, locale, useIsoDateTime)}"
        endDate != null -> "Until ${formatScheduleDate(endDate, locale, useIsoDateTime)}"
        else -> null
    }
    val exclusionsPart = when (exclusions.size) {
        0 -> null
        1 -> "Except ${formatScheduleDateRange(exclusions.single(), locale, useIsoDateTime)}"
        else -> "${exclusions.size} exclusions"
    }
    return listOfNotNull(boundsPart, exclusionsPart).joinToString(" · ")
}

internal fun formatScheduleTime(time: LocalTime, use24HourTime: Boolean): String =
    time.format(DateTimeFormatter.ofPattern(if (use24HourTime) "HH:mm" else "h:mm a"))

internal fun scheduleDateFormatter(locale: Locale): DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", locale)

internal val ScheduleWeekdays = setOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
)

internal val ScheduleWeekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

internal val ScheduleEveryDay = DayOfWeek.entries.toSet()

internal val ScheduleColors = listOf(
    DEFAULT_SCHEDULE_COLOR,
    0xFF20E0B8,
    0xFF3FA9F5,
    0xFFFFC533,
    0xFFFF6FAE,
    0xFFB794FF,
)

internal fun scheduleColorName(color: Long): String = when (color) {
    DEFAULT_SCHEDULE_COLOR -> "Green"
    0xFF20E0B8L -> "Teal"
    0xFF3FA9F5L -> "Blue"
    0xFFFFC533L -> "Amber"
    0xFFFF6FAEL -> "Pink"
    0xFFB794FFL -> "Purple"
    else -> "Schedule color"
}
