package one.aozora.darkhour.ui.actogram

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightMode
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightSettings
import one.aozora.darkhour.ui.theme.DarkHourColors
import one.aozora.darkhour.ui.theme.DarkHourDarkColors
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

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
    val gapLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.SANS_SERIF
    }
    val gapLineEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    val currentTimeCapPath = Path()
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
    currentTime: Instant = Instant.now(),
    currentZone: ZoneId = ZoneId.systemDefault(),
    dayHighlights: DayOfWeekHighlightSettings = DayOfWeekHighlightSettings(),
    showCurrentTimeIndicator: Boolean = true,
) {
    val axisHeight = ActogramMetricsDefaults.AxisHeightDp.dp.toPx()
    val rowHeight = rowHeightDp.dp.toPx()
    val tauMode = isTauMode(layout.rowHours)
    val rightPadding = ActogramMetricsDefaults.RightPaddingDp.dp.toPx()
    val plotWidth = (size.width - labelWidth - rightPadding).coerceAtLeast(1f)
    val displayedHours = layout.rowHours * if (options.doublePlot) 2.0 else 1.0
    val hourWidth = plotWidth / displayedHours.toFloat()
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
                color = if (displayRow is ActogramDisplayRow.Gap) {
                    colors.actogramBackground
                } else if (index % 2 == 0) {
                    colors.actogramRowEven
                } else {
                    colors.actogramRowOdd
                },
                topLeft = Offset(0f, top),
                size = Size(size.width, rowHeight),
            )
            val currentTimeHour = if (showCurrentTimeIndicator) {
                row?.let {
                    resolveRowCurrentTimeHour(
                        row = it,
                        rowHours = layout.rowHours,
                        currentTime = currentTime,
                        currentZone = currentZone,
                    )
                }
            } else {
                null
            }
            if (row != null) {
                dateColumnBackgroundColor(row.date, colors, dayHighlights)?.let { color ->
                    drawRect(
                        color = color,
                        topLeft = Offset(0f, top),
                        size = Size(labelWidth, rowHeight),
                    )
                }
                if (currentTimeHour != null && currentTimeHour > 0.0) {
                    resolveElapsedBackgroundSpans(
                        elapsedEndHour = currentTimeHour,
                        overlays = row.overlays,
                        showCircadianOverlay = options.showCircadianOverlay,
                    ).forEach { span ->
                        val startX = labelWidth + (span.startHour * hourWidth).toFloat()
                        val endX = labelWidth + (span.endHour * hourWidth).toFloat()
                        if (endX > startX) {
                            drawRect(
                                color = colors.actogramCurrentTimeRowHighlight,
                                topLeft = Offset(startX, top),
                                size = Size(endX - startX, rowHeight),
                            )
                        }
                    }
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

            if (displayRow is ActogramDisplayRow.Gap) {
                drawGapDividerRow(
                    gap = displayRow,
                    tauMode = tauMode,
                    left = labelWidth,
                    plotWidth = plotWidth,
                    centerY = centerY,
                    rowHeight = rowHeight,
                    colors = colors,
                    paints = paints,
                )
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

            val nextRow = if (options.doublePlot) {
                displayRow.doublePlotNextDataRowOrNull(
                    rows = displayedRows,
                    index = index,
                    order = options.order,
                )
            } else {
                null
            }
            val fullRowHighlightTop = top + 1.dp.toPx()
            val fullRowHighlightHeight = (rowHeight - 2.dp.toPx()).coerceAtLeast(1f)

            if (options.showSchedule) {
                val nextRowSchedules = nextRow?.schedules.orEmpty()
                row.schedules.forEach { schedule ->
                    drawSchedule(
                        schedule = schedule,
                        shift = 0.0,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        rowTop = top,
                        rowHeight = rowHeight,
                        isSelected = schedule.selection == selection,
                        colors = colors,
                    )
                }
                nextRowSchedules.forEach { schedule ->
                    drawSchedule(
                        schedule = schedule,
                        shift = layout.rowHours,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        rowTop = top,
                        rowHeight = rowHeight,
                        isSelected = schedule.selection == selection,
                        colors = colors,
                    )
                }
                if (selection is ActogramSelection.Schedule) {
                    resolveSelectedBlockSpans(
                        leftBlocks = row.schedules,
                        rightBlocks = nextRowSchedules,
                        rowHours = layout.rowHours,
                        isSelected = { it.selection == selection },
                        startHourOf = { it.startHour },
                        endHourOf = { it.endHour },
                    ).forEach { span ->
                        drawSelectedBlockHighlight(
                            span = span,
                            left = labelWidth,
                            hourWidth = hourWidth,
                            top = fullRowHighlightTop,
                            height = fullRowHighlightHeight,
                            colors = colors,
                        )
                    }
                }
            }

            if (options.showCircadianOverlay) {
                val nextRowOverlays = nextRow?.overlays.orEmpty()
                row.overlays.forEach { overlay ->
                    drawOverlay(
                        overlay = overlay,
                        shift = 0.0,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        top = top,
                        height = rowHeight,
                        isSelected = overlay.selection == selection,
                        colors = colors,
                    )
                }
                nextRowOverlays.forEach { overlay ->
                    drawOverlay(
                        overlay = overlay,
                        shift = layout.rowHours,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        top = top,
                        height = rowHeight,
                        isSelected = overlay.selection == selection,
                        colors = colors,
                    )
                }
                if (selection is ActogramSelection.Circadian) {
                    resolveSelectedBlockSpans(
                        leftBlocks = row.overlays,
                        rightBlocks = nextRowOverlays,
                        rowHours = layout.rowHours,
                        isSelected = { !it.isGap && it.endHour > it.startHour && it.selection == selection },
                        startHourOf = { it.startHour },
                        endHourOf = { it.endHour },
                    ).forEach { span ->
                        drawSelectedBlockHighlight(
                            span = span,
                            left = labelWidth,
                            hourWidth = hourWidth,
                            top = fullRowHighlightTop,
                            height = fullRowHighlightHeight,
                            colors = colors,
                        )
                    }
                }
            }

            val sleepTop = centerY - blockHeight / 2f
            val nextRowSleeps = nextRow?.sleeps.orEmpty()
            row.sleeps.forEach { sleep ->
                drawSleep(
                    sleep = sleep,
                    shift = 0.0,
                    left = labelWidth,
                    hourWidth = hourWidth,
                    top = sleepTop,
                    height = blockHeight,
                    colorMode = options.colorMode,
                    isSelected = sleep.selection == selection,
                    colors = colors,
                )
            }
            nextRowSleeps.forEach { sleep ->
                drawSleep(
                    sleep = sleep,
                    shift = layout.rowHours,
                    left = labelWidth,
                    hourWidth = hourWidth,
                    top = sleepTop,
                    height = blockHeight,
                    colorMode = options.colorMode,
                    isSelected = sleep.selection == selection,
                    colors = colors,
                )
            }
            if (selection is ActogramSelection.Sleep) {
                resolveSelectedBlockSpans(
                    leftBlocks = row.sleeps,
                    rightBlocks = nextRowSleeps,
                    rowHours = layout.rowHours,
                    isSelected = { it.selection == selection },
                    startHourOf = { it.startHour },
                    endHourOf = { it.endHour },
                ).forEach { span ->
                    drawSelectedBlockHighlight(
                        span = span,
                        left = labelWidth,
                        hourWidth = hourWidth,
                        top = sleepTop,
                        height = blockHeight,
                        colors = colors,
                    )
                }
            }
            if (currentTimeHour != null) {
                clipRect(
                    left = labelWidth,
                    top = top,
                    right = labelWidth + plotWidth,
                    bottom = top + rowHeight,
                ) {
                    drawCurrentTimePlayhead(
                        nowX = labelWidth + (currentTimeHour * hourWidth).toFloat(),
                        rowTop = top,
                        rowHeight = rowHeight,
                        colors = colors,
                        capPath = paints.currentTimeCapPath,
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
    isSelected: Boolean,
    colors: DarkHourColors,
) {
    val startX = left + ((schedule.startHour + shift) * hourWidth).toFloat()
    val endX = left + ((schedule.endHour + shift) * hourWidth).toFloat()
    if (endX <= left || startX >= size.width) return
    val color = Color(schedule.color)
    drawRect(
        color = color.copy(
            alpha = if (isSelected) colors.actogramScheduleSelectedAlpha else colors.actogramScheduleAlpha,
        ),
        topLeft = Offset(startX, rowTop),
        size = Size((endX - startX).coerceAtLeast(1f), rowHeight),
    )
}

private fun DrawScope.drawOverlay(
    overlay: ActogramOverlayBlock?,
    shift: Double,
    left: Float,
    hourWidth: Float,
    top: Float,
    height: Float,
    isSelected: Boolean,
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
    drawRect(
        color = if (overlay.isForecast) {
            colors.circadianForecast.copy(alpha = baseAlpha + confidenceAlpha + if (isSelected) 0.18f else 0f)
        } else {
            colors.circadianObserved.copy(alpha = baseAlpha + confidenceAlpha + if (isSelected) 0.18f else 0f)
        },
        topLeft = Offset(startX, top),
        size = Size((endX - startX).coerceAtLeast(1f), height),
    )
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

internal data class SelectedBlockSpan(
    val startHour: Double,
    val endHour: Double,
)

private const val BOUNDARY_MERGE_EPSILON_HOURS = 1e-4

internal inline fun <T> resolveSelectedBlockSpans(
    leftBlocks: List<T>,
    rightBlocks: List<T>,
    rowHours: Double,
    isSelected: (T) -> Boolean,
    startHourOf: (T) -> Double,
    endHourOf: (T) -> Double,
): List<SelectedBlockSpan> {
    val rawSpans = buildList {
        leftBlocks.forEach { block ->
            if (isSelected(block)) {
                add(SelectedBlockSpan(startHourOf(block), endHourOf(block)))
            }
        }
        rightBlocks.forEach { block ->
            if (isSelected(block)) {
                add(SelectedBlockSpan(startHourOf(block) + rowHours, endHourOf(block) + rowHours))
            }
        }
    }
    if (rawSpans.isEmpty()) return emptyList()

    val sorted = if (rawSpans.size > 1) rawSpans.sortedBy { it.startHour } else rawSpans
    val merged = ArrayList<SelectedBlockSpan>(sorted.size)
    sorted.forEach { span ->
        val previous = merged.lastOrNull()
        if (previous != null && span.startHour <= previous.endHour + BOUNDARY_MERGE_EPSILON_HOURS) {
            merged[merged.lastIndex] = previous.copy(endHour = maxOf(previous.endHour, span.endHour))
        } else {
            merged += span
        }
    }
    return merged
}

private fun DrawScope.drawSleep(
    sleep: ActogramSleepBlock,
    shift: Double,
    left: Float,
    hourWidth: Float,
    top: Float,
    height: Float,
    colorMode: ActogramColorMode,
    isSelected: Boolean,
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

    if (!isSelected) {
        drawRect(
            color = colors.sleepOutline,
            topLeft = Offset(startX, top),
            size = Size((endX - startX).coerceAtLeast(1f), height),
            style = Stroke(width = 0.7f.dp.toPx()),
        )
    }
}

private fun DrawScope.drawSelectedBlockHighlight(
    span: SelectedBlockSpan,
    left: Float,
    hourWidth: Float,
    top: Float,
    height: Float,
    colors: DarkHourColors,
) {
    val startX = left + (span.startHour * hourWidth).toFloat()
    val endX = left + (span.endHour * hourWidth).toFloat()
    if (endX <= left || startX >= size.width) return

    drawRect(
        color = colors.chartSelection,
        topLeft = Offset(startX, top),
        size = Size((endX - startX).coerceAtLeast(1f), height),
        style = Stroke(width = 2f.dp.toPx()),
    )
}

internal fun resolveRowCurrentTimeHour(
    row: ActogramRow,
    rowHours: Double,
    currentTime: Instant,
    currentZone: ZoneId = ZoneId.systemDefault(),
): Double? {
    if (!isTauMode(rowHours)) {
        val zonedNow = currentTime.atZone(currentZone)
        if (row.date != zonedNow.toLocalDate()) return null
        val seconds = zonedNow.toLocalTime().toSecondOfDay() + zonedNow.nano / 1_000_000_000.0
        return (seconds / 3600.0).coerceIn(0.0, rowHours)
    }

    val rowDurationMs = (rowHours * 3_600_000.0).roundToLong()
    if (rowDurationMs <= 0L) return null
    val elapsedMs = Duration.between(row.startTime, currentTime).toMillis()
    if (elapsedMs < 0L || elapsedMs >= rowDurationMs) return null
    return elapsedMs.toDouble() / 3_600_000.0
}

internal data class ElapsedTimeSpan(
    val startHour: Double,
    val endHour: Double,
)

internal fun resolveElapsedBackgroundSpans(
    elapsedEndHour: Double,
    overlays: List<ActogramOverlayBlock>,
    showCircadianOverlay: Boolean,
): List<ElapsedTimeSpan> {
    if (elapsedEndHour <= BOUNDARY_MERGE_EPSILON_HOURS) return emptyList()
    if (!showCircadianOverlay || overlays.isEmpty()) {
        return listOf(ElapsedTimeSpan(0.0, elapsedEndHour))
    }

    val excluded = ArrayList<ElapsedTimeSpan>(overlays.size)
    overlays.forEach { overlay ->
        if (overlay.isGap) return@forEach
        val start = overlay.startHour.coerceIn(0.0, elapsedEndHour)
        val end = overlay.endHour.coerceIn(0.0, elapsedEndHour)
        if (end > start + BOUNDARY_MERGE_EPSILON_HOURS) {
            excluded += ElapsedTimeSpan(start, end)
        }
    }
    if (excluded.isEmpty()) return listOf(ElapsedTimeSpan(0.0, elapsedEndHour))
    if (excluded.size > 1) {
        excluded.sortBy { it.startHour }
    }

    val visible = ArrayList<ElapsedTimeSpan>(excluded.size + 1)
    var cursor = 0.0
    excluded.forEach { block ->
        if (block.startHour > cursor + BOUNDARY_MERGE_EPSILON_HOURS) {
            visible += ElapsedTimeSpan(cursor, block.startHour)
        }
        if (block.endHour > cursor) {
            cursor = block.endHour
        }
    }
    if (elapsedEndHour > cursor + BOUNDARY_MERGE_EPSILON_HOURS) {
        visible += ElapsedTimeSpan(cursor, elapsedEndHour)
    }
    return visible
}

private fun DrawScope.drawCurrentTimePlayhead(
    nowX: Float,
    rowTop: Float,
    rowHeight: Float,
    colors: DarkHourColors,
    capPath: Path,
) {
    val rowBottom = rowTop + rowHeight
    val inset = 0.5.dp.toPx()
    val casing = colors.actogramBackground.copy(alpha = 0.85f)
    val accent = colors.actogramCurrentTimeIndicator
    val triSize = (rowHeight * 0.14f).coerceIn(2.2.dp.toPx(), 4.dp.toPx())

    drawLine(
        color = casing,
        start = Offset(nowX, rowTop + inset),
        end = Offset(nowX, rowBottom - inset),
        strokeWidth = 3.6.dp.toPx(),
        cap = StrokeCap.Butt,
    )
    drawLine(
        color = accent,
        start = Offset(nowX, rowTop + inset),
        end = Offset(nowX, rowBottom - inset),
        strokeWidth = 1.9.dp.toPx(),
        cap = StrokeCap.Butt,
    )
    capPath.reset()
    capPath.moveTo(nowX - triSize, rowTop)
    capPath.lineTo(nowX + triSize, rowTop)
    capPath.lineTo(nowX, rowTop + triSize)
    capPath.close()
    drawPath(capPath, color = accent)
}

internal fun dateColumnBackgroundColor(
    date: LocalDate,
    colors: DarkHourColors,
    dayHighlights: DayOfWeekHighlightSettings = DayOfWeekHighlightSettings(),
): Color? = when (dayHighlights.mode) {
    DayOfWeekHighlightMode.NONE -> null
    DayOfWeekHighlightMode.WEEKENDS ->
        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) {
            colors.actogramWeekendHighlight
        } else {
            null
        }
    DayOfWeekHighlightMode.CUSTOM ->
        dayHighlights.customColors[date.dayOfWeek]?.let { argb ->
            Color(argb).copy(alpha = colors.actogramDayHighlightAlpha)
        }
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

private fun DrawScope.drawGapDividerRow(
    gap: ActogramDisplayRow.Gap,
    tauMode: Boolean,
    left: Float,
    plotWidth: Float,
    centerY: Float,
    rowHeight: Float,
    colors: DarkHourColors,
    paints: ActogramDrawPaints,
) {
    val right = left + plotWidth
    drawLine(
        color = colors.actogramGridMajor.copy(alpha = 0.55f),
        start = Offset(left, centerY),
        end = Offset(right, centerY),
        strokeWidth = 1.dp.toPx(),
        pathEffect = paints.gapLineEffect,
    )

    val unit = when {
        tauMode && gap.omittedRowCount == 1 -> "row"
        tauMode -> "rows"
        gap.omittedRowCount == 1 -> "day"
        else -> "days"
    }
    val text = "%,d %s omitted".format(gap.omittedRowCount, unit)
    paints.gapLabelPaint.color = colors.actogramAxisText.toArgb()
    paints.gapLabelPaint.textSize = (10.dp).toPx().coerceAtMost(rowHeight * 0.55f)
    val textWidth = paints.gapLabelPaint.measureText(text)
    val padX = 10.dp.toPx()
    val centerX = left + plotWidth / 2f
    val maskLeft = (centerX - textWidth / 2f - padX).coerceAtLeast(left)
    val maskWidth = (textWidth + padX * 2f).coerceAtMost(plotWidth)
    val maskHeight = (rowHeight - 2f).coerceAtLeast(1f)
    drawRect(
        color = colors.actogramBackground,
        topLeft = Offset(maskLeft, centerY - maskHeight / 2f),
        size = Size(maskWidth, maskHeight),
    )
    val baselineOffset = -(paints.gapLabelPaint.ascent() + paints.gapLabelPaint.descent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(
        text,
        centerX,
        centerY + baselineOffset,
        paints.gapLabelPaint,
    )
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
