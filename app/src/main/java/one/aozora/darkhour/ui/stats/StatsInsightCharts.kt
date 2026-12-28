package one.aozora.darkhour.ui.stats

import android.graphics.Paint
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
                Text(
                    text = "Avg %d%%".format(profile.overallMeanPercent.roundToInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val legendItems = hourlySleepProfileLegendItems(profile, colors)
        if (legendItems.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                legendItems.forEach { item ->
                    ChartLegendSwatch(label = item.label, color = item.color)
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
    val axisMaxPercent = remember(profile) { hourlyProfileAxisMax(profile) }
    var selectedHour by remember(profile) { mutableStateOf<Int?>(null) }
    val resources = remember { StatsChartDrawResources() }
    val palette = rememberStatsChartPalette()

    Surface(
        modifier = modifier.testTag("hourly_sleep_profile_chart"),
        shape = MaterialTheme.shapes.medium,
        color = palette.background,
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
            drawHourlySleepProfileContent(
                profile = profile,
                palette = palette,
                resources = resources,
                axisMaxPercent = axisMaxPercent,
                selectedHour = selectedHour,
            )
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHourlySleepProfileContent(
    profile: HourlySleepProfile,
    palette: StatsChartPalette,
    resources: StatsChartDrawResources = StatsChartDrawResources(),
    axisMaxPercent: Double = hourlyProfileAxisMax(profile),
    selectedHour: Int? = null,
) {
    val textPaint = resources.textPaint
    val titlePaint = resources.titlePaint
    val points = profile.points
    if (!profile.hasData || points.size < 24) {
        drawCenteredMessage("Not enough data", palette.label, textPaint)
        return
    }

    val left = 44.dp.toPx()
    val right = size.width - 14.dp.toPx()
    val top = 26.dp.toPx()
    val bottom = size.height - 28.dp.toPx()
    if (right <= left || bottom <= top) return

    fun x(hourPos: Float): Float = left + (hourPos / 24f) * (right - left)
    fun y(percent: Double): Float =
        bottom - (percent.coerceIn(0.0, axisMaxPercent) / axisMaxPercent * (bottom - top)).toFloat()

    // Horizontal gridlines & Y ticks
    val gridSteps = 4
    for (step in 0..gridSteps) {
        val frac = step.toFloat() / gridSteps
        val lineY = bottom - frac * (bottom - top)
        drawLine(palette.grid, Offset(left, lineY), Offset(right, lineY), 1f)
        if (step == 0 || step == gridSteps / 2 || step == gridSteps) {
            val value = (axisMaxPercent * frac).roundToInt()
            textPaint.color = palette.label.toArgb()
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
            drawLine(palette.grid, Offset(lineX, top), Offset(lineX, bottom), 1f)
        }
        textPaint.color = palette.label.toArgb()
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

    // Overall 24-hour average baseline (behind curves)
    if (profile.overallMeanPercent in 0.0..axisMaxPercent) {
        val meanY = y(profile.overallMeanPercent)
        drawLine(
            color = palette.reference,
            start = Offset(left, meanY),
            end = Offset(right, meanY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = resources.dashed8,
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
        drawSeries(
            resources.secondaryPath,
            resources.secondaryFillPath,
            palette.forecastAmber,
            HourlySleepPoint::weekendPercent,
        )
    }
    if (profile.weekdayDays > 0) {
        drawSeries(
            resources.primaryPath,
            resources.primaryFillPath,
            palette.seriesTeal,
            HourlySleepPoint::weekdayPercent,
        )
    }

    selectedHour?.let { hour ->
        val point = points.getOrNull(hour) ?: return@let
        val cursorX = x(hour + 0.5f)
        drawLine(
            color = palette.label.copy(alpha = 0.45f),
            start = Offset(cursorX, top),
            end = Offset(cursorX, bottom),
            strokeWidth = 1.dp.toPx(),
        )
        if (profile.weekendDays > 0) {
            val cy = y(point.weekendPercent)
            drawCircle(palette.peakDotOuter, radius = 5.dp.toPx(), center = Offset(cursorX, cy))
            drawCircle(palette.forecastAmber, radius = 3.dp.toPx(), center = Offset(cursorX, cy))
        }
        if (profile.weekdayDays > 0) {
            val cy = y(point.weekdayPercent)
            drawCircle(palette.peakDotOuter, radius = 5.dp.toPx(), center = Offset(cursorX, cy))
            drawCircle(palette.seriesTeal, radius = 3.dp.toPx(), center = Offset(cursorX, cy))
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
            backgroundColor = palette.tooltipBackground,
            borderColor = palette.tooltipBorder,
            textColor = palette.tooltipText,
            titlePaint = titlePaint,
            detailPaint = textPaint,
        )
    }
}

internal fun hourlyProfileAxisMax(profile: HourlySleepProfile): Double {
    val maxVal = profile.points.maxOfOrNull { p ->
        maxOf(
            if (profile.weekdayDays > 0) p.weekdayPercent else 0.0,
            if (profile.weekendDays > 0) p.weekendPercent else 0.0,
        )
    } ?: 0.0
    return (ceil(maxVal / 20.0) * 20.0).coerceIn(80.0, 100.0)
}

internal fun hourlyProfileHourAtX(
    positionX: Float,
    plotLeft: Float,
    plotRight: Float,
): Int? {
    if (plotRight <= plotLeft || positionX !in plotLeft..plotRight) return null
    return ((positionX - plotLeft) / (plotRight - plotLeft) * 24f).toInt().coerceIn(0, 23)
}
