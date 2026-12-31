package Shabaz.aura.ai.ui.admin.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.data.theme.BuiltInThemesCatalog
import Shabaz.aura.ai.data.theme.FestivalPriorityStrategy
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.GlobalThemeSettings
import Shabaz.aura.ai.data.theme.GlobalThemeState
import Shabaz.aura.ai.data.theme.ScheduledThemeEntry
import Shabaz.aura.ai.ui.admin.AdminEmptyState
import Shabaz.aura.ai.ui.admin.AdminPalette
import Shabaz.aura.ai.ui.admin.AdminSectionHeader
import Shabaz.aura.ai.ui.admin.AdminToggleCard
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

private val COMMON_TIMEZONES = listOf(
    "Asia/Kolkata",
    "UTC",
    "America/New_York",
    "America/Los_Angeles",
    "Europe/London",
    "Asia/Dubai",
    "Asia/Singapore",
    "Asia/Tokyo",
    "Australia/Sydney",
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeSchedulerSection(
    state: GlobalThemeState,
    onUpdateSettings: (GlobalThemeSettings) -> Unit,
    onClearManualOverride: () -> Unit,
    onSaveSchedule: (ScheduledThemeEntry) -> Unit,
    onActivateSchedule: (String) -> Unit,
    onCancelSchedule: (String) -> Unit,
    onDeleteSchedule: (String) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val settings = state.settings
    var showTimezoneMenu by remember { mutableStateOf(false) }
    var showDefaultMonthMenu by remember { mutableStateOf(false) }
    var editingSchedule by remember { mutableStateOf<ScheduledThemeEntry?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val currentMonthInTz = remember(settings.timezone, now) {
        val zone = runCatching { ZoneId.of(settings.timezone) }.getOrDefault(ZoneId.systemDefault())
        Instant.ofEpochMilli(now).atZone(zone).monthValue
    }
    val resolvedMonthly = BuiltInThemesCatalog.monthlyThemeForMonth(currentMonthInTz)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AdminSectionHeader("Automatic Monthly Theme Engine")

        Box(modifier = Modifier.testTag("toggle_auto_monthly_themes")) {
            AdminToggleCard(
                title = "Automatic Monthly Switching",
                subtitle = "Switches smoothly to the calendar month's theme (${resolvedMonthly.name} in ${settings.timezone}). Never overrides an active manual selection.",
                icon = Icons.Rounded.AutoAwesome,
                accent = AdminPalette.Cyan,
                checked = settings.autoMonthlyEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings(settings.copy(autoMonthlyEnabled = enabled))
                },
            )
        }

        if (settings.manualOverride) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AdminPalette.Amber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, AdminPalette.Amber.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Manual Admin Selection Active",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "Automatic monthly transitions are paused while \"${state.resolved.theme.name}\" is pinned by the administrator.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                    )
                    OutlinedButton(
                        onClick = onClearManualOverride,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("clear_manual_override_button"),
                    ) {
                        Text("Clear Override & Resume Auto-Monthly")
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = tokens.surfaceElevated,
            border = BorderStroke(1.dp, tokens.border),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        val defaultMonthName = state.monthlyThemes[settings.defaultMonthlyThemeId]?.name
                            ?: settings.defaultMonthlyThemeId
                        OutlinedButton(
                            onClick = { showDefaultMonthMenu = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(defaultMonthName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(
                            expanded = showDefaultMonthMenu,
                            onDismissRequest = { showDefaultMonthMenu = false },
                        ) {
                            BuiltInThemesCatalog.monthlyThemes.forEach { preset ->
                                val livePreset = state.monthlyThemes[preset.id] ?: preset
                                DropdownMenuItem(
                                    text = { Text(livePreset.name) },
                                    onClick = {
                                        showDefaultMonthMenu = false
                                        onUpdateSettings(settings.copy(defaultMonthlyThemeId = livePreset.id))
                                    },
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showTimezoneMenu = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(settings.timezone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(
                            expanded = showTimezoneMenu,
                            onDismissRequest = { showTimezoneMenu = false },
                        ) {
                            val zones = (COMMON_TIMEZONES + ZoneId.systemDefault().id).distinct()
                            zones.forEach { tz ->
                                DropdownMenuItem(
                                    text = { Text(tz) },
                                    onClick = {
                                        showTimezoneMenu = false
                                        onUpdateSettings(settings.copy(timezone = tz))
                                    },
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Overlapping Festival Priority Rule",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST to "Highest Priority",
                        FestivalPriorityStrategy.LATEST_SCHEDULE_WINS to "Latest Start Wins",
                        FestivalPriorityStrategy.SPECIFIC_ORDER to "First Created Wins",
                    ).forEach { (strategy, label) ->
                        FilterChip(
                            selected = settings.priorityStrategy() == strategy,
                            onClick = {
                                onUpdateSettings(settings.copy(festivalPriority = strategy.name))
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AdminSectionHeader("Festival Schedules (${state.schedules.size})")
            Button(
                onClick = {
                    editingSchedule = null
                    showScheduleDialog = true
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("add_festival_schedule_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Schedule Festival")
            }
        }

        if (state.schedules.isEmpty()) {
            AdminEmptyState(
                icon = Icons.Rounded.Event,
                title = "No festival schedules yet",
                subtitle = "Schedule any festival with custom dates, priority, auto-activation, and automatic restoration.",
            )
        } else {
            val fmt = remember { SimpleDateFormat("MMM d, yyyy · hh:mm a", Locale.US) }
            val activeScheduleId = state.resolved.activeSchedule?.id
            state.schedules.forEach { entry ->
                val isCurrentlyActive = activeScheduleId == entry.id ||
                    (!entry.cancelled && (entry.manualActivated || (entry.autoActivate && now in entry.startAt..entry.endAt)))
                val statusText = when {
                    entry.cancelled -> "CANCELLED"
                    isCurrentlyActive -> "ACTIVE NOW"
                    now < entry.startAt -> "UPCOMING"
                    else -> "COMPLETED"
                }
                val statusTint = when {
                    entry.cancelled -> AdminPalette.Crimson
                    isCurrentlyActive -> AdminPalette.Emerald
                    now < entry.startAt -> AdminPalette.Cyan
                    else -> tokens.textSecondary
                }
                val targetName = state.findThemeById(entry.themeId)?.name ?: entry.themeId

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = tokens.surfaceElevated,
                    border = BorderStroke(
                        if (isCurrentlyActive) 1.6.dp else 1.dp,
                        if (isCurrentlyActive) AdminPalette.Emerald else tokens.border,
                    ),
                    modifier = Modifier.testTag("schedule_card_${entry.id}"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.festivalName} -> $targetName",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "${fmt.format(Date(entry.startAt))} to ${fmt.format(Date(entry.endAt))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                                Text(
                                    text = "Priority ${entry.priority} · Auto-restore: ${if (entry.autoRestorePrevious) "On" else "Off"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = statusTint.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusTint,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!entry.manualActivated && !entry.cancelled) {
                                OutlinedButton(
                                    onClick = { onActivateSchedule(entry.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Activate", maxLines = 1)
                                }
                            } else if (!entry.cancelled) {
                                OutlinedButton(
                                    onClick = { onCancelSchedule(entry.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cancel", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    editingSchedule = entry
                                    showScheduleDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onDeleteSchedule(entry.id) },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete schedule", tint = AdminPalette.Crimson)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScheduleDialog) {
        ScheduleEditorDialog(
            existing = editingSchedule,
            themes = state.allThemes,
            currentActiveThemeId = state.resolved.theme.id,
            onDismiss = { showScheduleDialog = false },
            onSave = { entry ->
                showScheduleDialog = false
                onSaveSchedule(entry)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleEditorDialog(
    existing: ScheduledThemeEntry?,
    themes: List<GlobalThemeConfig>,
    currentActiveThemeId: String,
    onDismiss: () -> Unit,
    onSave: (ScheduledThemeEntry) -> Unit,
) {
    val defaultTheme = themes.firstOrNull { it.id == existing?.themeId }
        ?: BuiltInThemesCatalog.festivalThemes.first()
    var festivalName by remember { mutableStateOf(existing?.festivalName ?: defaultTheme.name) }
    var selectedThemeId by remember { mutableStateOf(defaultTheme.id) }
    var showThemeMenu by remember { mutableStateOf(false) }

    val dayMs = 86_400_000L
    var startAt by remember { mutableLongStateOf(existing?.startAt ?: System.currentTimeMillis()) }
    var endAt by remember { mutableLongStateOf(existing?.endAt ?: (System.currentTimeMillis() + 3 * dayMs)) }
    var priority by remember { mutableIntStateOf(existing?.priority ?: 20) }
    var autoActivate by remember { mutableStateOf(existing?.autoActivate ?: true) }
    var autoRestore by remember { mutableStateOf(existing?.autoRestorePrevious ?: true) }

    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Schedule Festival Theme" else "Edit Festival Schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = festivalName,
                    onValueChange = { festivalName = it.take(60) },
                    label = { Text("Festival / Event Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box {
                    val chosenName = themes.firstOrNull { it.id == selectedThemeId }?.name ?: selectedThemeId
                    OutlinedButton(
                        onClick = { showThemeMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Theme: $chosenName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(
                        expanded = showThemeMenu,
                        onDismissRequest = { showThemeMenu = false },
                    ) {
                        themes.forEach { t ->
                            DropdownMenuItem(
                                text = { Text("${t.name} (${t.category.name})") },
                                onClick = {
                                    showThemeMenu = false
                                    selectedThemeId = t.id
                                    if (existing == null) festivalName = t.name
                                },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { pickingStartDate = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Start: ${fmt.format(Date(startAt))}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { pickingEndDate = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("End: ${fmt.format(Date(endAt))}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedTextField(
                    value = priority.toString(),
                    onValueChange = { raw ->
                        raw.toIntOrNull()?.let { priority = it.coerceIn(0, 999) }
                    },
                    label = { Text("Overlap Priority (higher wins)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { autoActivate = !autoActivate },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-activate on start date", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoActivate, onCheckedChange = { autoActivate = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { autoRestore = !autoRestore },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-restore previous after end", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoRestore, onCheckedChange = { autoRestore = it })
                }
                if (endAt <= startAt) {
                    Text(
                        text = "End date must be after start date.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ScheduledThemeEntry(
                            id = existing?.id.orEmpty(),
                            festivalName = festivalName.trim(),
                            themeId = selectedThemeId,
                            startAt = startAt,
                            endAt = endAt,
                            priority = priority,
                            autoActivate = autoActivate,
                            autoRestorePrevious = autoRestore,
                            restoreThemeId = existing?.restoreThemeId ?: currentActiveThemeId,
                            manualActivated = existing?.manualActivated ?: false,
                            cancelled = false,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            createdBy = existing?.createdBy.orEmpty(),
                        ),
                    )
                },
                enabled = festivalName.isNotBlank() && endAt > startAt,
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (pickingStartDate) {
        val dpState = rememberDatePickerState(initialSelectedDateMillis = startAt)
        DatePickerDialog(
            onDismissRequest = { pickingStartDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let {
                        startAt = it
                        if (endAt <= startAt) endAt = startAt + dayMs
                    }
                    pickingStartDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingStartDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = dpState) }
    }

    if (pickingEndDate) {
        val dpState = rememberDatePickerState(initialSelectedDateMillis = endAt)
        DatePickerDialog(
            onDismissRequest = { pickingEndDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { endAt = it + dayMs - 1000L }
                    pickingEndDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingEndDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = dpState) }
    }
}
