package Shabaz.aura.ai.ui.admin.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.HarnessApp
import Shabaz.aura.ai.data.theme.BuiltInThemesCatalog
import Shabaz.aura.ai.data.theme.GlobalThemeCategory
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.GlobalThemeState
import Shabaz.aura.ai.data.theme.ThemeResolutionSource
import Shabaz.aura.ai.ui.admin.AdminEmptyState
import Shabaz.aura.ai.ui.admin.AdminMetricCard
import Shabaz.aura.ai.ui.admin.AdminPalette
import Shabaz.aura.ai.ui.admin.AdminSectionHeader
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class ThemeDashboardSection(
    val title: String,
    val icon: ImageVector,
    val tag: String,
) {
    ALL("All Themes", Icons.Rounded.Palette, "theme_section_all"),
    MONTHLY("Monthly Themes", Icons.Rounded.CalendarMonth, "theme_section_monthly"),
    FESTIVAL("Festival Themes", Icons.Rounded.Celebration, "theme_section_festival"),
    ACTIVE("Active Theme", Icons.Rounded.CheckCircle, "theme_section_active"),
    PREVIEW("Theme Preview", Icons.Rounded.Visibility, "theme_section_preview"),
    SCHEDULED("Scheduled Themes", Icons.Rounded.Schedule, "theme_section_scheduled"),
    HISTORY("Theme History", Icons.Rounded.History, "theme_section_history"),
    CUSTOMIZE("Theme Customization", Icons.Rounded.ColorLens, "theme_section_customize"),
}

