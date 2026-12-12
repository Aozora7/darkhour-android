package one.aozora.darkhour.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.TextStyle

private enum class ActiveTimeField {
    START,
    END,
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
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var label by remember(entry) { mutableStateOf(entry?.label ?: "") }
    var startTime by remember(entry) { mutableStateOf(entry?.startTime ?: LocalTime.of(9, 0)) }
    var endTime by remember(entry) { mutableStateOf(entry?.endTime ?: LocalTime.of(17, 0)) }
    var days by remember(entry) { mutableStateOf(entry?.daysOfWeek ?: emptySet()) }
    var date by remember(entry) { mutableStateOf(entry?.date) }
    var color by remember(entry) { mutableLongStateOf(entry?.color ?: DEFAULT_SCHEDULE_COLOR) }
    var confirmDelete by remember(entry) { mutableStateOf(false) }
    var activeTimeField by remember(entry) { mutableStateOf<ActiveTimeField?>(null) }
    var showDatePicker by remember(entry) { mutableStateOf(false) }
    val canSave = days.isNotEmpty() || date != null
    val use24HourTime = useIsoDateTime || android.text.format.DateFormat.is24HourFormat(context)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("schedule_entry_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                    onClick = { showDatePicker = true },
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
            if (!canSave) {
                Text(
                    "Choose at least one day or one specific date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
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
                                ),
                            )
                        },
                    ) {
                        Text("Save")
                    }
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

    if (showDatePicker) {
        val initialDate = date ?: LocalDate.now()
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDate
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            date = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            days = emptySet()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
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

@OptIn(ExperimentalMaterial3Api::class)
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
