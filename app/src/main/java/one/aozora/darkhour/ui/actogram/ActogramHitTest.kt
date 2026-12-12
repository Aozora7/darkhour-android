package one.aozora.darkhour.ui.actogram

import androidx.compose.ui.geometry.Offset
import kotlin.math.floor

internal fun hitTestActogram(
    rows: List<ActogramDisplayRow>,
    options: ActogramDisplayOptions,
    rowHours: Double,
    canvasWidth: Float,
    position: Offset,
    density: Float,
    labelWidthPx: Float? = null,
    verticalScrollOffsetPx: Float = 0f,
    rowHeightDp: Float = options.rowHeightDp,
): ActogramSelection? {
    val axisHeight = ActogramMetricsDefaults.AxisHeightDp * density
    val rowHeight = rowHeightDp * density
    val contentY = position.y + verticalScrollOffsetPx
    if (contentY < axisHeight || rowHeight <= 0f) return null

    val tauMode = isTauMode(rowHours)
    val labelWidth = labelWidthPx ?: (actogramMaxLabelWidthDp(
        showDateLabels = options.showDateLabels,
        tauMode = tauMode,
        useIsoDateTime = false,
    ) * density)
    val rightPadding = ActogramMetricsDefaults.RightPaddingDp * density
    val plotWidth = (canvasWidth - labelWidth - rightPadding).coerceAtLeast(1f)
    if (position.x < labelWidth || position.x > labelWidth + plotWidth) return null

    val rowIndex = floor((contentY - axisHeight) / rowHeight).toInt()
    if (rowIndex !in rows.indices) return null
    val displayRow = rows[rowIndex] as? ActogramDisplayRow.Data ?: return null

    val displayedHours = rowHours * if (options.doublePlot) 2.0 else 1.0
    val plottedHour = ((position.x - labelWidth) / plotWidth) * displayedHours
    val inSecondHalf = options.doublePlot && plottedHour >= rowHours
    val sourceHour = if (inSecondHalf) plottedHour - rowHours else plottedHour
    val sourceRow = if (inSecondHalf) {
        displayRow.doublePlotNextDataRowOrNull(
            rows = rows,
            index = rowIndex,
            order = options.order,
        )
    } else {
        displayRow.row
    } ?: return null

    val blockHeight = sleepBlockHeightPx(rowHeight, density)
    val rowTop = axisHeight + rowIndex * rowHeight
    val blockTop = rowTop + (rowHeight - blockHeight) / 2f
    val withinSleepHeight = contentY in blockTop..(blockTop + blockHeight)

    if (withinSleepHeight) {
        sourceRow.sleeps
            .lastOrNull { sourceHour in it.startHour..it.endHour }
            ?.let { return it.selection }
    }
    if (options.showCircadianOverlay) {
        sourceRow.overlays
            .lastOrNull { sourceHour in it.startHour..it.endHour }
            ?.let { return it.selection }
    }
    if (options.showSchedule) {
        sourceRow.schedules
            .lastOrNull { sourceHour in it.startHour..it.endHour }
            ?.let { return it.selection }
    }
    return null
}
