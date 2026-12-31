package Shabaz.aura.ai.ui.admin.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.data.theme.GlobalThemeCodec
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.GlobalThemeState
import Shabaz.aura.ai.data.theme.ThemeHistoryEntry
import Shabaz.aura.ai.ui.admin.AdminEmptyState
import Shabaz.aura.ai.ui.admin.AdminPalette
import Shabaz.aura.ai.ui.admin.AdminSectionHeader
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ThemeHistorySection(
    state: GlobalThemeState,
    onRestorePrevious: () -> Unit,
    onRevertDefault: () -> Unit,
    onRestoreHistoryEntry: (ThemeHistoryEntry) -> Unit,
    onPreviewTheme: (GlobalThemeConfig) -> Unit,
    onEditCustomTheme: (GlobalThemeConfig) -> Unit,
    onApplyCustomTheme: (GlobalThemeConfig) -> Unit,
    onDeleteCustomTheme: (String) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    var inspectedEntry by remember { mutableStateOf<ThemeHistoryEntry?>(null) }
    var confirmRevertDefault by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AdminSectionHeader("Quick Rollback Controls")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = tokens.surfaceElevated,
            border = BorderStroke(1.dp, tokens.border),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Current: ${state.resolved.theme.name} (v${state.activeRecord.themeVersion})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                )
                Text(
                    text = "Previous theme ID: ${state.activeRecord.previousThemeId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onRestorePrevious,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_previous_theme_button"),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore Previous", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { confirmRevertDefault = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AdminPalette.Amber,
                            contentColor = auraContrastOn(AdminPalette.Amber),
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("revert_default_aura_theme_button"),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Revert to Default", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (state.customThemes.isNotEmpty()) {
            AdminSectionHeader("Saved Custom Themes (${state.customThemes.size})")
            state.customThemes.values.sortedByDescending { it.updatedAt }.forEach { custom ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemePreviewCard(
                        theme = custom,
                        isActive = state.resolved.theme.id == custom.id,
                        isScheduledNow = false,
                        onPreview = { onPreviewTheme(custom) },
                        onEdit = { onEditCustomTheme(custom) },
                        onApply = { onApplyCustomTheme(custom) },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { onDeleteCustomTheme(custom.id) },
                            modifier = Modifier.testTag("delete_custom_theme_${custom.id}"),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = AdminPalette.Crimson, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Remove Saved Custom Theme", color = AdminPalette.Crimson)
                        }
                    }
                }
            }
        }

        AdminSectionHeader("Theme Audit History (${state.history.size})")
        if (state.history.isEmpty()) {
            AdminEmptyState(
                icon = Icons.Rounded.History,
                title = "No theme publications recorded yet",
                subtitle = "Every published, restored, or scheduled theme change appears here with full rollback snapshots.",
            )
        } else {
            val fmt = remember { SimpleDateFormat("MMM d, yyyy · hh:mm a", Locale.US) }
            state.history.forEach { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = tokens.surfaceElevated,
                    border = BorderStroke(1.dp, tokens.border),
                    modifier = Modifier.testTag("theme_history_card_${entry.id}"),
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
                                    text = "${entry.previousThemeName} -> ${entry.newThemeName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${entry.adminEmail} · ${fmt.format(Date(entry.timestamp))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = AdminPalette.Indigo.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = "${entry.status.uppercase()} · v${entry.configVersion}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AdminPalette.Indigo,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { inspectedEntry = entry },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("View Config", maxLines = 1)
                            }
                            Button(
                                onClick = { onRestoreHistoryEntry(entry) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restore Theme", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmRevertDefault) {
        AlertDialog(
            onDismissRequest = { confirmRevertDefault = false },
            title = { Text("Revert to Default Aura Theme?") },
            text = { Text("This publishes Aura Classic globally and restores clean default styling for all users.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRevertDefault = false
                        onRevertDefault()
                    },
                ) { Text("Revert Globally") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevertDefault = false }) { Text("Cancel") }
            },
        )
    }

    inspectedEntry?.let { entry ->
        val configJson = remember(entry) {
            entry.themeSnapshot?.let { GlobalThemeCodec.json.encodeToString(it) }
                ?: "No embedded snapshot (Target ID: ${entry.newThemeId}, Category: ${entry.themeCategory})"
        }
        AlertDialog(
            onDismissRequest = { inspectedEntry = null },
            title = { Text("${entry.newThemeName} · v${entry.configVersion}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = configJson,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = entry
                    inspectedEntry = null
                    onRestoreHistoryEntry(target)
                }) { Text("Restore This Config") }
            },
            dismissButton = {
                TextButton(onClick = { inspectedEntry = null }) { Text("Close") }
            },
        )
    }
}
