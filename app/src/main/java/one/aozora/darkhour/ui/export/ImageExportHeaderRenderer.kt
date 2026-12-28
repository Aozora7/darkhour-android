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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.actogram.ActogramColorMode
import one.aozora.darkhour.ui.theme.DarkHourColors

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

internal fun DrawScope.drawTextFitWidth(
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
