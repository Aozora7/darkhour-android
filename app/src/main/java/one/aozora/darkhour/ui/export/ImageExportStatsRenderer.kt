package one.aozora.darkhour.ui.export

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.actogram.ActogramColorMode
import one.aozora.darkhour.ui.stats.Metric
import one.aozora.darkhour.ui.stats.SleepDurationBreakdown
import one.aozora.darkhour.ui.stats.SleepPatternSummary
import one.aozora.darkhour.ui.stats.SleepStagesSummary
import one.aozora.darkhour.ui.stats.yearGradientColor
import one.aozora.darkhour.ui.theme.DarkHourColors
import kotlin.math.roundToInt

internal sealed interface ExportLegendEntry {
    data class Swatch(val label: String, val color: Color) : ExportLegendEntry
    data class ScoreGradient(
        val lowLabel: String,
        val highLabel: String,
        val lowColor: Color,
        val highColor: Color,
    ) : ExportLegendEntry
}

internal class ImageExportTextPaints {
    val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.SANS_SERIF
    }
    val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val tabularBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
}

internal fun buildHeaderLegendEntries(
    content: ImageExportContent,
    colors: DarkHourColors,
): List<ExportLegendEntry> = buildList {
    when (content.displayOptions.colorMode) {
        ActogramColorMode.STAGES -> {
            add(ExportLegendEntry.Swatch("Deep", colors.sleepDeep))
            add(ExportLegendEntry.Swatch("Light", colors.sleepLight))
            add(ExportLegendEntry.Swatch("REM", colors.sleepRem))
            add(ExportLegendEntry.Swatch("Wake", colors.sleepWake))
        }
        ActogramColorMode.SLEEP_SCORE -> {
            add(
                ExportLegendEntry.ScoreGradient(
                    lowLabel = "Score low",
                    highLabel = "high",
                    lowColor = colors.sleepScoreLow,
                    highColor = colors.sleepScoreHigh,
                ),
            )
        }
        ActogramColorMode.SOLID -> {
            if (content.request.settings.includeNaps) {
                add(ExportLegendEntry.Swatch("Main sleep", colors.sleepSolid))
                add(ExportLegendEntry.Swatch("Nap", colors.napSolid))
            } else {
                add(ExportLegendEntry.Swatch("Sleep", colors.sleepSolid))
            }
        }
    }
    if (content.displayOptions.showCircadianOverlay) {
        add(ExportLegendEntry.Swatch("Circadian", colors.circadianObserved))
        if (content.hasForecastOverlays) {
            add(ExportLegendEntry.Swatch("Forecast", colors.circadianForecast))
        }
    }
    if (content.displayOptions.showSchedule) {
        content.scheduleLegendItems.forEach { schedule ->
            add(ExportLegendEntry.Swatch(schedule.label, Color(schedule.color)))
        }
    }
}

internal fun layoutHeaderLegendLines(
    entries: List<ExportLegendEntry>,
    maxWidthPx: Float,
    density: Float,
    paint: Paint,
): List<List<ExportLegendEntry>> {
    if (entries.isEmpty()) return listOf(emptyList())
    paint.textSize = 10f * density
    val itemGapPx = 14f * density
    val lines = mutableListOf<MutableList<ExportLegendEntry>>()
    var currentLine = mutableListOf<ExportLegendEntry>()
    var currentWidth = 0f

    entries.forEach { entry ->
        val entryWidth = measureLegendEntryWidthPx(entry, density, paint)
        val needed = if (currentLine.isEmpty()) entryWidth else itemGapPx + entryWidth
        if (currentLine.isNotEmpty() && currentWidth + needed > maxWidthPx) {
            lines += currentLine
            currentLine = mutableListOf(entry)
            currentWidth = entryWidth
        } else {
            currentLine += entry
            currentWidth += needed
        }
    }
    if (currentLine.isNotEmpty()) lines += currentLine
    return lines
}

