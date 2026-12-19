package one.aozora.darkhour.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.theme.DarkHourIcons
import one.aozora.darkhour.ui.theme.DarkHourTheme
import one.aozora.darkhour.ui.theme.LightDarkPreviews
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

internal val DayHighlightPalette: List<Pair<Long, String>> = listOf(
    DEFAULT_DAY_HIGHLIGHT_COLOR to "Teal",
    0xFF34C759L to "Green",
    0xFF3FA9F5L to "Blue",
    0xFFB794FFL to "Purple",
    0xFFFF6FAEL to "Pink",
    0xFFFF5A5FL to "Coral",
    0xFFFFC533L to "Amber",
)

internal fun dayHighlightColorName(color: Long): String =
    DayHighlightPalette.firstOrNull { it.first == color }?.second ?: "Custom color"

internal fun formatDayHighlightSummary(
    customColors: Map<DayOfWeek, Long>,
    locale: Locale,
): String {
    val ordered = DayOfWeek.entries.filter { it in customColors }
    return when (ordered.size) {
        0 -> "No days highlighted"
        7 -> "Every day"
        else -> ordered.joinToString(", ") { day ->
            day.getDisplayName(TextStyle.SHORT, locale).replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        }
    }
}

@Composable
internal fun DayHighlightPreviewStrip(
    customColors: Map<DayOfWeek, Long>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val chartColors = DarkHourTheme.colors
    val summary = remember(customColors, locale) {
        formatDayHighlightSummary(customColors, locale)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Custom day highlights: $summary" }
            .testTag("day_highlight_preview_strip"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DayOfWeek.entries.forEach { day ->
            val assignedColor = customColors[day]
            val shortLabel = day.getDisplayName(TextStyle.SHORT, locale).replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (assignedColor != null) {
                                Modifier.background(
                                    Color(assignedColor).copy(
                                        alpha = chartColors.actogramDayHighlightAlpha,
                                    ),
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (assignedColor != null) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                        color = if (assignedColor != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    if (assignedColor != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(Color(assignedColor)),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayHighlightSheet(
    customColors: Map<DayOfWeek, Long>,
    onCustomColorsChange: (Map<DayOfWeek, Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxContentHeight = LocalWindowInfo.current.containerDpSize.height * 0.82f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("day_highlight_sheet"),
    ) {
        DayHighlightSheetContent(
            customColors = customColors,
            onCustomColorsChange = onCustomColorsChange,
            onDismiss = onDismiss,
            modifier = Modifier.heightIn(max = maxContentHeight),
        )
    }
}

@Composable
internal fun DayHighlightSheetContent(
    customColors: Map<DayOfWeek, Long>,
    onCustomColorsChange: (Map<DayOfWeek, Long>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialExpandedDay: DayOfWeek? = null,
) {
    val locale = LocalLocale.current.platformLocale
    val chartColors = DarkHourTheme.colors
    var expandedDay by remember { mutableStateOf(initialExpandedDay) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Day highlights",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (customColors != DefaultCustomDayHighlightColors) {
                TextButton(
                    onClick = { onCustomColorsChange(DefaultCustomDayHighlightColors) },
                    modifier = Modifier.testTag("day_highlight_reset"),
                ) {
                    Text("Reset")
                }
            }
            if (customColors.isNotEmpty()) {
                TextButton(
                    onClick = { onCustomColorsChange(emptyMap()) },
                    modifier = Modifier.testTag("day_highlight_clear_all"),
                ) {
                    Text("Clear")
                }
            }
        }

        DayOfWeek.entries.forEach { day ->
            val assignedColor = customColors[day]
            val isExpanded = expandedDay == day
            val dayName = day.getDisplayName(TextStyle.FULL, locale).replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (assignedColor != null) {
                                    Modifier.background(
                                        Color(assignedColor).copy(
                                            alpha = chartColors.actogramDayHighlightAlpha,
                                        ),
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    expandedDay = if (isExpanded) null else day
                                }
                                .testTag("day_highlight_row_${day.name.lowercase()}")
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (assignedColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .background(Color(assignedColor), CircleShape)
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outline,
                                            shape = CircleShape,
                                        ),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.outline,
                                            shape = CircleShape,
                                        ),
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (assignedColor != null) {
                                        FontWeight.Medium
                                    } else {
                                        FontWeight.Normal
                                    },
                                )
                                Text(
                                    text = assignedColor?.let(::dayHighlightColorName) ?: "None",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (assignedColor != null) {
                                IconButton(
                                    onClick = { onCustomColorsChange(customColors - day) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("day_highlight_clear_${day.name.lowercase()}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear $dayName highlight",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            Icon(
                                imageVector = if (isExpanded) {
                                    DarkHourIcons.ExpandLess
                                } else {
                                    DarkHourIcons.ExpandMore
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }

                    if (isExpanded) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            NoneHighlightSwatch(
                                selected = assignedColor == null,
                                day = day,
                                onClick = { onCustomColorsChange(customColors - day) },
                            )
                            DayHighlightPalette.forEach { entry ->
                                val swatchColor = entry.first
                                val swatchName = entry.second
                                DayHighlightColorSwatch(
                                    color = swatchColor,
                                    label = swatchName,
                                    day = day,
                                    selected = assignedColor == swatchColor,
                                    onClick = {
                                        onCustomColorsChange(customColors + (day to swatchColor))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("day_highlight_done"),
            ) {
                Text("Done")
            }
        }
    }
}

@Composable
private fun NoneHighlightSwatch(
    selected: Boolean,
    day: DayOfWeek,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = "None" }
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag("day_highlight_swatch_${day.name.lowercase()}_none"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun DayHighlightColorSwatch(
    color: Long,
    label: String,
    day: DayOfWeek,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag("day_highlight_swatch_${day.name.lowercase()}_${label.lowercase()}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(Color(color), CircleShape)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    shape = CircleShape,
                ),
        )
    }
}

@LightDarkPreviews
@Composable
private fun DayHighlightSheetPreview() {
    DarkHourTheme {
        Surface {
            DayHighlightSheetContent(
                customColors = mapOf(
                    DayOfWeek.MONDAY to 0xFF3FA9F5L,
                    DayOfWeek.WEDNESDAY to 0xFF3FA9F5L,
                    DayOfWeek.THURSDAY to 0xFFB794FFL,
                    DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                    DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                ),
                onCustomColorsChange = {},
                onDismiss = {},
                initialExpandedDay = DayOfWeek.MONDAY,
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun AppearanceCustomHighlightsPreview() {
    DarkHourTheme {
        Surface(modifier = Modifier.padding(16.dp)) {
            AppearanceSettingsSection(
                settings = AppSettings(
                    dayHighlights = DayOfWeekHighlightSettings(
                        mode = DayOfWeekHighlightMode.CUSTOM,
                        customColors = mapOf(
                            DayOfWeek.MONDAY to 0xFF3FA9F5L,
                            DayOfWeek.WEDNESDAY to 0xFF3FA9F5L,
                            DayOfWeek.THURSDAY to 0xFFB794FFL,
                            DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                            DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                        ),
                    ),
                ),
                onSettingsChange = {},
            )
        }
    }
}
