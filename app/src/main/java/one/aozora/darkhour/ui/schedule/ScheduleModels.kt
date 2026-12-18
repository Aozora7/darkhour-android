package one.aozora.darkhour.ui.schedule

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@Immutable
data class ScheduleDateRange(
    val start: LocalDate,
    val end: LocalDate = start,
) : Comparable<ScheduleDateRange> {
    init {
        require(!end.isBefore(start)) {
            "ScheduleDateRange end ($end) must not be before start ($start)"
        }
    }

    val isSingleDate: Boolean get() = start == end

    operator fun contains(date: LocalDate): Boolean =
        !date.isBefore(start) && !date.isAfter(end)

    override fun compareTo(other: ScheduleDateRange): Int =
        compareValuesBy(this, other, ScheduleDateRange::start, ScheduleDateRange::end)
}

fun scheduleDateRangeOf(
    first: LocalDate,
    second: LocalDate = first,
): ScheduleDateRange = if (second.isBefore(first)) {
    ScheduleDateRange(second, first)
} else {
    ScheduleDateRange(first, second)
}

fun normalizeScheduleExclusions(exclusions: Iterable<ScheduleDateRange>): List<ScheduleDateRange> {
    val sorted = exclusions.sorted()
    if (sorted.isEmpty()) return emptyList()
    val merged = ArrayList<ScheduleDateRange>(sorted.size)
    for (next in sorted) {
        val current = merged.lastOrNull()
        if (current == null || next.start.isAfter(current.end)) {
            merged += next
        } else {
            merged[merged.lastIndex] = ScheduleDateRange(current.start, maxOf(current.end, next.end))
        }
    }
    return merged
}

@Immutable
data class ScheduleEntry(
    val id: Long,
    val label: String,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val daysOfWeek: Set<DayOfWeek> = emptySet(),
    val date: LocalDate? = null,
    val color: Long = DEFAULT_SCHEDULE_COLOR,
    val enabled: Boolean = true,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val exclusions: List<ScheduleDateRange> = emptyList(),
) {
    val isWeekly: Boolean get() = daysOfWeek.isNotEmpty()

    val hasDateConstraints: Boolean
        get() = isWeekly && (startDate != null || endDate != null || exclusions.isNotEmpty())

    fun appliesOn(occurrenceStartDate: LocalDate): Boolean {
        if (!enabled) return false
        if (!isWeekly) return date == occurrenceStartDate
        if (occurrenceStartDate.dayOfWeek !in daysOfWeek) return false
        if (startDate != null && occurrenceStartDate.isBefore(startDate)) return false
        if (endDate != null && occurrenceStartDate.isAfter(endDate)) return false
        return exclusions.none { occurrenceStartDate in it }
    }
}

const val DEFAULT_SCHEDULE_COLOR: Long = 0xFF34C759

