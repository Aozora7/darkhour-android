package one.aozora.darkhour.ui.actogram

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.ui.theme.DarkHourColors
import one.aozora.darkhour.ui.theme.DarkHourDarkColors
import java.time.DayOfWeek
import java.time.LocalDate

internal class ActogramDrawPaints {
    val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    val dateLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
    }
    val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
    }
    val emptyMessagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
}

internal fun DrawScope.drawActogram(
    layout: ActogramLayout,
    displayedRows: List<ActogramDisplayRow>,
    displayedLabels: List<String> = emptyList(),
    visibleRows: IntRange,
    verticalScrollOffset: Float,
    rowHeightDp: Float,
    options: ActogramDisplayOptions,
    selection: ActogramSelection?,
    use24HourTime: Boolean,
    useIsoDateTime: Boolean,
    labelWidth: Float,
    reservedLeftAxisPx: Float = 0f,
    colors: DarkHourColors = DarkHourDarkColors,
    paints: ActogramDrawPaints = ActogramDrawPaints(),
) {
    val axisHeight = ActogramMetricsDefaults.AxisHeightDp.dp.toPx()
    val rowHeight = rowHeightDp.dp.toPx()
    val tauMode = isTauMode(layout.rowHours)
    val rightPadding = ActogramMetricsDefaults.RightPaddingDp.dp.toPx()
    val plotWidth = (size.width - labelWidth - rightPadding).coerceAtLeast(1f)
    val displayedHours = layout.rowHours * if (options.doublePlot) 2.0 else 1.0
    val hourWidth = plotWidth / displayedHours.toFloat()
    val currentDate = LocalDate.now(layout.zoneOffset)
    val blockHeight = sleepBlockHeightPx(rowHeight, density)
    drawRect(colors.actogramBackground)
    drawHourAxis(
        left = labelWidth,
        axisHeight = axisHeight,
        plotWidth = plotWidth,
        displayedHours = displayedHours,
        rowHours = layout.rowHours,
        use24HourTime = use24HourTime,
        reservedLeftAxisPx = reservedLeftAxisPx,
        textColor = colors.actogramAxisText,
        paint = paints.axisPaint,
    )
    val labelRight = labelWidth - 6.dp.toPx()
    paints.dateLabelPaint.color = colors.actogramLabelText.toArgb()
    paints.dateLabelPaint.textSize =
        (if (tauMode) 8.dp else 10.dp).toPx().coerceAtMost(rowHeight * 0.5f)
    val dateLabelBaselineOffset =
        -(paints.dateLabelPaint.ascent() + paints.dateLabelPaint.descent()) / 2f

    clipRect(top = axisHeight) {
        visibleRows.forEach { index ->
            val displayRow = displayedRows[index]
            val row = displayRow.dataRowOrNull()
            val top = axisHeight + index * rowHeight - verticalScrollOffset
            val centerY = top + rowHeight / 2f

            drawRect(
                color = if (index % 2 == 0) colors.actogramRowEven else colors.actogramRowOdd,
                topLeft = Offset(0f, top),
                size = Size(size.width, rowHeight),
            )
            if (row != null) {
                dateColumnBackgroundColor(row.date, currentDate, colors)?.let { color ->
                    drawRect(
                        color = color,
                        topLeft = Offset(0f, top),
                        size = Size(labelWidth, rowHeight),
                    )
                }
            }
            drawLine(
                color = colors.actogramRowDivider,
                start = Offset(labelWidth, top + rowHeight),
                end = Offset(size.width - rightPadding, top + rowHeight),
                strokeWidth = 1f,
            )

            if (options.showDateLabels) {
                val label = displayedLabels.getOrNull(index) ?: displayRow.label(
                    rowHours = layout.rowHours,
                    zoneOffset = layout.zoneOffset,
                    use24HourTime = use24HourTime,
                    useIsoDateTime = useIsoDateTime,
                )
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    labelRight,
                    centerY + dateLabelBaselineOffset,
                    paints.dateLabelPaint,
                )
            }

            if (displayRow is ActogramDisplayRow.Legend) {
                when (displayRow.kind) {
                    ActogramLegendKind.STAGES -> drawStagesLegend(
                        labelWidth = labelWidth,
                        top = top,
                        rowHeight = rowHeight,
                        colors = colors,
                        paint = paints.legendPaint,
                    )
                    ActogramLegendKind.OVERLAYS -> {
                        drawOverlaysLegend(
                            left = labelWidth,
                            top = top,
                            rowHeight = rowHeight,
                            scheduleItems = displayRow.legendItems,
                            colors = colors,
                            paint = paints.legendPaint,
                        )
                    }
                }
                return@forEach
            }

            if (row == null) return@forEach

            for (hour in 0..displayedHours.toInt() step 6) {
                val x = labelWidth + hour * hourWidth
                drawLine(
                    color = if (hour % 24 == 0) colors.actogramGridMajor else colors.actogramGridMinor,
                    start = Offset(x, top),
                    end = Offset(x, top + rowHeight),
                    strokeWidth = if (hour % 24 == 0) 1.5f else 1f,
                )
            }

            if (options.showSchedule) {
                row.schedules.forEach { schedule ->
                    drawSchedule(schedule, 0.0, labelWidth, hourWidth, top, rowHeight, selection, colors)
                }
                if (options.doublePlot) {
                    displayRow.doublePlotNextDataRowOrNull(
                        rows = displayedRows,
                        index = index,
                        order = options.order,
                    )?.schedules?.forEach { schedule ->
                        drawSchedule(
                            schedule = schedule,
                            shift = layout.rowHours,
                            left = labelWidth,
                            hourWidth = hourWidth,
                            rowTop = top,
                            rowHeight = rowHeight,
                            selection = selection,
                            colors = colors,
                        )
                    }
                }
            }

            if (options.showCircadianOverlay) {
                row.overlays.forEach { overlay ->
                    drawOverlay(overlay, 0.0, labelWidth, hourWidth, top, rowHeight, selection, colors)
                }
                if (options.doublePlot) {
                    displayRow.doublePlotNextDataRowOrNull(
                        rows = displayedRows,
                        index = index,
                        order = options.order,
                    )?.overlays?.forEach { overlay ->
                        drawOverlay(
                            overlay = overlay,
                            shift = layout.rowHours,
                            left = labelWidth,
                            hourWidth = hourWidth,
                            top = top,
                            height = rowHeight,
                            selection = selection,
                            colors = colors,
                        )
                    }
                }
            }

            row.sleeps.forEach { sleep ->
                drawSleep(
                    sleep = sleep,
                    shift = 0.0,
                    left = labelWidth,
                    hourWidth = hourWidth,
                    top = centerY - blockHeight / 2f,
                    height = blockHeight,
                    colorMode = options.colorMode,
                    selection = selection,
                    colors = colors,
                )
            }
            if (options.doublePlot) {
                displayRow.doublePlotNextDataRowOrNull(
                    rows = displayedRows,
                    index = index,
                    order = options.order,
                )?.sleeps?.forEach { sleep ->
                    drawSleep(
                        sleep = sleep,
                        shift = layout.rowHours,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        top = centerY - blockHeight / 2f,
                        height = blockHeight,
                        colorMode = options.colorMode,
                        selection = selection,
                        colors = colors,
                    )
                }
            }
        }
    }

    if (!layout.hasRealData) {
        drawEmptyMessage(colors.actogramLabelText, paints.emptyMessagePaint)
    }
}

