package one.aozora.darkhour.ui.export

import android.graphics.Paint
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.stats.Metric
import one.aozora.darkhour.ui.stats.SleepPatternSummary
import one.aozora.darkhour.ui.stats.SleepStagesSummary
import one.aozora.darkhour.ui.stats.StatsChartDrawResources
import one.aozora.darkhour.ui.stats.StatsChartPalette
import one.aozora.darkhour.ui.stats.StatsLegendItem
import one.aozora.darkhour.ui.stats.drawHourlySleepProfileContent
import one.aozora.darkhour.ui.stats.drawPeriodogramContent
import one.aozora.darkhour.ui.stats.drawSleepDurationBarsContent
import one.aozora.darkhour.ui.stats.drawTauYearContent
import one.aozora.darkhour.ui.stats.formatEpisodeDays
import one.aozora.darkhour.ui.stats.formatStageDuration
import one.aozora.darkhour.ui.stats.hourlySleepProfileLegendItems
import one.aozora.darkhour.ui.stats.periodogramLegendItems
import one.aozora.darkhour.ui.stats.sleepDurationLegendItems
import one.aozora.darkhour.ui.stats.yearlyTauLegendItems
import one.aozora.darkhour.ui.theme.DarkHourColors

internal fun DrawScope.drawExportStatsChrome(
    stats: ImageExportStatsSnapshot,
    statsLayout: ImageExportStatsLayout,
    bandTopDp: Float,
    bandBottomDp: Float,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    paints: ImageExportTextPaints,
) {
    val sectionTopPx = statsLayout.sectionTopDp.dp.toPx()
    val sectionHeightPx = (statsLayout.bottomDp - statsLayout.sectionTopDp).dp.toPx()
    drawRect(
        color = colorScheme.surface,
        topLeft = Offset(0f, sectionTopPx),
        size = Size(size.width, sectionHeightPx),
    )

    // Top divider separating actogram and stats
    if (statsLayout.sectionTopDp in (bandTopDp - 4f)..(bandBottomDp + 4f)) {
        drawLine(
            color = colorScheme.outlineVariant.copy(alpha = 0.65f),
            start = Offset(0f, sectionTopPx),
            end = Offset(size.width, sectionTopPx),
            strokeWidth = 1.dp.toPx(),
        )
    }

    // Section title
    if (statsLayout.sectionHeaderYDp <= bandBottomDp && statsLayout.sectionHeaderYDp + 24f >= bandTopDp) {
        paints.bold.color = colorScheme.primary.toArgb()
        paints.bold.textSize = 13.dp.toPx()
        paints.bold.textAlign = Paint.Align.LEFT
        drawContext.canvas.nativeCanvas.drawText(
            "Circadian & sleep statistics",
            ImageExportLayoutDefaults.OuterPaddingDp.dp.toPx(),
            (statsLayout.sectionHeaderYDp + 14f).dp.toPx(),
            paints.bold,
        )
    }

    // Metric cards (6-column single row)
    statsLayout.metricRects.forEachIndexed { index, rect ->
        if (rect.bottom < bandTopDp || rect.top > bandBottomDp) return@forEachIndexed
        val metric = stats.metrics.getOrNull(index) ?: return@forEachIndexed
        drawMetricCard(rect, metric, colorScheme, paints)
    }

    // Sleep stages card
    statsLayout.stagesCardRect?.let { rect ->
        if (rect.bottom >= bandTopDp && rect.top <= bandBottomDp) {
            stats.sleepStagesSummary?.let { stages ->
                drawSleepStagesCard(rect, stages, colorScheme, colors, paints)
            }
        }
    }

    // Sleep episodes card
    statsLayout.episodesCardRect?.let { rect ->
        if (rect.bottom >= bandTopDp && rect.top <= bandBottomDp) {
            stats.sleepPatternSummary?.let { pattern ->
                drawSleepEpisodesCard(rect, pattern, colorScheme, colors, paints)
            }
        }
    }

    // Chart headers + card container backgrounds (chart interiors drawn separately in local coords)
    statsLayout.chartSlots.forEach { slot ->
        if (slot.containerRect.bottom < bandTopDp || slot.containerRect.top > bandBottomDp) {
            return@forEach
        }
        drawChartSlotHeaderAndFrame(slot, stats, colorScheme, colors, paints)
    }
}

