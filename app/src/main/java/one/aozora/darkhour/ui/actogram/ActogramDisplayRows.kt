package one.aozora.darkhour.ui.actogram

import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToLong

data class ActogramLegendItem(
    val label: String,
    val color: Long,
)

enum class ActogramLegendKind {
    STAGES,
    OVERLAYS,
}

sealed interface ActogramDisplayRow {
    val date: LocalDate
    val startTime: Instant

    data class Data(
        val row: ActogramRow,
        val hiddenDoublePlotNextRow: ActogramRow? = null,
    ) : ActogramDisplayRow {
        override val date: LocalDate = row.date
        override val startTime: Instant = row.startTime
    }

    data class Legend(
        val kind: ActogramLegendKind,
        val label: String,
        val legendItems: List<ActogramLegendItem>,
        override val startTime: Instant,
        override val date: LocalDate,
    ) : ActogramDisplayRow

    data class Gap(
        val omittedRowCount: Int,
        val firstOmittedDate: LocalDate,
        val lastOmittedDate: LocalDate,
        override val startTime: Instant,
        override val date: LocalDate,
    ) : ActogramDisplayRow
}

internal fun ActogramLayout.rowsForDisplay(
    order: ActogramOrder,
    minimumRows: Int,
    includeLegend: Boolean = false,
): List<ActogramDisplayRow> {
    val visibleRows = rows.dropLast(hiddenChronologicalTailRows.coerceIn(0, rows.size))
    val legendRows = if (includeLegend && hasRealData && rows.isNotEmpty()) {
        legendRows(scheduleLegendItems())
    } else {
        emptyList()
    }
    val minimumDataRows = (minimumRows - legendRows.size).coerceAtLeast(visibleRows.size)
    val orderedRows = visibleRows.toDisplayRows(
        order = order,
        hiddenChronologicalTailRow = rows.getOrNull(visibleRows.size),
    )
    if (visibleRows.isEmpty() || minimumDataRows <= visibleRows.size) {
        return when (order) {
            ActogramOrder.NEWEST_FIRST -> orderedRows + legendRows
            ActogramOrder.OLDEST_FIRST -> legendRows + orderedRows
        }
    }

    val missingRows = minimumDataRows - visibleRows.size
    val rowDurationMs = (rowHours * 3_600_000.0).roundToLong()
    val hasHiddenTail = hiddenChronologicalTailRows > 0
    val fillerRows = when (order) {
        ActogramOrder.NEWEST_FIRST -> {
            val oldest = visibleRows.first()
            (1..missingRows).map { distance ->
                emptyDataRow(oldest.startTime.minusMillis(distance * rowDurationMs))
            }
        }

        ActogramOrder.OLDEST_FIRST -> {
            if (hasHiddenTail) {
                val oldest = visibleRows.first()
                (missingRows downTo 1).map { distance ->
                    emptyDataRow(oldest.startTime.minusMillis(distance * rowDurationMs))
                }
            } else {
                val newest = visibleRows.last()
                (1..missingRows).map { distance ->
                    emptyDataRow(newest.startTime.plusMillis(distance * rowDurationMs))
                }
            }
        }
    }

    return when (order) {
        ActogramOrder.NEWEST_FIRST -> orderedRows + fillerRows.toDisplayRows() + legendRows
        ActogramOrder.OLDEST_FIRST -> if (hasHiddenTail) {
            legendRows + fillerRows.toDisplayRows() + orderedRows
        } else {
            legendRows + orderedRows + fillerRows.toDisplayRows()
        }
    }
}

internal fun ActogramDisplayRow.label(
    rowHours: Double,
    zoneOffset: java.time.ZoneOffset,
    use24HourTime: Boolean,
    useIsoDateTime: Boolean,
): String =
    when (this) {
        is ActogramDisplayRow.Legend -> label
        is ActogramDisplayRow.Gap -> "···"
        is ActogramDisplayRow.Data -> if (!isTauMode(rowHours)) {
            formatActogramDate(row.date, useIsoDateTime)
        } else {
            formatActogramRowLabel(row.startTime, zoneOffset, use24HourTime, useIsoDateTime)
        }
    }

internal fun ActogramDisplayRow?.doublePlotNextDataRowOrNull(
    rows: List<ActogramDisplayRow>,
    index: Int,
    order: ActogramOrder,
): ActogramRow? {
    val dataRow = this as? ActogramDisplayRow.Data ?: return null
    return dataRow.hiddenDoublePlotNextRow
        ?: rows.getOrNull(nextChronologicalRowIndex(index, order)).dataRowOrNull()
}