@Composable
internal fun AdminThemesTab(
    scope: CoroutineScope,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as HarnessApp).container.globalThemes
    val themeState by repo.state.collectAsStateWithLifecycle()
    val tokens = LocalAuraThemeTokens.current

    var selectedSection by remember { mutableStateOf(ThemeDashboardSection.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var previewTarget by remember { mutableStateOf<GlobalThemeConfig?>(null) }
    var customizeTarget by remember { mutableStateOf<GlobalThemeConfig?>(null) }
    var pendingApplyTarget by remember { mutableStateOf<GlobalThemeConfig?>(null) }
    var isPublishing by remember { mutableStateOf(false) }

    LaunchedEffect(repo) {
        repo.ensureBuiltInThemesSeeded()
    }

    val activeTheme = themeState.resolved.theme
    val filteredThemes = remember(themeState.allThemes, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val builtInOnly = themeState.allThemes.filter { it.category != GlobalThemeCategory.DEFAULT }
        if (q.isEmpty()) builtInOnly
        else builtInOnly.filter {
            it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.category.name.lowercase().contains(q)
        }
    }
    val monthlyList = remember(themeState.monthlyThemes) {
        BuiltInThemesCatalog.monthlyThemes.map { themeState.monthlyThemes[it.id] ?: it }
    }
    val festivalList = remember(themeState.festivalThemes) {
        BuiltInThemesCatalog.festivalThemes.map { themeState.festivalThemes[it.id] ?: it }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Horizontal 8-section dashboard switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeDashboardSection.entries.forEach { section ->
                FilterChip(
                    selected = selectedSection == section,
                    onClick = { selectedSection = section },
                    leadingIcon = { Icon(section.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(section.title, maxLines = 1) },
                    modifier = Modifier.testTag(section.tag),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live Global Theme Summary Strip
            item(key = "theme_status_banner") {
                GlobalThemeStatusBanner(
                    state = themeState,
                    onPreviewActive = { previewTarget = activeTheme },
                    onCustomizeActive = { customizeTarget = activeTheme },
                    onRevertDefault = { pendingApplyTarget = BuiltInThemesCatalog.DEFAULT_AURA_THEME },
                )
            }

            when (selectedSection) {
                ThemeDashboardSection.ALL -> {
                    item(key = "all_themes_search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            placeholder = { Text("Search 24 themes + custom presets...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("themes_search_input"),
                        )
                    }
                    item(key = "all_themes_header") {
                        AdminSectionHeader("All Themes (${filteredThemes.size})")
                    }
                    if (filteredThemes.isEmpty()) {
                        item(key = "all_themes_empty") {
                            AdminEmptyState(
                                icon = Icons.Rounded.Palette,
                                title = "No matching themes",
                                subtitle = "Try clearing your search filter to see all 12 Monthly and 12 Festival themes.",
                            )
                        }
                    } else {
                        items(filteredThemes, key = { it.id }) { theme ->
                            ThemePreviewCard(
                                theme = theme,
                                isActive = activeTheme.id == theme.id,
                                isScheduledNow = themeState.resolved.activeSchedule?.themeId == theme.id,
                                onPreview = { previewTarget = theme },
                                onEdit = { customizeTarget = theme },
                                onApply = { pendingApplyTarget = theme },
                            )
                        }
                    }
                }

                ThemeDashboardSection.MONTHLY -> {
                    item(key = "monthly_header") {
                        AdminSectionHeader("12 Monthly Themes (Jan – Dec)")
                    }
                    items(monthlyList, key = { it.id }) { theme ->
                        ThemePreviewCard(
                            theme = theme,
                            isActive = activeTheme.id == theme.id,
                            isScheduledNow = themeState.resolved.activeSchedule?.themeId == theme.id,
                            onPreview = { previewTarget = theme },
                            onEdit = { customizeTarget = theme },
                            onApply = { pendingApplyTarget = theme },
                        )
                    }
                }

                ThemeDashboardSection.FESTIVAL -> {
                    item(key = "festival_header") {
                        AdminSectionHeader("12 Customizable Festival Themes")
                    }
                    items(festivalList, key = { it.id }) { theme ->
                        ThemePreviewCard(
                            theme = theme,
                            isActive = activeTheme.id == theme.id,
                            isScheduledNow = themeState.resolved.activeSchedule?.themeId == theme.id,
                            onPreview = { previewTarget = theme },
                            onEdit = { customizeTarget = theme },
                            onApply = { pendingApplyTarget = theme },
                        )
                    }
                }

                ThemeDashboardSection.ACTIVE -> {
                    item(key = "active_theme_detail") {
                        AdminSectionHeader("Active Global Theme Details")
                        ThemePreviewCard(
                            theme = activeTheme,
                            isActive = true,
                            isScheduledNow = themeState.resolved.activeSchedule != null,
                            onPreview = { previewTarget = activeTheme },
                            onEdit = { customizeTarget = activeTheme },
                            onApply = { pendingApplyTarget = activeTheme },
                        )
                    }
                }

                ThemeDashboardSection.PREVIEW -> {
                    item(key = "preview_launcher") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Full-App Interactive Preview Sandbox",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "Inspect Home, AI Chat, Message Bubbles, Image/File/Voice upload sheets, Sidebar, Settings, User Profile, and Dialogs in Light & Dark modes without modifying the live app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                                Button(
                                    onClick = { previewTarget = activeTheme },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("launch_full_preview_active_button"),
                                ) {
                                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Launch Preview for ${activeTheme.name}")
                                }
                            }
                        }
                    }
                    items(filteredThemes, key = { "prev_${it.id}" }) { theme ->
                        ThemePreviewCard(
                            theme = theme,
                            isActive = activeTheme.id == theme.id,
                            isScheduledNow = themeState.resolved.activeSchedule?.themeId == theme.id,
                            onPreview = { previewTarget = theme },
                            onEdit = { customizeTarget = theme },
                            onApply = { pendingApplyTarget = theme },
                        )
                    }
                }

                ThemeDashboardSection.SCHEDULED -> {
                    item(key = "scheduler_section") {
                        ThemeSchedulerSection(
                            state = themeState,
                            onUpdateSettings = { next ->
                                scope.launch {
                                    repo.updateThemeSettings(next)
                                        .onSuccess { onFeedback("Theme schedule settings saved") }
                                        .onFailure { onFeedback(it.message ?: "Failed to save settings") }
                                }
                            },
                            onClearManualOverride = {
                                scope.launch {
                                    repo.clearManualOverrideAndResumeAutoMonthly()
                                        .onSuccess { onFeedback("Manual override cleared · Auto-Monthly resumed") }
                                        .onFailure { onFeedback(it.message ?: "Failed to clear override") }
                                }
                            },
                            onSaveSchedule = { entry ->
                                scope.launch {
                                    repo.upsertScheduledFestival(entry)
                                        .onSuccess { onFeedback("Scheduled ${it.festivalName}") }
                                        .onFailure { onFeedback(it.message ?: "Failed to schedule festival") }
                                }
                            },
                            onActivateSchedule = { id ->
                                scope.launch {
                                    repo.activateScheduledFestival(id)
                                        .onSuccess { onFeedback("Festival schedule activated live") }
                                        .onFailure { onFeedback(it.message ?: "Activation failed") }
                                }
                            },
                            onCancelSchedule = { id ->
                                scope.launch {
                                    repo.cancelScheduledFestival(id)
                                        .onSuccess { onFeedback("Festival schedule cancelled") }
                                        .onFailure { onFeedback(it.message ?: "Cancellation failed") }
                                }
                            },
                            onDeleteSchedule = { id ->
                                scope.launch {
                                    repo.deleteScheduledFestival(id)
                                        .onSuccess { onFeedback("Schedule deleted") }
                                        .onFailure { onFeedback(it.message ?: "Delete failed") }
                                }
                            },
                        )
                    }
                }

                ThemeDashboardSection.HISTORY -> {
                    item(key = "history_section") {
                        ThemeHistorySection(
                            state = themeState,
                            onRestorePrevious = {
                                scope.launch {
                                    repo.restorePreviousTheme()
                                        .onSuccess { onFeedback("Restored previous theme globally") }
                                        .onFailure { onFeedback(it.message ?: "Rollback failed") }
                                }
                            },
                            onRevertDefault = {
                                scope.launch {
                                    repo.revertToDefaultAuraTheme()
                                        .onSuccess { onFeedback("Reverted to Aura Classic default theme") }
                                        .onFailure { onFeedback(it.message ?: "Revert failed") }
                                }
                            },
                            onRestoreHistoryEntry = { entry ->
                                scope.launch {
                                    repo.restoreFromHistoryEntry(entry)
                                        .onSuccess { onFeedback("Restored ${entry.newThemeName} globally") }
                                        .onFailure { onFeedback(it.message ?: "Could not restore theme") }
                                }
                            },
                            onPreviewTheme = { previewTarget = it },
                            onEditCustomTheme = { customizeTarget = it },
                            onApplyCustomTheme = { pendingApplyTarget = it },
                            onDeleteCustomTheme = { id ->
                                scope.launch {
                                    repo.deleteCustomTheme(id)
                                        .onSuccess { onFeedback("Custom theme deleted") }
                                        .onFailure { onFeedback(it.message ?: "Could not delete custom theme") }
                                }
                            },
                        )
                    }
                }

                ThemeDashboardSection.CUSTOMIZE -> {
                    item(key = "customizer_launchpad") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Advanced Theme Customization Studio",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "Edit every Light & Dark token (colors, bubbles, inputs, navigation, gradients, corner radius, card style, artwork motifs) with live HEX validation.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { customizeTarget = activeTheme },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Edit Active", maxLines = 1)
                                    }
                                    Button(
                                        onClick = {
                                            customizeTarget = BuiltInThemesCatalog.DEFAULT_AURA_THEME.copy(
                                                id = "",
                                                name = "Custom Aura Edition",
                                                category = GlobalThemeCategory.CUSTOM,
                                                isCustomSaved = true,
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Create New", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    items(filteredThemes, key = { "cust_${it.id}" }) { theme ->
                        ThemePreviewCard(
                            theme = theme,
                            isActive = activeTheme.id == theme.id,
                            isScheduledNow = themeState.resolved.activeSchedule?.themeId == theme.id,
                            onPreview = { previewTarget = theme },
                            onEdit = { customizeTarget = theme },
                            onApply = { pendingApplyTarget = theme },
                        )
                    }
                }
            }
        }
    }

    // Isolated Full-App Interactive Live Preview
    previewTarget?.let { target ->
        FullAppThemePreviewDialog(
            previewTheme = target,
            onExitPreview = { previewTarget = null },
            onRequestApply = { chosen ->
                pendingApplyTarget = chosen
            },
        )
    }

    // Full Theme Customizer Studio
    customizeTarget?.let { target ->
        ThemeCustomizerDialog(
            initialTheme = target,
            onPreview = { draft -> previewTarget = draft },
            onSave = { draft, saveAsNew ->
                scope.launch {
                    repo.saveThemeCustomization(draft, saveAsNewCustomPreset = saveAsNew)
                        .onSuccess { saved ->
                            customizeTarget = null
                            onFeedback("Saved \"${saved.name}\" (v${saved.version})")
                        }
                        .onFailure { onFeedback(it.message ?: "Save failed") }
                }
            },
            onApply = { draft ->
                pendingApplyTarget = draft
            },
            onResetToBuiltIn = { id ->
                scope.launch {
                    repo.resetThemeToBuiltIn(id)
                        .onSuccess { onFeedback("Reset theme to factory preset") }
                        .onFailure { onFeedback(it.message ?: "Reset failed") }
                }
            },
            onDismiss = { customizeTarget = null },
        )
    }

    // Explicit Publish Confirmation
    pendingApplyTarget?.let { target ->
        ConfirmApplyThemeDialog(
            theme = target,
            isPublishing = isPublishing,
            onConfirm = {
                isPublishing = true
                scope.launch {
                    repo.publishTheme(target, manualOverride = true, status = "published")
                        .onSuccess {
                            pendingApplyTarget = null
                            previewTarget = null
                            customizeTarget = null
                            onFeedback("Published \"${target.name}\" globally!")
                        }
                        .onFailure { err ->
                            onFeedback(err.message ?: "Failed to publish theme")
                        }
                    isPublishing = false
                }
            },
            onDismiss = { pendingApplyTarget = null },
        )
    }
}