internal fun DrawScope.drawExportStatsChart(
    kind: ExportChartKind,
    stats: ImageExportStatsSnapshot,
    palette: StatsChartPalette,
    resources: StatsChartDrawResources,
) {
    when (kind) {
        ExportChartKind.PERIODOGRAM -> drawPeriodogramContent(
            result = stats.periodogram,
            palette = palette,
            resources = resources,
        )
        ExportChartKind.YEARLY_TAU -> {
            val nonEmpty = stats.yearlyTauSeries
                .filter { it.points.isNotEmpty() }
                .sortedByDescending { it.year }
            val minYear = nonEmpty.minOfOrNull { it.year } ?: 0
            val maxYear = nonEmpty.maxOfOrNull { it.year } ?: 0
            drawTauYearContent(
                nonEmptySeries = nonEmpty,
                colorYearRange = minYear..maxYear,
                palette = palette,
                resources = resources,
            )
        }
        ExportChartKind.WEEKDAY_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.weekdaySleepBreakdown,
            palette = palette,
            resources = resources,
        )
        ExportChartKind.MONTHLY_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.monthlySleepBreakdown,
            palette = palette,
            resources = resources,
        )
        ExportChartKind.HOURLY_PROFILE -> drawHourlySleepProfileContent(
            profile = stats.hourlySleepProfile,
            palette = palette,
            resources = resources,
        )
        ExportChartKind.BEDTIME_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.bedtimeSleepBreakdown,
            palette = palette,
            resources = resources,
        )
    }
}

private fun DrawScope.drawCardSurface(
    rect: ExportRectDp,
    containerColor: Color,
    borderColor: Color,
) {
    val topLeft = Offset(rect.left.dp.toPx(), rect.top.dp.toPx())
    val rectSize = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
    val cornerRadius = CornerRadius(10.dp.toPx())
    drawRoundRect(
        color = containerColor,
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = cornerRadius,
    )
    drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = cornerRadius,
        style = Stroke(width = 1.dp.toPx()),
    )
}

private fun DrawScope.drawMetricCard(
    rect: ExportRectDp,
    metric: Metric,
    colorScheme: ColorScheme,
    paints: ImageExportTextPaints,
) {
    drawCardSurface(
        rect = rect,
        containerColor = colorScheme.surfaceContainerHigh,
        borderColor = colorScheme.outline.copy(alpha = 0.14f),
    )
    val padX = 10.dp.toPx()
    val leftPx = rect.left.dp.toPx() + padX
    val maxTextWidthPx = (rect.width.dp.toPx() - padX * 2f).coerceAtLeast(1f)
    val topPx = (rect.top + 12f).dp.toPx()

    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textAlign = Paint.Align.LEFT
    drawTextFitWidth(
        text = metric.label,
        x = leftPx,
        y = topPx + 9.dp.toPx(),
        maxWidthPx = maxTextWidthPx,
        baseTextSizePx = 10.dp.toPx(),
        minTextSizePx = 7.5.dp.toPx(),
        paint = paints.regular,
    )

    paints.tabularBold.color = colorScheme.onSurface.toArgb()
    paints.tabularBold.textAlign = Paint.Align.LEFT
    drawTextFitWidth(
        text = metric.value,
        x = leftPx,
        y = topPx + 32.dp.toPx(),
        maxWidthPx = maxTextWidthPx,
        baseTextSizePx = 17.dp.toPx(),
        minTextSizePx = 12.dp.toPx(),
        paint = paints.tabularBold,
    )

    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textAlign = Paint.Align.LEFT
    drawTextFitWidth(
        text = metric.detail,
        x = leftPx,
        y = topPx + 49.dp.toPx(),
        maxWidthPx = maxTextWidthPx,
        baseTextSizePx = 9.5.dp.toPx(),
        minTextSizePx = 7.5.dp.toPx(),
        paint = paints.regular,
    )
}

