package com.vasik96.compose.haierac.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.data.AcMode
import com.vasik96.compose.haierac.data.AcSchedule
import com.vasik96.compose.haierac.data.AirConditioner
import com.vasik96.compose.haierac.data.RangeParameter
import com.vasik96.compose.haierac.data.ScheduleDraft
import com.vasik96.compose.haierac.data.ScheduleFrequency
import com.vasik96.compose.haierac.ui.components.AnimatedText
import com.vasik96.compose.haierac.ui.components.AppDialog
import com.vasik96.compose.haierac.ui.components.CheckSwitch
import com.vasik96.compose.haierac.ui.components.DialogText
import com.vasik96.compose.haierac.ui.components.IconBadge
import com.vasik96.compose.haierac.ui.components.SectionHeader
import com.vasik96.compose.haierac.ui.components.SegmentedGroup
import com.vasik96.compose.haierac.ui.components.itemColors
import com.vasik96.compose.haierac.ui.components.text
import com.vasik96.compose.haierac.ui.theme.AppSurfaces
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale

class ScheduleActions(
    val onLoad: () -> Unit,
    val onCreate: (ScheduleDraft, (UiMessage?) -> Unit) -> Unit,
    val onActive: (AcSchedule, Boolean) -> Unit,
    val onDelete: (AcSchedule) -> Unit,
)

/** Scheduled programs of the air conditioner (the hOn app's "Schedule"), with a button to add one. */
@Composable
fun ScheduleSection(ac: AirConditioner, schedules: Loadable<List<AcSchedule>>, actions: ScheduleActions) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    val list = schedules.value
    if (adding) {
        ScheduleEditor(ac = ac, onDismiss = { adding = false }, onSave = actions.onCreate)
    }
    list?.firstOrNull { it.id == details }?.let { schedule ->
        ScheduleDetailsDialog(
            schedule = schedule,
            onDismiss = { details = null },
            onActive = { actions.onActive(schedule, it) },
            onDelete = {
                details = null
                actions.onDelete(schedule)
            },
        )
    }

    SectionHeader(
        stringResource(R.string.section_schedules),
        trailing = list?.takeIf { it.isNotEmpty() }?.let { s ->
            stringResource(R.string.schedules_active_count, s.count { it.active }, s.size)
        },
    )
    Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
        AnimatedContent(
            targetState = when {
                list == null && schedules.error != null -> ScheduleContent.Error
                list == null -> ScheduleContent.Loading
                list.isEmpty() -> ScheduleContent.Empty
                else -> ScheduleContent.List
            },
            label = "schedules",
        ) { content ->
            when (content) {
                ScheduleContent.Loading -> Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(40.dp))
                }
                ScheduleContent.Error -> InfoSurface(
                    text = schedules.error?.text().orEmpty(),
                    action = {
                        TextButton(onClick = actions.onLoad, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.retry))
                        }
                    },
                )
                ScheduleContent.Empty -> InfoSurface(text = stringResource(R.string.schedules_empty))
                ScheduleContent.List -> SegmentedGroup {
                    val items = list.orEmpty()
                    items.forEachIndexed { index, schedule ->
                        ScheduleRow(
                            schedule = schedule,
                            index = index,
                            count = items.size,
                            onClick = { details = schedule.id },
                            onActive = { actions.onActive(schedule, it) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { adding = true },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Add, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.schedule_add))
        }
    }
}

private enum class ScheduleContent { Loading, Error, Empty, List }

@Composable
private fun InfoSurface(text: String, action: (@Composable () -> Unit)? = null) {
    Surface(shape = MaterialTheme.shapes.large, color = AppSurfaces.item, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            action?.invoke()
        }
    }
}

@Composable
private fun ScheduleRow(
    schedule: AcSchedule,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onActive: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = itemColors(),
        leadingContent = {
            IconBadge(
                schedule.mode?.icon ?: if (schedule.start == null) Icons.Rounded.AlarmOff else Icons.Rounded.Schedule,
                containerColor = if (schedule.active) colors.primaryContainer else colors.surfaceContainerHighest,
                contentColor = if (schedule.active) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        },
        trailingContent = { CheckSwitch(checked = schedule.active, onCheckedChange = onActive) },
        supportingContent = { Text(scheduleSummary(schedule)) },
    ) {
        Text(scheduleTimes(schedule), style = MaterialTheme.typography.titleMedium)
    }
}

/** "07:00 – 09:30", "On at 07:00" or "Off at 22:00". */
@Composable
private fun scheduleTimes(schedule: AcSchedule): String {
    val start = schedule.start?.let(::formatTime)
    val end = schedule.end?.let(::formatTime)
    return when {
        start != null && end != null -> "$start – $end"
        start != null -> stringResource(R.string.schedule_on_at, start)
        end != null -> stringResource(R.string.schedule_off_at, end)
        else -> stringResource(R.string.schedule_no_time)
    }
}