private fun DrawScope.drawHourAxis(
    left: Float,
    axisHeight: Float,
    plotWidth: Float,
    displayedHours: Double,
    rowHours: Double,
    use24HourTime: Boolean,
    reservedLeftAxisPx: Float,
    textColor: Color,
    paint: Paint,
) {
    paint.color = textColor.toArgb()
    paint.textSize = 10.dp.toPx()
    val hourWidth = plotWidth / displayedHours.toFloat()
    val rightEdge = size.width - 4.dp.toPx()
    for (hour in 0..displayedHours.toInt() step 6) {
        val label = if (!isTauMode(rowHours)) {
            formatActogramAxisHour(hour, use24HourTime)
        } else {
            "+$hour"
        }
        val halfWidth = paint.measureText(label) / 2f
        val x = (left + hour * hourWidth).coerceAtMost((rightEdge - halfWidth).coerceAtLeast(left))
        if (x - halfWidth < reservedLeftAxisPx) continue
        drawContext.canvas.nativeCanvas.drawText(
            label,
            x,
            axisHeight - 9.dp.toPx(),
            paint,
        )
    }
}

private fun DrawScope.drawSchedule(
    schedule: ActogramScheduleBlock,
    shift: Double,
    left: Float,
    hourWidth: Float,
    rowTop: Float,
    rowHeight: Float,
    selection: ActogramSelection?,
    colors: DarkHourColors,
) {
    val startX = left + ((schedule.startHour + shift) * hourWidth).toFloat()
    val endX = left + ((schedule.endHour + shift) * hourWidth).toFloat()
    if (endX <= left || startX >= size.width) return
    val selected = schedule.selection == selection
    val color = Color(schedule.color)
    drawRect(
        color = color.copy(
            alpha = if (selected) colors.actogramScheduleSelectedAlpha else colors.actogramScheduleAlpha,
        ),
        topLeft = Offset(startX, rowTop),
        size = Size((endX - startX).coerceAtLeast(1f), rowHeight),
    )
    if (selected) {
        drawRect(
            color = colors.chartSelection,
            topLeft = Offset(startX, rowTop + 1.dp.toPx()),
            size = Size(
                (endX - startX).coerceAtLeast(1f),
                (rowHeight - 2.dp.toPx()).coerceAtLeast(1f),
            ),
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}

private fun DrawScope.drawOverlay(
    overlay: ActogramOverlayBlock?,
    shift: Double,
    left: Float,
    hourWidth: Float,
    top: Float,
    height: Float,
    selection: ActogramSelection?,
    colors: DarkHourColors,
) {
    if (overlay == null || overlay.isGap) return
    val startX = left + ((overlay.startHour + shift) * hourWidth).toFloat()
    val endX = left + ((overlay.endHour + shift) * hourWidth).toFloat()
    if (endX <= startX) return
    val baseAlpha = if (overlay.isForecast) {
        colors.actogramOverlayForecastAlpha
    } else {
        colors.actogramOverlayObservedAlpha
    }
    val confidenceAlpha =
        (overlay.confidence.coerceIn(0.0, 1.0) * colors.actogramOverlayConfidenceAlphaScale).toFloat()
    val selected = overlay.selection == selection
    drawRect(
        color = if (overlay.isForecast) {
            colors.circadianForecast.copy(alpha = baseAlpha + confidenceAlpha + if (selected) 0.18f else 0f)
        } else {
            colors.circadianObserved.copy(alpha = baseAlpha + confidenceAlpha + if (selected) 0.18f else 0f)
        },
        topLeft = Offset(startX, top),
        size = Size((endX - startX).coerceAtLeast(1f), height),
    )
    if (selected) {
        drawRect(
            color = colors.chartSelection,
            topLeft = Offset(startX, top + 1.dp.toPx()),
            size = Size(
                (endX - startX).coerceAtLeast(1f),
                (height - 2.dp.toPx()).coerceAtLeast(1f),
            ),
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}

private fun DrawScope.drawStagesLegend(
    labelWidth: Float,
    top: Float,
    rowHeight: Float,
    colors: DarkHourColors,
    paint: Paint,
) {
    drawLegendItems(
        items = listOf(
            LegendItem("Deep", colors.sleepDeep),
            LegendItem("Light", colors.sleepLight),
            LegendItem("REM", colors.sleepRem),
            LegendItem("Wake", colors.sleepWake),
        ),
        left = labelWidth + 8.dp.toPx(),
        top = top,
        rowHeight = rowHeight,
        textColor = colors.actogramLabelText,
        paint = paint,
    )
}

private fun DrawScope.drawOverlaysLegend(
    left: Float,
    top: Float,
    rowHeight: Float,
    scheduleItems: List<ActogramLegendItem>,
    colors: DarkHourColors,
    paint: Paint,
) {
    drawLegendItems(
        items = listOf(
            LegendItem("Circadian", colors.circadianObserved),
            LegendItem("Forecast", colors.circadianForecast),
        ) + scheduleItems.map { item ->
            LegendItem(item.label, Color(item.color))
        },
        left = left + 8.dp.toPx(),
        top = top,
        rowHeight = rowHeight,
        textColor = colors.actogramLabelText,
        paint = paint,
    )
}

private data class LegendItem(
    val label: String,
    val color: Color,
)

private fun DrawScope.drawLegendItems(
    items: List<LegendItem>,
    left: Float,
    top: Float,
    rowHeight: Float,
    textColor: Color,
    paint: Paint,
) {
    val swatchSize = (rowHeight * 0.42f).coerceIn(5.dp.toPx(), 10.dp.toPx())
    val textSize = (rowHeight * 0.45f).coerceIn(7.dp.toPx(), 10.dp.toPx())
    val gap = 6.dp.toPx()
    val itemGap = 12.dp.toPx()
    val centerY = top + rowHeight / 2f
    paint.color = textColor.toArgb()
    paint.textSize = textSize
    var x = left
    val maxX = size.width - 10.dp.toPx()
    items.forEach { item ->
        val textWidth = paint.measureText(item.label)
        val itemWidth = swatchSize + gap + textWidth
        if (x + itemWidth > maxX) return
        drawRect(
            color = item.color,
            topLeft = Offset(x, centerY - swatchSize / 2f),
            size = Size(swatchSize, swatchSize),
        )
        drawContext.canvas.nativeCanvas.drawText(
            item.label,
            x + swatchSize + gap,
            centerY - (paint.ascent() + paint.descent()) / 2f,
            paint,
        )
        x += itemWidth + itemGap
    }
}

private fun DrawScope.drawSleep(
    sleep: ActogramSleepBlock,
    shift: Double,
    left: Float,
    hourWidth: Float,
    top: Float,
    height: Float,
    colorMode: ActogramColorMode,
    selection: ActogramSelection?,
    colors: DarkHourColors,
) {
    val startX = left + ((sleep.startHour + shift) * hourWidth).toFloat()
    val endX = left + ((sleep.endHour + shift) * hourWidth).toFloat()
    if (endX <= left || startX >= size.width) return

    val baseColor = when (colorMode) {
        ActogramColorMode.STAGES -> colors.sleepFallback
        ActogramColorMode.SLEEP_SCORE -> scoreColor(sleep.sleepScore, colors)
        ActogramColorMode.SOLID -> if (sleep.isMainSleep) colors.sleepSolid else colors.napSolid
    }
    drawRect(
        color = baseColor.copy(alpha = if (sleep.isMainSleep) 0.95f else 0.55f),
        topLeft = Offset(startX, top),
        size = Size((endX - startX).coerceAtLeast(1f), height),
    )

    if (colorMode == ActogramColorMode.STAGES && sleep.stages.isNotEmpty()) {
        sleep.stages.forEach { stage ->
            val stageStart = left + ((stage.startHour + shift) * hourWidth).toFloat()
            val stageEnd = left + ((stage.endHour + shift) * hourWidth).toFloat()
            drawRect(
                color = stageColor(stage.level, colors),
                topLeft = Offset(stageStart, top),
                size = Size((stageEnd - stageStart).coerceAtLeast(1f), height),
            )
        }
    }

    val selected = sleep.selection == selection
    drawRect(
        color = if (selected) colors.chartSelection else colors.sleepOutline,
        topLeft = Offset(startX, top),
        size = Size((endX - startX).coerceAtLeast(1f), height),
        style = Stroke(width = (if (selected) 2f else 0.7f).dp.toPx()),
    )
}

private fun dateColumnBackgroundColor(
    date: LocalDate,
    currentDate: LocalDate,
    colors: DarkHourColors,
): Color? =
    when {
        date == currentDate -> colors.actogramTodayHighlight
        date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY ->
            colors.actogramWeekendHighlight
        else -> null
    }

private fun stageColor(level: SleepStageLevel, colors: DarkHourColors): Color = when (level) {
    SleepStageLevel.WAKE -> colors.sleepWake
    SleepStageLevel.LIGHT -> colors.sleepLight
    SleepStageLevel.DEEP -> colors.sleepDeep
    SleepStageLevel.REM -> colors.sleepRem
}

private fun scoreColor(score: Double?, colors: DarkHourColors): Color {
    val value = (score ?: 0.5).coerceIn(0.0, 1.0).toFloat()
    return lerp(colors.sleepScoreLow, colors.sleepScoreHigh, value)
}

private fun DrawScope.drawEmptyMessage(textColor: Color, paint: Paint) {
    paint.color = textColor.toArgb()
    paint.textSize = 14.dp.toPx()
    drawContext.canvas.nativeCanvas.drawText(
        "No sleep records",
        size.width / 2f,
        size.height / 2f,
        paint,
    )
}