private fun DrawScope.drawSleepStagesCard(
    rect: ExportRectDp,
    summary: SleepStagesSummary,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    paints: ImageExportTextPaints,
) {
    drawBreakdownCard(
        rect = rect,
        title = "Sleep stages",
        segments = listOf(
            summary.deepPercent to colors.sleepDeep,
            summary.remPercent to colors.sleepRem,
            summary.lightPercent to colors.sleepLight,
        ),
        columns = listOf(
            Triple("Deep ${summary.deepPercent}%", "${formatStageDuration(summary.deepMinutesPerDay)} / day", colors.sleepDeep),
            Triple("REM ${summary.remPercent}%", "${formatStageDuration(summary.remMinutesPerDay)} / day", colors.sleepRem),
            Triple("Light ${summary.lightPercent}%", "${formatStageDuration(summary.lightMinutesPerDay)} / day", colors.sleepLight),
        ),
        colorScheme = colorScheme,
        paints = paints,
    )
}

private fun DrawScope.drawSleepEpisodesCard(
    rect: ExportRectDp,
    summary: SleepPatternSummary,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    paints: ImageExportTextPaints,
) {
    drawBreakdownCard(
        rect = rect,
        title = "Sleep episodes per day",
        segments = listOf(
            summary.singleSleepPercent to colors.chartTeal,
            summary.twoSleepPercent to colors.circadianForecast,
            summary.threePlusSleepPercent to colors.chartThreshold,
        ),
        columns = listOf(
            Triple("Single ${summary.singleSleepPercent}%", formatEpisodeDays(summary.singleSleepDays), colors.chartTeal),
            Triple("2 sleeps ${summary.twoSleepPercent}%", formatEpisodeDays(summary.twoSleepDays), colors.circadianForecast),
            Triple("3+ ${summary.threePlusSleepPercent}%", formatEpisodeDays(summary.threePlusSleepDays), colors.chartThreshold),
        ),
        colorScheme = colorScheme,
        paints = paints,
    )
}

private fun DrawScope.drawBreakdownCard(
    rect: ExportRectDp,
    title: String,
    segments: List<Pair<Int, Color>>,
    columns: List<Triple<String, String, Color>>,
    colorScheme: ColorScheme,
    paints: ImageExportTextPaints,
) {
    drawCardSurface(
        rect = rect,
        containerColor = colorScheme.surfaceContainerHigh,
        borderColor = colorScheme.outline.copy(alpha = 0.14f),
    )
    val padX = 14.dp.toPx()
    val leftPx = rect.left.dp.toPx() + padX
    val innerWidthPx = rect.width.dp.toPx() - padX * 2f
    val topPx = rect.top.dp.toPx() + 14.dp.toPx()

    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textSize = 11.dp.toPx()
    paints.regular.textAlign = Paint.Align.LEFT
    drawContext.canvas.nativeCanvas.drawText(title, leftPx, topPx + 10.dp.toPx(), paints.regular)

    val barTop = topPx + 20.dp.toPx()
    val barHeight = 10.dp.toPx()
    drawStackedBar(
        leftPx = leftPx,
        topPx = barTop,
        widthPx = innerWidthPx,
        heightPx = barHeight,
        segments = segments,
    )

    val colWidth = innerWidthPx / columns.size.coerceAtLeast(1)
    val legendTop = barTop + barHeight + 14.dp.toPx()
    columns.forEachIndexed { idx, item ->
        drawBreakdownColumn(
            x = leftPx + idx * colWidth,
            topY = legendTop,
            title = item.first,
            subtitle = item.second,
            dotColor = item.third,
            colorScheme = colorScheme,
            paints = paints,
        )
    }
}

private fun DrawScope.drawStackedBar(
    leftPx: Float,
    topPx: Float,
    widthPx: Float,
    heightPx: Float,
    segments: List<Pair<Int, Color>>,
) {
    val total = segments.sumOf { it.first.coerceAtLeast(0) }.coerceAtLeast(1)
    val radius = heightPx / 2f
    clipRect(left = leftPx, top = topPx, right = leftPx + widthPx, bottom = topPx + heightPx) {
        var cursorX = leftPx
        segments.forEachIndexed { idx, segment ->
            val weight = segment.first
            val color = segment.second
            if (weight <= 0) return@forEachIndexed
            val segWidth = if (idx == segments.lastIndex) {
                (leftPx + widthPx - cursorX).coerceAtLeast(0f)
            } else {
                widthPx * weight / total.toFloat()
            }
            if (segWidth > 0f) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cursorX, topPx),
                    size = Size(segWidth + if (idx < segments.lastIndex) radius else 0f, heightPx),
                    cornerRadius = CornerRadius(
                        if (cursorX == leftPx || idx == segments.lastIndex) radius else 0f,
                    ),
                )
                cursorX += segWidth
            }
        }
    }
}