private fun List<ActogramRow>.toDisplayRows(
    order: ActogramOrder = ActogramOrder.OLDEST_FIRST,
    hiddenChronologicalTailRow: ActogramRow? = null,
): List<ActogramDisplayRow.Data> {
    val rows = if (order == ActogramOrder.NEWEST_FIRST) asReversed() else this
    return rows.mapIndexed { index, row ->
        val isNewestVisibleRow = when (order) {
            ActogramOrder.NEWEST_FIRST -> index == 0
            ActogramOrder.OLDEST_FIRST -> index == rows.lastIndex
        }
        ActogramDisplayRow.Data(
            row = row,
            hiddenDoublePlotNextRow = hiddenChronologicalTailRow.takeIf { isNewestVisibleRow },
        )
    }
}

internal fun ActogramDisplayRow?.dataRowOrNull(): ActogramRow? =
    (this as? ActogramDisplayRow.Data)?.row

private fun ActogramLayout.legendRows(scheduleItems: List<ActogramLegendItem>): List<ActogramDisplayRow.Legend> {
    val rowDurationMs = (rowHours * 3_600_000.0).roundToLong()
    return listOf(
        legendRow(
            startTime = rows.first().startTime.minusMillis(rowDurationMs * 2),
            label = "Stages",
            kind = ActogramLegendKind.STAGES,
        ),
        legendRow(
            startTime = rows.first().startTime.minusMillis(rowDurationMs),
            label = "Overlays",
            kind = ActogramLegendKind.OVERLAYS,
            legendItems = scheduleItems,
        ),
    )
}

private fun ActogramLayout.legendRow(
    startTime: Instant,
    label: String,
    kind: ActogramLegendKind,
    legendItems: List<ActogramLegendItem> = emptyList(),
): ActogramDisplayRow.Legend =
    ActogramDisplayRow.Legend(
        kind = kind,
        label = label,
        legendItems = legendItems,
        startTime = startTime,
        date = startTime.atOffset(zoneOffset).toLocalDate(),
    )

internal fun ActogramLayout.scheduleLegendItems(): List<ActogramLegendItem> =
    rows.asSequence()
        .flatMap { it.schedules.asSequence() }
        .map { schedule ->
            ActogramLegendItem(
                label = schedule.selection.entry.label.ifBlank { "Schedule" },
                color = schedule.color,
            )
        }
        .distinctBy { it.label to it.color }
        .toList()

private fun ActogramLayout.emptyDataRow(startTime: Instant): ActogramRow {
    val localStart = startTime.atOffset(zoneOffset)
    return ActogramRow(
        date = localStart.toLocalDate(),
        startTime = startTime,
        zoneOffset = zoneOffset,
        sleeps = emptyList(),
        overlays = emptyList(),
        schedules = emptyList(),
    )
}

internal const val EXPORT_GAP_COLLAPSE_THRESHOLD_ROWS = 14
internal const val EXPORT_GAP_CONTEXT_ROWS = 1

/**
 * Collapses long contiguous runs of empty data rows (no sleep blocks and no non-gap circadian
 * overlays) into a single [ActogramDisplayRow.Gap] divider row while preserving [contextRows]
 * empty rows on each side so double-plot boundaries remain visually continuous.
 */
internal fun List<ActogramDisplayRow>.collapseLongEmptyGaps(
    thresholdRows: Int = EXPORT_GAP_COLLAPSE_THRESHOLD_ROWS,
    contextRows: Int = EXPORT_GAP_CONTEXT_ROWS,
): List<ActogramDisplayRow> {
    if (size <= thresholdRows || thresholdRows < 1) return this
    val safeContext = contextRows.coerceAtLeast(0)
    val minCollapsible = maxOf(thresholdRows + 1, safeContext * 2 + 1)
    val result = ArrayList<ActogramDisplayRow>(size)
    var index = 0
    while (index < size) {
        val current = this[index]
        if (!current.isEmptyGapCandidate()) {
            result += current
            index += 1
            continue
        }
        var runEnd = index + 1
        while (runEnd < size && this[runEnd].isEmptyGapCandidate()) {
            runEnd += 1
        }
        val runLength = runEnd - index
        if (runLength < minCollapsible) {
            for (i in index until runEnd) {
                result += this[i]
            }
        } else {
            for (i in index until index + safeContext) {
                result += this[i]
            }
            val omittedStart = index + safeContext
            val omittedEnd = runEnd - safeContext
            val firstOmitted = this[omittedStart]
            val lastOmitted = this[omittedEnd - 1]
            val minDate = minOf(firstOmitted.date, lastOmitted.date)
            val maxDate = maxOf(firstOmitted.date, lastOmitted.date)
            result += ActogramDisplayRow.Gap(
                omittedRowCount = omittedEnd - omittedStart,
                firstOmittedDate = minDate,
                lastOmittedDate = maxDate,
                startTime = firstOmitted.startTime,
                date = minDate,
            )
            for (i in omittedEnd until runEnd) {
                result += this[i]
            }
        }
        index = runEnd
    }
    return result
}

private fun ActogramDisplayRow.isEmptyGapCandidate(): Boolean {
    val data = this as? ActogramDisplayRow.Data ?: return false
    return data.row.sleeps.isEmpty() && data.row.overlays.none { !it.isGap }
}
