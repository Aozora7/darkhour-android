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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.theme.DarkHourTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val HOURLY_PROFILE_TICKS = listOf(0, 6, 12, 18, 24)

@Composable
internal fun HourlySleepProfileSection(
    profile: HourlySleepProfile,
    modifier: Modifier = Modifier,
) {
    val colors = DarkHourTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "24-hour sleep profile",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (profile.hasData) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (profile.weekdayDays > 0) {
                        ChartLegendSwatch(label = "Weekdays", color = colors.chartTeal)
                    }
                    if (profile.weekendDays > 0) {
                        ChartLegendSwatch(label = "Weekends", color = colors.circadianForecast)
                    }
                }
            }
        }
        HourlySleepProfileChart(
            profile = profile,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )
    }
}

@Composable
internal fun HourlySleepProfileChart(
    profile: HourlySleepProfile,
    modifier: Modifier = Modifier,
) {
    val points = profile.points
    val axisMaxPercent = remember(points, profile.weekdayDays, profile.weekendDays) {
        val maxVal = points.maxOfOrNull { p ->
            maxOf(
                if (profile.weekdayDays > 0) p.weekdayPercent else 0.0,
                if (profile.weekendDays > 0) p.weekendPercent else 0.0,
            )
        } ?: 0.0
        (ceil((maxVal + 5.0) / 20.0) * 20.0).coerceIn(40.0, 100.0)
    }
    var selectedHour by remember(profile) { mutableStateOf<Int?>(null) }

    val weekdayLine = remember { Path() }
    val weekdayFill = remember { Path() }
    val weekendLine = remember { Path() }
    val weekendFill = remember { Path() }
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val titlePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }

    val colors = DarkHourTheme.colors
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainer
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val weekdayColor = colors.chartTeal
    val weekendColor = colors.circadianForecast
    val dotOuterColor = colors.chartPeakDotOuter
    val tooltipBackground = colors.chartTooltipBackground
    val tooltipBorder = colors.chartTooltipBorder
    val tooltipText = colors.chartTooltipText

    Surface(
        modifier = modifier.testTag("hourly_sleep_profile_chart"),
        shape = MaterialTheme.shapes.medium,
        color = backgroundColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(profile) {
                    observeChartPresses(
                        onPosition = { positionX ->
                            selectedHour = hourlyProfileHourAtX(
                                positionX = positionX,
                                plotLeft = 44.dp.toPx(),
                                plotRight = size.width - 14.dp.toPx(),
                            )
                        },
                        onGestureCancelled = { selectedHour = null },
                    )
                },
        ) {
            if (!profile.hasData || points.size < 24) {
                drawCenteredMessage("Not enough data", labelColor, textPaint)
                return@Canvas
            }

            val left = 44.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 26.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            if (right <= left || bottom <= top) return@Canvas

            fun x(hourPos: Float): Float = left + (hourPos / 24f) * (right - left)
            fun y(percent: Double): Float =
                bottom - (percent.coerceIn(0.0, axisMaxPercent) / axisMaxPercent * (bottom - top)).toFloat()

            // Horizontal gridlines & Y ticks
            val gridSteps = 4
            for (step in 0..gridSteps) {
                val frac = step.toFloat() / gridSteps
                val lineY = bottom - frac * (bottom - top)
                drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), 1f)
                if (step == 0 || step == gridSteps / 2 || step == gridSteps) {
                    val value = (axisMaxPercent * frac).roundToInt()
                    textPaint.color = labelColor.toArgb()
                    textPaint.textSize = 10.dp.toPx()
                    textPaint.textAlign = Paint.Align.RIGHT
                    drawContext.canvas.nativeCanvas.drawText(
                        "$value%",
                        left - 8.dp.toPx(),
                        lineY + 3.5.dp.toPx(),
                        textPaint,
                    )
                }
            }

            // Vertical clock hour gridlines & labels
            HOURLY_PROFILE_TICKS.forEach { tick ->
                val lineX = x(tick.toFloat())
                if (tick in 1..23) {
                    drawLine(gridColor, Offset(lineX, top), Offset(lineX, bottom), 1f)
                }
                textPaint.color = labelColor.toArgb()
                textPaint.textSize = 10.dp.toPx()
                textPaint.textAlign = when (tick) {
                    0 -> Paint.Align.LEFT
                    24 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "%02d".format(tick),
                    lineX,
                    bottom + 16.dp.toPx(),
                    textPaint,
                )
            }

            fun drawSeries(
                line: Path,
                fill: Path,
                color: Color,
                valueOf: (HourlySleepPoint) -> Double,
            ) {
                line.reset()
                fill.reset()
                // Wrap smoothly across midnight (0.0 -> 0.5 .. 23.5 -> 24.0)
                val boundaryVal = (valueOf(points[0]) + valueOf(points[23])) / 2.0
                val startY = y(boundaryVal)
                line.moveTo(x(0f), startY)
                fill.moveTo(x(0f), bottom)
                fill.lineTo(x(0f), startY)
                for (i in 0 until 24) {
                    val px = x(i + 0.5f)
                    val py = y(valueOf(points[i]))
                    line.lineTo(px, py)
                    fill.lineTo(px, py)
                }
                line.lineTo(x(24f), startY)
                fill.lineTo(x(24f), startY)
                fill.lineTo(x(24f), bottom)
                fill.close()

                drawPath(
                    path = fill,
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.16f), Color.Transparent),
                        startY = top,
                        endY = bottom,
                    ),
                )
                drawPath(
                    path = line,
                    color = color,
                    style = Stroke(
                        width = 2.25.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            if (profile.weekendDays > 0) {
                drawSeries(weekendLine, weekendFill, weekendColor, HourlySleepPoint::weekendPercent)
            }
            if (profile.weekdayDays > 0) {
                drawSeries(weekdayLine, weekdayFill, weekdayColor, HourlySleepPoint::weekdayPercent)
            }

            selectedHour?.let { hour ->
                val point = points.getOrNull(hour) ?: return@let
                val cursorX = x(hour + 0.5f)
                drawLine(
                    color = labelColor.copy(alpha = 0.45f),
                    start = Offset(cursorX, top),
                    end = Offset(cursorX, bottom),
                    strokeWidth = 1.dp.toPx(),
                )
                if (profile.weekendDays > 0) {
                    val cy = y(point.weekendPercent)
                    drawCircle(dotOuterColor, radius = 5.dp.toPx(), center = Offset(cursorX, cy))
                    drawCircle(weekendColor, radius = 3.dp.toPx(), center = Offset(cursorX, cy))
                }
                if (profile.weekdayDays > 0) {
                    val cy = y(point.weekdayPercent)
                    drawCircle(dotOuterColor, radius = 5.dp.toPx(), center = Offset(cursorX, cy))
                    drawCircle(weekdayColor, radius = 3.dp.toPx(), center = Offset(cursorX, cy))
                }

                val title = "%02d:00–%02d:00  (%d%% asleep)".format(
                    hour,
                    (hour + 1) % 24,
                    point.overallPercent.roundToInt(),
                )
                val detail = buildString {
                    if (profile.weekdayDays > 0) {
                        append("Weekdays ${point.weekdayPercent.roundToInt()}%")
                    }
                    if (profile.weekdayDays > 0 && profile.weekendDays > 0) {
                        append(" · ")
                    }
                    if (profile.weekendDays > 0) {
                        append("Weekends ${point.weekendPercent.roundToInt()}%")
                    }
                }
                drawTwoLineTooltip(
                    title = title,
                    detail = detail,
                    anchorX = cursorX,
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

@Composable
internal fun PhaseDriftChartSection(
    breakdown: PhaseDriftBreakdown,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Drift by sleep midpoint",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (breakdown.totalTransitions > 0) {
                val med = breakdown.overallMedianDriftMinutes.roundToInt()
                Text(
                    text = "Median ${if (med >= 0) "+" else ""}${med}m/d",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        PhaseDriftChart(
            breakdown = breakdown,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )
    }
}

@Composable
internal fun PhaseDriftChart(
    breakdown: PhaseDriftBreakdown,
    modifier: Modifier = Modifier,
) {
    val buckets = breakdown.buckets
    val axisRange = remember(buckets) { phaseDriftAxisRange(buckets) }
    var selectedIndex by remember(breakdown) { mutableStateOf<Int?>(null) }

    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val titlePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    val colors = DarkHourTheme.colors
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainer
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val activeLabelColor = MaterialTheme.colorScheme.onSurface
    val referenceColor = labelColor.copy(alpha = 0.5f)
    val delayColor = colors.circadianObserved
    val advanceColor = colors.chartTeal
    val tooltipBackground = colors.chartTooltipBackground
    val tooltipBorder = colors.chartTooltipBorder
    val tooltipText = colors.chartTooltipText

    Surface(
        modifier = modifier.testTag("phase_drift_chart"),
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
                            selectedIndex = phaseDriftIndexAtX(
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
            if (breakdown.totalTransitions == 0) {
                drawCenteredMessage("Not enough data", labelColor, textPaint)
                return@Canvas
            }

            val left = 44.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 26.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            if (right <= left || bottom <= top) return@Canvas

            val yMin = axisRange.minMinutes
            val yMax = axisRange.maxMinutes
            val ySpan = (yMax - yMin).coerceAtLeast(30.0)
            fun y(minutes: Double): Float =
                bottom - (((minutes - yMin) / ySpan) * (bottom - top)).toFloat().coerceIn(0f, bottom - top)

            // Horizontal gridlines & Y ticks
            val gridSteps = 4
            for (step in 0..gridSteps) {
                val frac = step.toFloat() / gridSteps
                val lineY = bottom - frac * (bottom - top)
                drawLine(gridColor, Offset(left, lineY), Offset(right, lineY), 1f)
                if (step == 0 || step == gridSteps / 2 || step == gridSteps) {
                    val value = (yMin + ySpan * frac).roundToInt()
                    textPaint.color = labelColor.toArgb()
                    textPaint.textSize = 10.dp.toPx()
                    textPaint.textAlign = Paint.Align.RIGHT
                    val formatted = if (value > 0) "+${value}m" else "${value}m"
                    drawContext.canvas.nativeCanvas.drawText(
                        formatted,
                        left - 8.dp.toPx(),
                        lineY + 3.5.dp.toPx(),
                        textPaint,
                    )
                }
            }

            val zeroY = y(0.0)
            if (yMin < 0.0 && yMax > 0.0) {
                drawLine(zeroLineColor, Offset(left, zeroY), Offset(right, zeroY), 1.25.dp.toPx())
            }

            // Median drift reference line (behind bars)
            if (breakdown.overallMedianDriftMinutes in yMin..yMax) {
                val medY = y(breakdown.overallMedianDriftMinutes)
                drawLine(
                    color = referenceColor,
                    start = Offset(left, medY),
                    end = Offset(right, medY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashedEffect,
                )
            }

            // Bars
            val slotWidth = (right - left) / buckets.size.coerceAtLeast(1)
            val barWidth = (slotWidth * 0.56f).coerceIn(10.dp.toPx(), 34.dp.toPx())
            val barCornerPx = 3.5.dp.toPx()
            val barRadius = CornerRadius(barCornerPx)

            buckets.forEachIndexed { index, bucket ->
                val centerX = left + slotWidth * (index + 0.5f)
                val isSelected = selectedIndex == index
                val alpha = if (selectedIndex != null && !isSelected) 0.45f else 1f

                if (bucket.hasData) {
                    val barLeft = centerX - barWidth / 2f
                    val valY = y(bucket.medianDriftMinutes)
                    val color = (if (bucket.medianDriftMinutes >= 0.0) delayColor else advanceColor)
                        .copy(alpha = alpha)

                    if (bucket.medianDriftMinutes >= 0.0) {
                        val height = (zeroY - valY).coerceAtLeast(2f)
                        drawTopRoundedBar(
                            color = color,
                            left = barLeft,
                            top = zeroY - height,
                            width = barWidth,
                            height = height,
                            cornerRadiusPx = barCornerPx,
                            cornerRadius = barRadius,
                        )
                    } else {
                        val height = (valY - zeroY).coerceAtLeast(2f)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(barLeft, zeroY),
                            size = Size(barWidth, height),
                            cornerRadius = barRadius,
                        )
                    }

                    if (selectedIndex == null) {
                        val rounded = bucket.medianDriftMinutes.roundToInt()
                        val label = if (rounded > 0) "+$rounded" else "$rounded"
                        textPaint.color = labelColor.toArgb()
                        textPaint.textSize = 9.dp.toPx()
                        textPaint.textAlign = Paint.Align.CENTER
                        val labelY = if (bucket.medianDriftMinutes >= 0.0) {
                            (valY - 5.dp.toPx()).coerceAtLeast(top + 8.dp.toPx())
                        } else {
                            (valY + 12.dp.toPx()).coerceAtMost(bottom - 2.dp.toPx())
                        }
                        drawContext.canvas.nativeCanvas.drawText(label, centerX, labelY, textPaint)
                    }
                }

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

            selectedIndex?.let { index ->
                val bucket = buckets.getOrNull(index)
                if (bucket != null && bucket.hasData) {
                    val medRounded = bucket.medianDriftMinutes.roundToInt()
                    val meanRounded = bucket.meanDriftMinutes.roundToInt()
                    val tauHours = 24.0 + bucket.medianDriftMinutes / 60.0
                    val title = "${bucket.fullLabel}  ${if (medRounded >= 0) "+" else ""}${medRounded}m/d (%.2f h)".format(tauHours)
                    val detail = "Mean ${if (meanRounded >= 0) "+" else ""}${meanRounded}m/d · ${bucket.transitionCount} cycles"
                    drawTwoLineTooltip(
                        title = title,
                        detail = detail,
                        anchorX = left + slotWidth * (index + 0.5f),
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

internal fun hourlyProfileHourAtX(
    positionX: Float,
    plotLeft: Float,
    plotRight: Float,
): Int? {
    if (plotRight <= plotLeft || positionX !in plotLeft..plotRight) return null
    return ((positionX - plotLeft) / (plotRight - plotLeft) * 24f).toInt().coerceIn(0, 23)
}

internal fun phaseDriftIndexAtX(
    buckets: List<PhaseDriftBucket>,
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
    return buckets.indices
        .filter { buckets[it].hasData }
        .minByOrNull { abs(it - rawIndex) }
}