private fun DrawScope.drawBreakdownColumn(
    x: Float,
    topY: Float,
    title: String,
    subtitle: String,
    dotColor: Color,
    colorScheme: ColorScheme,
    paints: ImageExportTextPaints,
) {
    val dotRadius = 3.5.dp.toPx()
    drawCircle(
        color = dotColor,
        radius = dotRadius,
        center = Offset(x + dotRadius, topY + 5.dp.toPx()),
    )
    paints.regular.color = colorScheme.onSurface.toArgb()
    paints.regular.textSize = 10.5.dp.toPx()
    paints.regular.textAlign = Paint.Align.LEFT
    drawContext.canvas.nativeCanvas.drawText(title, x + dotRadius * 2f + 4.dp.toPx(), topY + 9.dp.toPx(), paints.regular)

    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textSize = 10.dp.toPx()
    drawContext.canvas.nativeCanvas.drawText(subtitle, x, topY + 24.dp.toPx(), paints.regular)
}

private fun DrawScope.drawChartSlotHeaderAndFrame(
    slot: ExportChartSlot,
    stats: ImageExportStatsSnapshot,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    paints: ImageExportTextPaints,
) {
    val leftPx = slot.containerRect.left.dp.toPx()
    val rightPx = slot.containerRect.right.dp.toPx()
    val topPx = slot.containerRect.top.dp.toPx()

    // Title & right-aligned summary
    paints.bold.color = colorScheme.onSurface.toArgb()
    paints.bold.textSize = 12.dp.toPx()
    paints.bold.textAlign = Paint.Align.LEFT
    drawContext.canvas.nativeCanvas.drawText(slot.title, leftPx, topPx + 12.dp.toPx(), paints.bold)

    slot.rightLabel?.let { rightText ->
        paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
        paints.regular.textSize = 10.dp.toPx()
        paints.regular.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(rightText, rightPx, topPx + 12.dp.toPx(), paints.regular)
    }

    // Compact legend swatches directly under the chart title
    val legendSwatches = chartSlotLegendItems(slot.kind, stats, colors)
    if (legendSwatches.isNotEmpty()) {
        val swatchY = topPx + 24.dp.toPx()
        var cursorX = leftPx
        val dotRadius = 3.5.dp.toPx()
        paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
        paints.regular.textSize = 9.5.dp.toPx()
        paints.regular.textAlign = Paint.Align.LEFT
        legendSwatches.forEach { item ->
            val needed = dotRadius * 2f + 4.dp.toPx() + paints.regular.measureText(item.label)
            if (cursorX + needed <= rightPx) {
                drawCircle(
                    color = item.color,
                    radius = dotRadius,
                    center = Offset(cursorX + dotRadius, swatchY - 3.dp.toPx()),
                )
                cursorX += dotRadius * 2f + 4.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(item.label, cursorX, swatchY, paints.regular)
                cursorX += paints.regular.measureText(item.label) + 10.dp.toPx()
            }
        }
    }

    // Rounded chart background & border
    drawCardSurface(
        rect = slot.chartRect,
        containerColor = colorScheme.surfaceContainer,
        borderColor = colorScheme.outline.copy(alpha = 0.14f),
    )
}

private fun chartSlotLegendItems(
    kind: ExportChartKind,
    stats: ImageExportStatsSnapshot,
    colors: DarkHourColors,
): List<StatsLegendItem> = when (kind) {
    ExportChartKind.PERIODOGRAM -> periodogramLegendItems(colors)
    ExportChartKind.YEARLY_TAU -> yearlyTauLegendItems(stats.yearlyTauSeries, colors)
    ExportChartKind.WEEKDAY_SLEEP -> sleepDurationLegendItems(stats.weekdaySleepBreakdown, colors)
    ExportChartKind.MONTHLY_SLEEP -> sleepDurationLegendItems(stats.monthlySleepBreakdown, colors)
    ExportChartKind.BEDTIME_SLEEP -> sleepDurationLegendItems(stats.bedtimeSleepBreakdown, colors)
    ExportChartKind.HOURLY_PROFILE -> hourlySleepProfileLegendItems(stats.hourlySleepProfile, colors)
}