private fun measureLegendEntryWidthPx(
    entry: ExportLegendEntry,
    density: Float,
    paint: Paint,
): Float = when (entry) {
    is ExportLegendEntry.Swatch -> {
        val swatch = 8f * density
        val gap = 5f * density
        swatch + gap + paint.measureText(entry.label)
    }
    is ExportLegendEntry.ScoreGradient -> {
        val barWidth = 30f * density
        val gap = 5f * density
        paint.measureText(entry.lowLabel) + gap + barWidth + gap + paint.measureText(entry.highLabel)
    }
}

internal fun DrawScope.drawExportHeader(
    content: ImageExportContent,
    legendLines: List<List<ExportLegendEntry>>,
    headerHeightDp: Float,
    colorScheme: ColorScheme,
    paints: ImageExportTextPaints,
) {
    val paddingPx = ImageExportLayoutDefaults.OuterPaddingDp.dp.toPx()
    val topPaddingPx = ImageExportLayoutDefaults.HeaderTopPaddingDp.dp.toPx()
    val headerHeightPx = headerHeightDp.dp.toPx()

    drawRect(
        color = colorScheme.surface,
        topLeft = Offset.Zero,
        size = Size(size.width, headerHeightPx),
    )

    // Top row: App name & version on left, Tau summary on right
    paints.bold.color = colorScheme.onSurface.toArgb()
    paints.bold.textSize = 16.dp.toPx()
    paints.bold.textAlign = Paint.Align.LEFT
    val titleBaseline = topPaddingPx + 14.dp.toPx()
    drawContext.canvas.nativeCanvas.drawText(
        content.request.appVersionLabel,
        paddingPx,
        titleBaseline,
        paints.bold,
    )

    content.headerTauLabel?.let { tauText ->
        paints.tabularBold.color = colorScheme.primary.toArgb()
        paints.tabularBold.textSize = 12.dp.toPx()
        paints.tabularBold.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(
            tauText,
            size.width - paddingPx,
            titleBaseline,
            paints.tabularBold,
        )
    }

    // Second row: Date range + compact metadata
    val subtitleBaseline = titleBaseline + 18.dp.toPx()
    paints.bold.color = colorScheme.onSurface.toArgb()
    paints.bold.textSize = 11.dp.toPx()
    paints.bold.textAlign = Paint.Align.LEFT
    drawContext.canvas.nativeCanvas.drawText(
        content.headerDateRangeLabel,
        paddingPx,
        subtitleBaseline,
        paints.bold,
    )
    val dateRangeWidth = paints.bold.measureText(content.headerDateRangeLabel)

    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textSize = 10.5.dp.toPx()
    paints.regular.textAlign = Paint.Align.LEFT
    drawContext.canvas.nativeCanvas.drawText(
        "  ·  ${content.headerMetaLabel}",
        paddingPx + dateRangeWidth,
        subtitleBaseline,
        paints.regular,
    )

    // Legend rows
    val legendStartY = topPaddingPx + ImageExportLayoutDefaults.HeaderTitleBlockDp.dp.toPx()
    val legendRowHeight = ImageExportLayoutDefaults.LegendRowHeightDp.dp.toPx()
    paints.regular.textSize = 10.dp.toPx()
    paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
    paints.regular.textAlign = Paint.Align.LEFT
    val textVerticalOffset = -(paints.regular.ascent() + paints.regular.descent()) / 2f
    val swatchSize = 8.dp.toPx()
    val swatchCorner = CornerRadius(2.dp.toPx())
    val gap = 5.dp.toPx()
    val itemGap = 14.dp.toPx()

    legendLines.forEachIndexed { lineIndex, line ->
        val centerY = legendStartY + lineIndex * legendRowHeight + legendRowHeight / 2f
        var cursorX = paddingPx
        line.forEach { entry ->
            when (entry) {
                is ExportLegendEntry.Swatch -> {
                    drawRoundRect(
                        color = entry.color,
                        topLeft = Offset(cursorX, centerY - swatchSize / 2f),
                        size = Size(swatchSize, swatchSize),
                        cornerRadius = swatchCorner,
                    )
                    cursorX += swatchSize + gap
                    drawContext.canvas.nativeCanvas.drawText(
                        entry.label,
                        cursorX,
                        centerY + textVerticalOffset,
                        paints.regular,
                    )
                    cursorX += paints.regular.measureText(entry.label) + itemGap
                }
                is ExportLegendEntry.ScoreGradient -> {
                    drawContext.canvas.nativeCanvas.drawText(
                        entry.lowLabel,
                        cursorX,
                        centerY + textVerticalOffset,
                        paints.regular,
                    )
                    cursorX += paints.regular.measureText(entry.lowLabel) + gap
                    val barWidth = 30.dp.toPx()
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(entry.lowColor, entry.highColor),
                            startX = cursorX,
                            endX = cursorX + barWidth,
                        ),
                        topLeft = Offset(cursorX, centerY - swatchSize / 2f),
                        size = Size(barWidth, swatchSize),
                        cornerRadius = swatchCorner,
                    )
                    cursorX += barWidth + gap
                    drawContext.canvas.nativeCanvas.drawText(
                        entry.highLabel,
                        cursorX,
                        centerY + textVerticalOffset,
                        paints.regular,
                    )
                    cursorX += paints.regular.measureText(entry.highLabel) + itemGap
                }
            }
        }
    }

    drawLine(
        color = colorScheme.outlineVariant.copy(alpha = 0.6f),
        start = Offset(0f, headerHeightPx - 1f),
        end = Offset(size.width, headerHeightPx - 1f),
        strokeWidth = 1f,
    )
}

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

    // Metric cards (3-column grid)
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