/** "Cool · 24 °C · Mon, Wed". */
@Composable
private fun scheduleSummary(schedule: AcSchedule): String = buildList {
    schedule.mode?.let { add(stringResource(it.label)) }
    schedule.temperature?.takeIf { schedule.start != null }?.let { add("${RangeParameter.format(it)} °C") }
    add(frequencyText(schedule.frequency, schedule.days))
    if (!schedule.active) add(stringResource(R.string.schedule_paused))
}.joinToString(" · ")

@Composable
private fun frequencyText(frequency: ScheduleFrequency?, days: Set<DayOfWeek>): String = when (frequency) {
    ScheduleFrequency.ONCE -> stringResource(R.string.frequency_once)
    ScheduleFrequency.EVERYDAY -> stringResource(R.string.frequency_everyday)
    ScheduleFrequency.WEEKLY -> if (days.isEmpty() || days.size == 7) {
        stringResource(R.string.frequency_everyday)
    } else {
        val locale = currentLocale()
        days.sorted().joinToString(", ") { it.getDisplayName(DayTextStyle.SHORT, locale) }
    }
    null -> stringResource(R.string.frequency_unknown)
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

private fun formatTime(time: LocalTime): String =
    time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@Composable
private fun ScheduleDetailsDialog(
    schedule: AcSchedule,
    onDismiss: () -> Unit,
    onActive: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AppDialog(
            onDismissRequest = { confirmDelete = false },
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.schedule_delete_title),
            confirmLabel = stringResource(R.string.schedule_delete),
            onConfirm = onDelete,
            destructive = true,
        ) {
            DialogText(stringResource(R.string.schedule_delete_body, scheduleTimes(schedule)))
        }
        return
    }
    AppDialog(
        onDismissRequest = onDismiss,
        icon = schedule.mode?.icon ?: Icons.Rounded.Schedule,
        title = scheduleTimes(schedule),
        confirmLabel = stringResource(R.string.close),
        onConfirm = onDismiss,
        dismissLabel = null,
    ) {
        DialogText(scheduleSummary(schedule))
        Spacer(Modifier.height(8.dp))
        SegmentedGroup {
            SegmentedListItem(
                checked = schedule.active,
                onCheckedChange = onActive,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                colors = itemColors(onDialog = true),
                trailingContent = { CheckSwitch(checked = schedule.active, onCheckedChange = null) },
            ) { Text(stringResource(R.string.schedule_active)) }
            SegmentedListItem(
                onClick = { confirmDelete = true },
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                colors = itemColors(onDialog = true),
                leadingContent = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
            ) { Text(stringResource(R.string.schedule_delete), color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** What a new schedule does. */
private enum class ScheduleKind { START_STOP, START, STOP }

/** Bottom sheet to create a schedule: what to do, when, and how often. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditor(
    ac: AirConditioner,
    onDismiss: () -> Unit,
    onSave: (ScheduleDraft, (UiMessage?) -> Unit) -> Unit,
) {
    val modes = ac.schedulableModes
    val range = ac.temperatureRange
    var kind by rememberSaveable { mutableStateOf(ScheduleKind.START_STOP) }
    var mode by rememberSaveable { mutableStateOf(modes.firstOrNull { it == AcMode.COOL } ?: modes.firstOrNull()) }
    var temperature by rememberSaveable { mutableDoubleStateOf(range?.snap(24.0) ?: 24.0) }
    var startMinutes by rememberSaveable { mutableIntStateOf(7 * 60) }
    var endMinutes by rememberSaveable { mutableIntStateOf(8 * 60) }
    var frequency by rememberSaveable { mutableStateOf(ScheduleFrequency.EVERYDAY) }
    var days by rememberSaveable { mutableStateOf(listOf(1, 2, 3, 4, 5)) }
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) } // true = start, false = end
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UiMessage?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    picking?.let { start ->
        TimeDialog(
            title = stringResource(if (start) R.string.schedule_start else R.string.schedule_end),
            minutes = if (start) startMinutes else endMinutes,
            onDismiss = { picking = null },
            onConfirm = {
                if (start) startMinutes = it else endMinutes = it
                picking = null
            },
        )
    }

    val hasStart = kind != ScheduleKind.STOP
    val hasEnd = kind != ScheduleKind.START
    val valid = (!hasStart || mode != null) &&
        (frequency != ScheduleFrequency.WEEKLY || days.isNotEmpty()) &&
        !(hasStart && hasEnd && startMinutes == endMinutes)

    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                stringResource(R.string.schedule_new),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            SectionHeader(stringResource(R.string.schedule_action))
            ChoiceGroup(
                options = ScheduleKind.entries,
                isChecked = { it == kind },
                onCheck = { kind = it },
                enabled = !busy,
                icon = {
                    when (it) {
                        ScheduleKind.START_STOP -> Icons.Rounded.EventRepeat
                        ScheduleKind.START -> Icons.Rounded.PlayArrow
                        ScheduleKind.STOP -> Icons.Rounded.PowerSettingsNew
                    }
                },
                label = {
                    stringResource(
                        when (it) {
                            ScheduleKind.START_STOP -> R.string.schedule_kind_on_off
                            ScheduleKind.START -> R.string.schedule_kind_on
                            ScheduleKind.STOP -> R.string.schedule_kind_off
                        }
                    )
                },
            )

            AnimatedVisibility(visible = hasStart, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    SectionHeader(stringResource(R.string.section_mode))
                    ChoiceGroup(
                        options = modes,
                        isChecked = { it == mode },
                        onCheck = { mode = it },
                        enabled = !busy,
                        icon = { it.icon },
                        label = { stringResource(it.label) },
                    )
                    if (range != null && mode != AcMode.FAN) {
                        SectionHeader(stringResource(R.string.schedule_temperature))
                        TemperatureRow(
                            value = temperature,
                            canDecrease = temperature > range.min,
                            canIncrease = temperature < range.max,
                            onChange = { temperature = range.snap(it) },
                            step = range.step,
                            enabled = !busy,
                        )
                    }
                }
            }

            SectionHeader(stringResource(R.string.schedule_time))
            SegmentedGroup {
                val rows = listOfNotNull(
                    (true to startMinutes).takeIf { hasStart },
                    (false to endMinutes).takeIf { hasEnd },
                )
                rows.forEachIndexed { index, (start, minutes) ->
                    SegmentedListItem(
                        onClick = { picking = start },
                        enabled = !busy,
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = rows.size),
                        colors = itemColors(),
                        leadingContent = {
                            IconBadge(
                                if (start) Icons.Rounded.PlayArrow else Icons.Rounded.PowerSettingsNew,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        },
                        trailingContent = {
                            AnimatedText(
                                formatTime(LocalTime.of(minutes / 60, minutes % 60)),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        supportingContent = if (!start && hasStart && endMinutes < startMinutes) {
                            { Text(stringResource(R.string.schedule_next_day)) }
                        } else {
                            null
                        },
                    ) {
                        Text(stringResource(if (start) R.string.schedule_start else R.string.schedule_end))
                    }
                }
            }

            SectionHeader(stringResource(R.string.schedule_repeat))
            ChoiceGroup(
                options = ScheduleFrequency.entries,
                isChecked = { it == frequency },
                onCheck = { frequency = it },
                enabled = !busy,
                icon = {
                    when (it) {
                        ScheduleFrequency.ONCE -> Icons.Rounded.Today
                        ScheduleFrequency.EVERYDAY -> Icons.Rounded.EventRepeat
                        ScheduleFrequency.WEEKLY -> Icons.Rounded.Schedule
                    }
                },
                label = {
                    stringResource(
                        when (it) {
                            ScheduleFrequency.ONCE -> R.string.frequency_once
                            ScheduleFrequency.EVERYDAY -> R.string.frequency_everyday
                            ScheduleFrequency.WEEKLY -> R.string.frequency_weekly
                        }
                    )
                },
            )
            AnimatedVisibility(
                visible = frequency == ScheduleFrequency.WEEKLY,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val locale = currentLocale()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    DayOfWeek.entries.forEach { day ->
                        val selected = day.value in days
                        FilterChip(
                            selected = selected,
                            onClick = { days = if (selected) days - day.value else (days + day.value).sorted() },
                            label = { Text(day.getDisplayName(DayTextStyle.SHORT, locale)) },
                            enabled = !busy,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = error != null) {
                Text(
                    error?.text().orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp, start = 8.dp, end = 8.dp),
                )
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val draft = ScheduleDraft(
                        mode = mode ?: AcMode.COOL,
                        temperature = temperature.takeIf { hasStart && mode != AcMode.FAN },
                        start = LocalTime.of(startMinutes / 60, startMinutes % 60).takeIf { hasStart },
                        end = LocalTime.of(endMinutes / 60, endMinutes % 60).takeIf { hasEnd },
                        frequency = frequency,
                        days = if (frequency == ScheduleFrequency.WEEKLY) days.map { DayOfWeek.of(it) }.toSet() else emptySet(),
                    )
                    busy = true
                    error = null
                    onSave(draft) { result ->
                        busy = false
                        if (result == null) onDismiss() else error = result
                    }
                },
                enabled = valid && !busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                AnimatedContent(targetState = busy, label = "saving") { saving ->
                    if (saving) {
                        LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(stringResource(R.string.schedule_save), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TemperatureRow(
    value: Double,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onChange: (Double) -> Unit,
    step: Double,
    enabled: Boolean,
) {
    Surface(shape = MaterialTheme.shapes.large, color = AppSurfaces.item, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { onChange(value - step) },
                enabled = enabled && canDecrease,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Remove, stringResource(R.string.temperature_down)) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AnimatedText("${RangeParameter.format(value)} °C", style = MaterialTheme.typography.headlineSmall)
            }
            FilledTonalIconButton(
                onClick = { onChange(value + step) },
                enabled = enabled && canIncrease,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Add, stringResource(R.string.temperature_up)) }
        }
    }
}

@Composable
private fun TimeDialog(title: String, minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = minutes / 60,
        initialMinute = minutes % 60,
        is24Hour = android.text.format.DateFormat.is24HourFormat(context),
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        // The built-in title slot sits left-aligned right above the clock; draw it centered with room below.
        title = {},
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 24.dp),
        )
        TimePicker(state)
    }
}
