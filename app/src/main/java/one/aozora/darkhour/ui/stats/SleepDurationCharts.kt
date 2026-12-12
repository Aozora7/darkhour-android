package one.aozora.darkhour.ui.stats

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.theme.DarkHourTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun WeekdaySleepChartSection(
    breakdown: SleepDurationBreakdown,
    modifier: Modifier = Modifier,
) {
    val colors = DarkHourTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Sleep by day of week",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (breakdown.hasData) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (breakdown.hasNaps) {
                        LegendSwatch(label = "Main", color = colors.chartTeal)
                        LegendSwatch(label = "Naps", color = colors.circadianForecast)
                    }
                    Text(
                        text = "Avg %.1f h".format(breakdown.overallMeanHours),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        WeekdaySleepChart(
            breakdown = breakdown,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )
    }
}

@Composable
internal fun MonthlySleepChartSection(
    breakdown: SleepDurationBreakdown,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Sleep by month",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (breakdown.hasData) {
                Text(
                    text = "Avg %.1f h".format(breakdown.overallMeanHours),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MonthlySleepChart(
            breakdown = breakdown,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )
    }
}

@Composable
internal fun WeekdaySleepChart(
    breakdown: SleepDurationBreakdown,
    modifier: Modifier = Modifier,
) {
    val buckets = breakdown.buckets
    val axisMax = remember(buckets) { weekdaySleepAxisMax(buckets) }
    var selectedIndex by remember(breakdown) { mutableStateOf<Int?>(null) }

    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val titlePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    val colors = DarkHourTheme.colors
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainer
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val activeLabelColor = MaterialTheme.colorScheme.onSurface
    val referenceColor = labelColor.copy(alpha = 0.5f)
    val mainColor = colors.chartTeal
    val napColor = colors.circadianForecast
    val tooltipBackground = colors.chartTooltipBackground
    val tooltipBorder = colors.chartTooltipBorder
    val tooltipText = colors.chartTooltipText

    Surface(
        modifier = modifier.testTag("weekday_sleep_chart"),
        shape = MaterialTheme.shapes.medium,
        color = backgroundColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(buckets) {
                    observeChartPresses(
                        onPosition = { positionX ->
                            selectedIndex = bucketIndexAtX(
                                buckets = buckets,
                                positionX = positionX,
                                plotLeft = 40.dp.toPx(),
                                plotRight = size.width - 14.dp.toPx(),
                            )
                        },
                        onGestureCancelled = { selectedIndex = null },
                    )
                },
        ) {
            if (!breakdown.hasData) {
                drawCenteredMessage("Not enough data", labelColor, textPaint)
                return@Canvas
            }

            val left = 40.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 26.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            if (right <= left || bottom <= top) return@Canvas

            fun y(hours: Double): Float =
                bottom - (hours.coerceIn(0.0, axisMax) / axisMax * (bottom - top)).toFloat()

            // Horizontal gridlines & Y ticks
            val gridSteps = 4
            for (step in 0..gridSteps) {
                val frac = step.toFloat() / gridSteps
                val lineY = bottom - frac * (bottom - top)
                drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), 1f)
                if (step == 0 || step == gridSteps / 2 || step == gridSteps) {
                    val value = axisMax * frac
                    textPaint.color = labelColor.toArgb()
                    textPaint.textSize = 10.dp.toPx()
                    textPaint.textAlign = Paint.Align.RIGHT
                    drawContext.canvas.nativeCanvas.drawText(
                        "%.0fh".format(value),
                        left - 8.dp.toPx(),
                        lineY + 3.5.dp.toPx(),
                        textPaint,
                    )
                }
            }

            // Overall average reference line (behind bars)
            if (breakdown.overallMeanHours in 0.0..axisMax) {
                val meanY = y(breakdown.overallMeanHours)
                drawLine(
                    color = referenceColor,
                    start = Offset(left, meanY),
                    end = Offset(right, meanY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashedEffect,
                )
            }

            // Bars
            val slotWidth = (right - left) / buckets.size.coerceAtLeast(1)
            val barWidth = (slotWidth * 0.54f).coerceIn(10.dp.toPx(), 34.dp.toPx())
            val barCornerPx = 4.dp.toPx()
            val barRadius = CornerRadius(barCornerPx)

            buckets.forEachIndexed { index, bucket ->
                val centerX = left + slotWidth * (index + 0.5f)
                val isSelected = selectedIndex == index
                val alpha = if (selectedIndex != null && !isSelected) 0.45f else 1f

                if (bucket.hasData) {
                    val barLeft = centerX - barWidth / 2f
                    val totalTop = y(bucket.totalSleepHours)
                    val mainTop = y(bucket.mainSleepHours)
                    val hasNapSegment = bucket.napHours > 0.01

                    if (bucket.mainSleepHours > 0.01) {
                        val mainHeight = (bottom - mainTop).coerceAtLeast(1f)
                        if (hasNapSegment) {
                            drawRect(
                                color = mainColor.copy(alpha = alpha),
                                topLeft = Offset(barLeft, mainTop),
                                size = Size(barWidth, mainHeight),
                            )
                        } else {
                            drawTopRoundedBar(
                                color = mainColor.copy(alpha = alpha),
                                left = barLeft,
                                top = mainTop,
                                width = barWidth,
                                height = mainHeight,
                                cornerRadiusPx = barCornerPx,
                                cornerRadius = barRadius,
                            )
                        }
                    }

                    if (hasNapSegment) {
                        val napHeight = (mainTop - totalTop).coerceAtLeast(1f)
                        drawTopRoundedBar(
                            color = napColor.copy(alpha = alpha),
                            left = barLeft,
                            top = totalTop,
                            width = barWidth,
                            height = napHeight,
                            cornerRadiusPx = barCornerPx,
                            cornerRadius = barRadius,
                        )
                    }

                    if (selectedIndex == null) {
                        textPaint.color = labelColor.toArgb()
                        textPaint.textSize = 9.dp.toPx()
                        textPaint.textAlign = Paint.Align.CENTER
                        drawContext.canvas.nativeCanvas.drawText(
                            "%.1f".format(bucket.totalSleepHours),
                            centerX,
                            (totalTop - 5.dp.toPx()).coerceAtLeast(top + 8.dp.toPx()),
                            textPaint,
                        )
                    }
                }

                // X-axis label
                textPaint.color = (if (isSelected) activeLabelColor else labelColor).toArgb()
                textPaint.textSize = 10.dp.toPx()
                textPaint.textAlign = Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(
                    bucket.label,
                    centerX,
                    bottom + 16.dp.toPx(),
                    textPaint,
                )
            }

            // Tooltip
            selectedIndex?.let { index ->
                val bucket = buckets.getOrNull(index)
                if (bucket != null && bucket.hasData) {
                    val centerX = left + slotWidth * (index + 0.5f)
                    drawDurationTooltip(
                        bucket = bucket,
                        overallMeanHours = breakdown.overallMeanHours,
                        showNapSplit = breakdown.hasNaps,
                        anchorX = centerX,
                        left = left,
                        right = right,
                        top = top,
                        backgroundColor = tooltipBackground,
                        borderColor = tooltipBorder,
                        textColor = tooltipText,
                        titlePaint = titlePaint,
                        detailPaint = textPaint,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MonthlySleepChart(
    breakdown: SleepDurationBreakdown,
    modifier: Modifier = Modifier,
) {
    val buckets = breakdown.buckets
    val axisRange = remember(buckets) { monthlySleepAxisRange(buckets) }
    var selectedIndex by remember(breakdown) { mutableStateOf<Int?>(null) }

    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val titlePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    val colors = DarkHourTheme.colors
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainer
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val activeLabelColor = MaterialTheme.colorScheme.onSurface
    val referenceColor = labelColor.copy(alpha = 0.5f)
    val seriesColor = colors.chartTeal
    val dotOuterColor = colors.chartPeakDotOuter
    val tooltipBackground = colors.chartTooltipBackground
    val tooltipBorder = colors.chartTooltipBorder
    val tooltipText = colors.chartTooltipText

    Surface(
        modifier = modifier.testTag("monthly_sleep_chart"),
        shape = MaterialTheme.shapes.medium,
        color = backgroundColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(buckets) {
                    observeChartPresses(
                        onPosition = { positionX ->
                            selectedIndex = bucketIndexAtX(
                                buckets = buckets,
                                positionX = positionX,
                                plotLeft = 44.dp.toPx(),
                                plotRight = size.width - 14.dp.toPx(),
                            )
                        },
                        onGestureCancelled = { selectedIndex = null },
                    )
                },
        ) {
            if (!breakdown.hasData) {
                drawCenteredMessage("Not enough data", labelColor, textPaint)
                return@Canvas
            }

            val left = 44.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 26.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            if (right <= left || bottom <= top) return@Canvas

            val yMin = axisRange.min
            val yMax = axisRange.max
            val ySpan = (yMax - yMin).coerceAtLeast(0.5)
            val slotWidth = (right - left) / buckets.size.coerceAtLeast(1)

            fun x(index: Int): Float = left + slotWidth * (index + 0.5f)
            fun y(hours: Double): Float =
                bottom - (((hours - yMin) / ySpan) * (bottom - top)).toFloat().coerceIn(0f, bottom - top)

            // Gridlines & Y ticks
            val gridSteps = 4
            for (step in 0..gridSteps) {
                val frac = step.toFloat() / gridSteps
                val lineY = bottom - frac * (bottom - top)
                drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), 1f)
                if (step == 0 || step == gridSteps / 2 || step == gridSteps) {
                    val value = yMin + ySpan * frac
                    textPaint.color = labelColor.toArgb()
                    textPaint.textSize = 10.dp.toPx()
                    textPaint.textAlign = Paint.Align.RIGHT
                    drawContext.canvas.nativeCanvas.drawText(
                        "%.1fh".format(value),
                        left - 8.dp.toPx(),
                        lineY + 3.5.dp.toPx(),
                        textPaint,
                    )
                }
            }

            // Overall mean reference line
            if (breakdown.overallMeanHours in yMin..yMax) {
                val meanY = y(breakdown.overallMeanHours)
                drawLine(
                    color = referenceColor,
                    start = Offset(left, meanY),
                    end = Offset(right, meanY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashedEffect,
                )
            }

            // Connected contiguous segments (handles partial-year ranges cleanly)
            val fillBrush = Brush.verticalGradient(
                colors = listOf(seriesColor.copy(alpha = 0.22f), Color.Transparent),
                startY = top,
                endY = bottom,
            )
            var segStart = -1
            fun flushSegment(endInclusive: Int) {
                if (segStart < 0) return
                if (endInclusive > segStart) {
                    linePath.reset()
                    fillPath.reset()
                    for (i in segStart..endInclusive) {
                        val px = x(i)
                        val py = y(buckets[i].totalSleepHours)
                        if (i == segStart) {
                            linePath.moveTo(px, py)
                            fillPath.moveTo(px, bottom)
                            fillPath.lineTo(px, py)
                        } else {
                            linePath.lineTo(px, py)
                            fillPath.lineTo(px, py)
                        }
                    }
                    fillPath.lineTo(x(endInclusive), bottom)
                    fillPath.close()
                    drawPath(path = fillPath, brush = fillBrush)
                    drawPath(
                        path = linePath,
                        color = seriesColor,
                        style = Stroke(
                            width = 2.25.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
                segStart = -1
            }

            buckets.forEachIndexed { index, bucket ->
                if (bucket.hasData) {
                    if (segStart < 0) segStart = index
                } else {
                    flushSegment(index - 1)
                }
            }
            flushSegment(buckets.lastIndex)

            // X labels & data point dots
            val useFullShortLabels = slotWidth >= 26.dp.toPx()
            buckets.forEachIndexed { index, bucket ->
                val cx = x(index)
                val isSelected = selectedIndex == index
                if (bucket.hasData) {
                    val cy = y(bucket.totalSleepHours)
                    if (isSelected) {
                        drawLine(
                            color = seriesColor.copy(alpha = 0.55f),
                            start = Offset(cx, top),
                            end = Offset(cx, bottom),
                            strokeWidth = 1.dp.toPx(),
                        )
                        drawCircle(dotOuterColor, radius = 5.5.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(seriesColor, radius = 3.5.dp.toPx(), center = Offset(cx, cy))
                    } else {
                        drawCircle(backgroundColor, radius = 4.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(seriesColor, radius = 2.75.dp.toPx(), center = Offset(cx, cy))
                    }
                }
                val xLabel = if (useFullShortLabels) bucket.label else bucket.label.take(1)
                textPaint.color = (if (isSelected) activeLabelColor else labelColor).toArgb()
                textPaint.textSize = 10.dp.toPx()
                textPaint.textAlign = Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(
                    xLabel,
                    cx,
                    bottom + 16.dp.toPx(),
                    textPaint,
                )
            }

            // Tooltip
            selectedIndex?.let { index ->
                val bucket = buckets.getOrNull(index)
                if (bucket != null && bucket.hasData) {
                    drawDurationTooltip(
                        bucket = bucket,
                        overallMeanHours = breakdown.overallMeanHours,
                        showNapSplit = breakdown.hasNaps,
                        anchorX = x(index),
                        left = left,
                        right = right,
                        top = top,
                        backgroundColor = tooltipBackground,
                        borderColor = tooltipBorder,
                        textColor = tooltipText,
                        titlePaint = titlePaint,
                        detailPaint = textPaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendSwatch(label: String, color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(8.dp)) {
            drawCircle(color)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun bucketIndexAtX(
    buckets: List<SleepDurationBucket>,
    positionX: Float,
    plotLeft: Float,
    plotRight: Float,
): Int? {
    if (buckets.isEmpty() || plotRight <= plotLeft || positionX !in plotLeft..plotRight) {
        return null
    }
    val slotWidth = (plotRight - plotLeft) / buckets.size
    val rawIndex = ((positionX - plotLeft) / slotWidth).toInt().coerceIn(0, buckets.lastIndex)
    if (buckets[rawIndex].hasData) return rawIndex
    // Snap to nearest populated bucket if user taps near an empty slot
    return buckets.indices
        .filter { buckets[it].hasData }
        .minByOrNull { abs(it - rawIndex) }
}

private fun DrawScope.drawDurationTooltip(
    bucket: SleepDurationBucket,
    overallMeanHours: Double,
    showNapSplit: Boolean,
    anchorX: Float,
    left: Float,
    right: Float,
    top: Float,
    backgroundColor: Color,
    borderColor: Color,
    textColor: Color,
    titlePaint: Paint,
    detailPaint: Paint,
) {
    val deltaMinutes = ((bucket.totalSleepHours - overallMeanHours) * 60.0).roundToInt()
    val deltaLabel = "${if (deltaMinutes >= 0) "+" else ""}${deltaMinutes}m"
    val title = "${bucket.fullLabel}  %.2f h (%s)".format(bucket.totalSleepHours, deltaLabel)
    val detail = if (showNapSplit) {
        "Main %.2f h · Naps %.2f h · %d d".format(
            bucket.mainSleepHours,
            bucket.napHours,
            bucket.dayCount,
        )
    } else {
        "In bed %.2f h · %d d".format(bucket.timeInBedHours, bucket.dayCount)
    }

    titlePaint.color = textColor.toArgb()
    titlePaint.textSize = 10.5.dp.toPx()
    titlePaint.textAlign = Paint.Align.LEFT

    detailPaint.color = textColor.copy(alpha = 0.8f).toArgb()
    detailPaint.textSize = 9.5.dp.toPx()
    detailPaint.textAlign = Paint.Align.LEFT

    val horizontalPadding = 9.dp.toPx()
    val verticalPadding = 6.dp.toPx()
    val boxWidth = maxOf(titlePaint.measureText(title), detailPaint.measureText(detail)) +
        horizontalPadding * 2
    val boxHeight = 36.dp.toPx()
    val boxLeft = (anchorX - boxWidth / 2f).coerceIn(left, (right - boxWidth).coerceAtLeast(left))
    val boxTop = top + 2.dp.toPx()
    val cornerRadius = CornerRadius(6.dp.toPx())

    drawRoundRect(
        color = backgroundColor.copy(alpha = 0.96f),
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxWidth, boxHeight),
        cornerRadius = cornerRadius,
    )
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxWidth, boxHeight),
        cornerRadius = cornerRadius,
        style = Stroke(width = 1.dp.toPx()),
    )
    drawContext.canvas.nativeCanvas.drawText(
        title,
        boxLeft + horizontalPadding,
        boxTop + verticalPadding + 10.dp.toPx(),
        titlePaint,
    )
    drawContext.canvas.nativeCanvas.drawText(
        detail,
        boxLeft + horizontalPadding,
        boxTop + verticalPadding + 23.dp.toPx(),
        detailPaint,
    )
}

private fun DrawScope.drawTopRoundedBar(
    color: Color,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    cornerRadiusPx: Float,
    cornerRadius: CornerRadius,
) {
    if (height <= cornerRadiusPx * 1.5f) {
        drawRect(
            color = color,
            topLeft = Offset(left, top),
            size = Size(width, height),
        )
        return
    }
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = cornerRadius,
    )
    val squareHeight = (height - cornerRadiusPx).coerceAtLeast(0f).coerceAtMost(cornerRadiusPx)
    if (squareHeight > 0f) {
        drawRect(
            color = color,
            topLeft = Offset(left, top + height - squareHeight),
            size = Size(width, squareHeight),
        )
    }
}

private fun DrawScope.drawCenteredMessage(
    text: String,
    color: Color,
    paint: Paint,
) {
    paint.color = color.toArgb()
    paint.textSize = 14.dp.toPx()
    paint.textAlign = Paint.Align.CENTER
    drawContext.canvas.nativeCanvas.drawText(text, size.width / 2f, size.height / 2f, paint)
}