private fun DrawScope.drawTextFitWidth(
    text: String,
    x: Float,
    y: Float,
    maxWidthPx: Float,
    baseTextSizePx: Float,
    minTextSizePx: Float,
    paint: Paint,
) {
    paint.textSize = baseTextSizePx
    val measured = paint.measureText(text)
    if (measured > maxWidthPx && measured > 0f) {
        paint.textSize = (baseTextSizePx * (maxWidthPx / measured)).coerceAtLeast(minTextSizePx)
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

private fun DrawScope.drawSleepStagesCard(
    rect: ExportRectDp,
    summary: SleepStagesSummary,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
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
    drawContext.canvas.nativeCanvas.drawText("Sleep stages", leftPx, topPx + 10.dp.toPx(), paints.regular)

    val barTop = topPx + 20.dp.toPx()
    val barHeight = 10.dp.toPx()
    drawStackedBar(
        leftPx = leftPx,
        topPx = barTop,
        widthPx = innerWidthPx,
        heightPx = barHeight,
        segments = listOf(
            summary.deepPercent to colors.sleepDeep,
            summary.remPercent to colors.sleepRem,
            summary.lightPercent to colors.sleepLight,
        ),
    )

    val colWidth = innerWidthPx / 3f
    val legendTop = barTop + barHeight + 14.dp.toPx()
    val items = listOf(
        Triple("Deep ${summary.deepPercent}%", "${formatStageDuration(summary.deepMinutesPerDay)} / day", colors.sleepDeep),
        Triple("REM ${summary.remPercent}%", "${formatStageDuration(summary.remMinutesPerDay)} / day", colors.sleepRem),
        Triple("Light ${summary.lightPercent}%", "${formatStageDuration(summary.lightMinutesPerDay)} / day", colors.sleepLight),
    )
    items.forEachIndexed { idx, item ->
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

private fun DrawScope.drawSleepEpisodesCard(
    rect: ExportRectDp,
    summary: SleepPatternSummary,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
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
    drawContext.canvas.nativeCanvas.drawText("Sleep episodes per day", leftPx, topPx + 10.dp.toPx(), paints.regular)

    val barTop = topPx + 20.dp.toPx()
    val barHeight = 10.dp.toPx()
    drawStackedBar(
        leftPx = leftPx,
        topPx = barTop,
        widthPx = innerWidthPx,
        heightPx = barHeight,
        segments = listOf(
            summary.singleSleepPercent to colors.chartTeal,
            summary.twoSleepPercent to colors.circadianForecast,
            summary.threePlusSleepPercent to colors.chartThreshold,
        ),
    )

    val colWidth = innerWidthPx / 3f
    val legendTop = barTop + barHeight + 14.dp.toPx()
    fun daysText(days: Int) = if (days == 1) "1 day" else "$days days"
    val items = listOf(
        Triple("Single ${summary.singleSleepPercent}%", daysText(summary.singleSleepDays), colors.chartTeal),
        Triple("2 sleeps ${summary.twoSleepPercent}%", daysText(summary.twoSleepDays), colors.circadianForecast),
        Triple("3+ ${summary.threePlusSleepPercent}%", daysText(summary.threePlusSleepDays), colors.chartThreshold),
    )
    items.forEachIndexed { idx, item ->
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
    val legendSwatches = chartSlotLegendSwatches(slot.kind, stats, colors)
    if (legendSwatches.isNotEmpty()) {
        val swatchY = topPx + 24.dp.toPx()
        var cursorX = leftPx
        val dotRadius = 3.5.dp.toPx()
        paints.regular.color = colorScheme.onSurfaceVariant.toArgb()
        paints.regular.textSize = 9.5.dp.toPx()
        paints.regular.textAlign = Paint.Align.LEFT
        legendSwatches.forEach { (label, color) ->
            val needed = dotRadius * 2f + 4.dp.toPx() + paints.regular.measureText(label)
            if (cursorX + needed <= rightPx) {
                drawCircle(
                    color = color,
                    radius = dotRadius,
                    center = Offset(cursorX + dotRadius, swatchY - 3.dp.toPx()),
                )
                cursorX += dotRadius * 2f + 4.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(label, cursorX, swatchY, paints.regular)
                cursorX += paints.regular.measureText(label) + 10.dp.toPx()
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

private fun chartSlotLegendSwatches(
    kind: ExportChartKind,
    stats: ImageExportStatsSnapshot,
    colors: DarkHourColors,
): List<Pair<String, Color>> = when (kind) {
    ExportChartKind.PERIODOGRAM -> listOf(
        "Power" to colors.chartTeal,
        "Peak" to colors.circadianForecast,
        "p<0.01" to colors.chartThreshold,
    )
    ExportChartKind.YEARLY_TAU -> {
        val sorted = stats.yearlyTauSeries.sortedByDescending { it.year }
        val minY = sorted.minOfOrNull { it.year } ?: 0
        val maxY = sorted.maxOfOrNull { it.year } ?: 0
        sorted.take(6).map { yearly ->
            yearly.year.toString() to yearGradientColor(yearly.year, minY, maxY, colors.tauYearStops)
        }
    }
    ExportChartKind.WEEKDAY_SLEEP -> durationLegendSwatches(stats.weekdaySleepBreakdown, colors)
    ExportChartKind.MONTHLY_SLEEP -> durationLegendSwatches(stats.monthlySleepBreakdown, colors)
    ExportChartKind.BEDTIME_SLEEP -> durationLegendSwatches(stats.bedtimeSleepBreakdown, colors)
    ExportChartKind.HOURLY_PROFILE -> buildList {
        if (stats.hourlySleepProfile.weekdayDays > 0) add("Weekdays" to colors.chartTeal)
        if (stats.hourlySleepProfile.weekendDays > 0) add("Weekends" to colors.circadianForecast)
    }
}

private fun durationLegendSwatches(
    breakdown: SleepDurationBreakdown,
    colors: DarkHourColors,
): List<Pair<String, Color>> {
    if (!breakdown.hasData) return emptyList()
    return buildList {
        if (breakdown.hasStages) {
            add("Deep" to colors.sleepDeep)
            add("REM" to colors.sleepRem)
            add("Light" to colors.sleepLight)
            if (breakdown.hasNaps) add("Naps" to colors.circadianForecast)
        } else if (breakdown.hasNaps) {
            add("Main" to colors.chartTeal)
            add("Naps" to colors.circadianForecast)
        }
    }
}

private fun formatStageDuration(minutes: Double): String {
    val totalMin = minutes.roundToInt().coerceAtLeast(0)
    return if (totalMin >= 90) {
        "%.1f h".format(minutes / 60.0)
    } else {
        "${totalMin}m"
    }
}
