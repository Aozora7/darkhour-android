package one.aozora.darkhour.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private enum class ActiveTimeField {
    START,
    END,
}

private enum class ActiveDatePicker {
    SPECIFIC_DATE,
    START_DATE,
    END_DATE,
}

private sealed interface ExclusionPickerTarget {
    data object New : ExclusionPickerTarget
    data class Existing(val index: Int, val range: ScheduleDateRange) : ExclusionPickerTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleEntrySheet(
    entry: ScheduleEntry?,
    useIsoDateTime: Boolean = false,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (ScheduleEntry) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("schedule_entry_sheet"),
    ) {
        ScheduleEntryForm(
            entry = entry,
            useIsoDateTime = useIsoDateTime,
            onDismiss = onDismiss,
            onDelete = onDelete,
            onSave = onSave,
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
internal fun ScheduleEntryForm(
    entry: ScheduleEntry?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (ScheduleEntry) -> Unit,
    modifier: Modifier = Modifier,
    useIsoDateTime: Boolean = false,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    var label by remember(entry) { mutableStateOf(entry?.label ?: "") }
    var startTime by remember(entry) { mutableStateOf(entry?.startTime ?: LocalTime.of(9, 0)) }
    var endTime by remember(entry) { mutableStateOf(entry?.endTime ?: LocalTime.of(17, 0)) }
    var days by remember(entry) { mutableStateOf(entry?.daysOfWeek ?: emptySet()) }
    var date by remember(entry) { mutableStateOf(entry?.date) }
    var startDate by remember(entry) { mutableStateOf(entry?.startDate) }
    var endDate by remember(entry) { mutableStateOf(entry?.endDate) }
    var exclusions by remember(entry) {
        mutableStateOf(normalizeScheduleExclusions(entry?.exclusions.orEmpty()))
    }
    var color by remember(entry) { mutableLongStateOf(entry?.color ?: DEFAULT_SCHEDULE_COLOR) }
    var confirmDelete by remember(entry) { mutableStateOf(false) }
    var activeTimeField by remember(entry) { mutableStateOf<ActiveTimeField?>(null) }
    var activeDatePicker by remember(entry) { mutableStateOf<ActiveDatePicker?>(null) }
    var editingExclusion by remember(entry) { mutableStateOf<ExclusionPickerTarget?>(null) }
    val boundStart = startDate
    val boundEnd = endDate
    val hasInvalidDateBounds = days.isNotEmpty() &&
        boundStart != null &&
        boundEnd != null &&
        boundEnd.isBefore(boundStart)
    val canSave = (days.isNotEmpty() || date != null) && !hasInvalidDateBounds
    val use24HourTime = useIsoDateTime || android.text.format.DateFormat.is24HourFormat(context)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            if (entry == null) "Add schedule" else "Edit schedule",
            style = MaterialTheme.typography.titleLarge,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeButton("Start", startTime, use24HourTime, Modifier.weight(1f)) {
                activeTimeField = ActiveTimeField.START
            }
            TimeButton("End", endTime, use24HourTime, Modifier.weight(1f)) {
                activeTimeField = ActiveTimeField.END
            }
        }
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()
        Text("Repeat", style = MaterialTheme.typography.titleSmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            RepeatPresetChip("Weekdays") {
                date = null
                days = ScheduleWeekdays
            }
            RepeatPresetChip("Weekend") {
                date = null
                days = ScheduleWeekend
            }
            RepeatPresetChip("Every day") {
                date = null
                days = ScheduleEveryDay
            }
            RepeatPresetChip("Clear") {
                date = null
                days = emptySet()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { day ->
                val selected = day in days
                FilterChip(
                    selected = selected,
                    onClick = {
                        date = null
                        days = if (selected) days - day else days + day
                    },
                    label = { Text(day.getDisplayName(TextStyle.NARROW, locale)) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { activeDatePicker = ActiveDatePicker.SPECIFIC_DATE },
                label = {
                    Text(
                        date?.let { formatScheduleDate(it, locale, useIsoDateTime) }
                            ?: "Specific date",
                    )
                },
            )
            if (date != null) {
                TextButton(onClick = { date = null }) {
                    Text("Clear")
                }
            }
        }
        if (days.isEmpty() && date == null) {
            Text(
                "Choose at least one day or one specific date.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (days.isNotEmpty()) {
            HorizontalDivider()
            Text("Active dates", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DateBoundField(
                    label = "Starts",
                    placeholder = "Any date",
                    date = startDate,
                    locale = locale,
                    useIsoDateTime = useIsoDateTime,
                    fieldTag = "schedule_start_date",
                    clearTag = "schedule_clear_start_date",
                    onPick = { activeDatePicker = ActiveDatePicker.START_DATE },
                    onClear = { startDate = null },
                    modifier = Modifier.weight(1f),
                )
                DateBoundField(
                    label = "Ends",
                    placeholder = "No end",
                    date = endDate,
                    locale = locale,
                    useIsoDateTime = useIsoDateTime,
                    fieldTag = "schedule_end_date",
                    clearTag = "schedule_clear_end_date",
                    onPick = { activeDatePicker = ActiveDatePicker.END_DATE },
                    onClear = { endDate = null },
                    modifier = Modifier.weight(1f),
                )
            }
            if (hasInvalidDateBounds) {
                Text(
                    "End date must be on or after start date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("schedule_date_bounds_error"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Exclusions", style = MaterialTheme.typography.titleSmall)
                TextButton(
                    onClick = { editingExclusion = ExclusionPickerTarget.New },
                    modifier = Modifier.testTag("schedule_add_exclusion"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
            if (exclusions.isEmpty()) {
                Text(
                    "Skip specific dates or ranges (for example, vacations).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    exclusions.forEachIndexed { index, range ->
                        ExclusionRow(
                            range = range,
                            index = index,
                            locale = locale,
                            useIsoDateTime = useIsoDateTime,
                            onEdit = {
                                editingExclusion = ExclusionPickerTarget.Existing(index, range)
                            },
                            onRemove = {
                                exclusions = exclusions.take(index) + exclusions.drop(index + 1)
                            },
                        )
                    }
                }
            }
        }

        Text("Color", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ScheduleColors.forEach { swatch ->
                ColorSwatch(
                    color = swatch,
                    selected = color == swatch,
                    onClick = { color = swatch },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onDelete != null) {
                TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete")
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Button(
                    enabled = canSave,
                    onClick = {
                        val isWeekly = days.isNotEmpty()
                        onSave(
                            ScheduleEntry(
                                id = entry?.id ?: System.currentTimeMillis(),
                                label = label.trim(),
                                startTime = startTime,
                                endTime = endTime,
                                daysOfWeek = days,
                                date = date,
                                color = color,
                                enabled = entry?.enabled ?: true,
                                startDate = if (isWeekly) startDate else null,
                                endDate = if (isWeekly) endDate else null,
                                exclusions = if (isWeekly) normalizeScheduleExclusions(exclusions) else emptyList(),
                            ),
                        )
                    },
                ) {
                    Text("Save")
                }
            }
        }
    }

    activeTimeField?.let { field ->
        val initialTime = when (field) {
            ActiveTimeField.START -> startTime
            ActiveTimeField.END -> endTime
        }
        ScheduleTimePickerDialog(
            title = if (field == ActiveTimeField.START) "Start time" else "End time",
            initialTime = initialTime,
            is24Hour = use24HourTime,
            onDismiss = { activeTimeField = null },
            onConfirm = { picked ->
                when (field) {
                    ActiveTimeField.START -> startTime = picked
                    ActiveTimeField.END -> endTime = picked
                }
                activeTimeField = null
            },
        )
    }

    activeDatePicker?.let { target ->
        val title = when (target) {
            ActiveDatePicker.SPECIFIC_DATE -> "Specific date"
            ActiveDatePicker.START_DATE -> "Start date"
            ActiveDatePicker.END_DATE -> "End date"
        }
        val initialDate = when (target) {
            ActiveDatePicker.SPECIFIC_DATE -> date ?: LocalDate.now()
            ActiveDatePicker.START_DATE -> startDate ?: endDate ?: LocalDate.now()
            ActiveDatePicker.END_DATE -> endDate ?: startDate ?: LocalDate.now()
        }
        ScheduleDatePickerDialog(
            title = title,
            initialDate = initialDate,
            onDismiss = { activeDatePicker = null },
            onConfirm = { picked ->
                when (target) {
                    ActiveDatePicker.SPECIFIC_DATE -> {
                        date = picked
                        days = emptySet()
                    }
                    ActiveDatePicker.START_DATE -> startDate = picked
                    ActiveDatePicker.END_DATE -> endDate = picked
                }
                activeDatePicker = null
            },
        )
    }

    editingExclusion?.let { target ->
        ScheduleExclusionRangePickerDialog(
            initialRange = (target as? ExclusionPickerTarget.Existing)?.range,
            initialDisplayDate = startDate ?: LocalDate.now(),
            locale = locale,
            useIsoDateTime = useIsoDateTime,
            onDismiss = { editingExclusion = null },
            onConfirm = { picked ->
                exclusions = when (target) {
                    ExclusionPickerTarget.New -> normalizeScheduleExclusions(exclusions + picked)
                    is ExclusionPickerTarget.Existing -> normalizeScheduleExclusions(
                        exclusions.mapIndexed { index, existing ->
                            if (index == target.index) picked else existing
                        },
                    )
                }
                editingExclusion = null
            },
        )
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete schedule?") },
            text = { Text("This schedule entry will be removed from the actogram.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ScheduleTimePickerDialog(
    title: String,
    initialTime: LocalTime,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initialTime.hour,
        initialMinute = initialTime.minute,
        is24Hour = is24Hour,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DateBoundField(
    label: String,
    placeholder: String,
    date: LocalDate?,
    locale: Locale,
    useIsoDateTime: Boolean,
    fieldTag: String,
    clearTag: String,
    onPick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onPick)
                    .testTag(fieldTag)
                    .padding(
                        start = 12.dp,
                        top = 10.dp,
                        bottom = 10.dp,
                        end = if (date != null) 4.dp else 12.dp,
                    ),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    date?.let { formatScheduleDate(it, locale, useIsoDateTime) } ?: placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (date != null) FontWeight.Medium else FontWeight.Normal,
                    color = if (date != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (date != null) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag(clearTag),
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Clear $label date",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExclusionRow(
    range: ScheduleDateRange,
    index: Int,
    locale: Locale,
    useIsoDateTime: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val label = formatScheduleDateRange(range, locale, useIsoDateTime)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit)
                .testTag("schedule_exclusion_item_$index")
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("schedule_remove_exclusion_$index"),
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Remove exclusion $label",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun RepeatPresetChip(
    label: String,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun TimeButton(
    label: String,
    time: LocalTime,
    use24HourTime: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatScheduleTime(time, use24HourTime), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ColorSwatch(
    color: Long,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = scheduleColorName(color)
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(Color(color), CircleShape)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                ),
        )
    }
}