@Composable
private fun GlobalThemeStatusBanner(
    state: GlobalThemeState,
    onPreviewActive: () -> Unit,
    onCustomizeActive: () -> Unit,
    onRevertDefault: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val resolved = state.resolved
    val sourceLabel = when (resolved.source) {
        ThemeResolutionSource.MANUAL_OVERRIDE -> "Manual Override"
        ThemeResolutionSource.SCHEDULED_FESTIVAL -> "Festival Schedule: ${resolved.activeSchedule?.festivalName.orEmpty()}"
        ThemeResolutionSource.SCHEDULED_WINDOW -> "Scheduled Rollout"
        ThemeResolutionSource.AUTO_MONTHLY -> "Auto Monthly (${state.settings.timezone})"
        ThemeResolutionSource.DEFAULT_FALLBACK -> "Default Fallback"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdminMetricCard(
                label = "Active Theme",
                value = resolved.theme.name,
                icon = Icons.Rounded.Palette,
                subtitle = sourceLabel,
                accent = AdminPalette.Indigo,
                modifier = Modifier.weight(1.4f),
            )
            AdminMetricCard(
                label = "Sync",
                value = if (state.isFirebaseConnected) "LIVE" else "CACHE",
                icon = Icons.Rounded.Sync,
                subtitle = "v${state.activeRecord.themeVersion} · ${state.schedules.size} sched",
                accent = if (state.isFirebaseConnected) AdminPalette.Emerald else AdminPalette.Amber,
                modifier = Modifier.weight(1f),
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = tokens.surfaceElevated,
            border = BorderStroke(1.dp, tokens.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onPreviewActive,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Preview Active", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onCustomizeActive,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Customize", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onRevertDefault,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Default", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
