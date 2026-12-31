package Shabaz.aura.ai.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.data.diagnostics.AuraDiagnosticRepository
import Shabaz.aura.ai.data.diagnostics.BugGroup
import Shabaz.aura.ai.data.diagnostics.BugStatus
import Shabaz.aura.ai.data.diagnostics.DiagnosticReport
import Shabaz.aura.ai.data.diagnostics.ErrorSeverity
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.flow.catch

@Composable
internal fun AdminBugsTab(
    diagnosticRepo: AuraDiagnosticRepository,
    onOpenReport: (DiagnosticReport) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    var syncError by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    val reports by remember(diagnosticRepo, refreshTick) {
        diagnosticRepo.observeReports(250).catch { e ->
            syncError = e.message ?: "Unable to load diagnostic reports."
            emit(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val groups by remember(diagnosticRepo, refreshTick) {
        diagnosticRepo.observeBugGroups(200).catch { emit(emptyList()) }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }
    var showGrouped by remember { mutableStateOf(false) }

    val totalErrors = reports.size
    val newErrors = reports.count { it.statusEnum == BugStatus.NEW }
    val criticalErrors = reports.count { it.severityEnum == ErrorSeverity.CRITICAL }
    val investigatingErrors = reports.count { it.statusEnum == BugStatus.INVESTIGATING }
    val fixedErrors = reports.count { it.statusEnum == BugStatus.FIXED || it.statusEnum == BugStatus.RESOLVED }
    val affectedUsers = remember(reports) {
        reports.flatMap { r ->
            if (r.userEmail.isNotBlank()) listOf(r.userEmail.lowercase())
            else if (r.userId.isNotBlank()) listOf(r.userId)
            else r.affectedUsers
        }.distinct().size
    }

    val filters = listOf("All", "Critical", "High", "Medium", "Low", "New", "Investigating", "Fixed", "Resolved")

    val filteredReports = remember(reports, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        reports.filter { report ->
            val matchesFilter = when (activeFilter) {
                "Critical" -> report.severityEnum == ErrorSeverity.CRITICAL
                "High" -> report.severityEnum == ErrorSeverity.HIGH
                "Medium" -> report.severityEnum == ErrorSeverity.MEDIUM
                "Low" -> report.severityEnum == ErrorSeverity.LOW
                "New" -> report.statusEnum == BugStatus.NEW
                "Investigating" -> report.statusEnum == BugStatus.INVESTIGATING
                "Fixed" -> report.statusEnum == BugStatus.FIXED
                "Resolved" -> report.statusEnum == BugStatus.RESOLVED
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                report.reportId.lowercase().contains(q) ||
                report.userName.lowercase().contains(q) ||
                report.userEmail.lowercase().contains(q) ||
                report.userId.lowercase().contains(q) ||
                report.exceptionClass.lowercase().contains(q) ||
                report.originalMessage.lowercase().contains(q) ||
                report.missingLibrary.lowercase().contains(q) ||
                report.errorTitle.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val filteredGroups = remember(groups, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        groups.filter { g ->
            val matchesFilter = when (activeFilter) {
                "Critical" -> ErrorSeverity.fromKey(g.severity) == ErrorSeverity.CRITICAL
                "High" -> ErrorSeverity.fromKey(g.severity) == ErrorSeverity.HIGH
                "Medium" -> ErrorSeverity.fromKey(g.severity) == ErrorSeverity.MEDIUM
                "Low" -> ErrorSeverity.fromKey(g.severity) == ErrorSeverity.LOW
                "New" -> BugStatus.fromKey(g.status) == BugStatus.NEW
                "Investigating" -> BugStatus.fromKey(g.status) == BugStatus.INVESTIGATING
                "Fixed" -> BugStatus.fromKey(g.status) == BugStatus.FIXED
                "Resolved" -> BugStatus.fromKey(g.status) == BugStatus.RESOLVED
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                g.errorTitle.lowercase().contains(q) ||
                g.exceptionClass.lowercase().contains(q) ||
                g.missingLibrary.lowercase().contains(q) ||
                g.signature.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.secondaryBackground),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AdminSyncBar(
                loading = false,
                error = syncError,
                lastSyncedAt = reports.maxOfOrNull { it.lastSeen } ?: 0L,
                onRefresh = {
                    syncError = null
                    refreshTick++
                },
            )
        }

        // 2x3 Metric Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdminMetricCard("Total Errors", totalErrors.toString(), Icons.Rounded.BugReport, tokens.accent, modifier = Modifier.weight(1f))
                    AdminMetricCard("New Errors", newErrors.toString(), Icons.Rounded.FiberNew, tokens.cyanAccent, modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdminMetricCard("Critical", criticalErrors.toString(), Icons.Rounded.Error, tokens.error, modifier = Modifier.weight(1f))
                    AdminMetricCard("Investigating", investigatingErrors.toString(), Icons.Rounded.Troubleshoot, tokens.warning, modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdminMetricCard("Fixed / Resolved", fixedErrors.toString(), Icons.Rounded.CheckCircle, tokens.success, modifier = Modifier.weight(1f))
                    AdminMetricCard("Affected Users", affectedUsers.toString(), Icons.Rounded.Group, AdminPalette.Violet, modifier = Modifier.weight(1f))
                }
            }
        }

        // Search box
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bugs_search_input"),
                singleLine = true,
                placeholder = {
                    Text(
                        "Search user, Gmail, UID, ID, exception, library…",
                        color = tokens.placeholder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = tokens.iconColor)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = tokens.iconColor)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = tokens.inputBackground,
                    unfocusedContainerColor = tokens.inputBackground,
                    focusedBorderColor = tokens.accent,
                    unfocusedBorderColor = tokens.border,
                    focusedTextColor = tokens.textPrimary,
                    unfocusedTextColor = tokens.textPrimary,
                ),
            )
        }

        // View mode toggle: Reports vs Grouped Bugs
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "All Reports (${filteredReports.size})", true to "Grouped (${filteredGroups.size})").forEach { (grouped, label) ->
                    val selected = showGrouped == grouped
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showGrouped = grouped },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) tokens.accent else tokens.surface,
                        border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                    ) {
                        Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Filter chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { label ->
                    val selected = activeFilter == label
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { activeFilter = label },
                        shape = RoundedCornerShape(50),
                        color = if (selected) tokens.accent else tokens.surface,
                        border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (!showGrouped) {
            if (filteredReports.isEmpty()) {
                item {
                    AdminEmptyState(
                        icon = Icons.Rounded.BugReport,
                        title = "No matching error reports",
                        subtitle = if (reports.isEmpty()) {
                            "Crash and runtime diagnostic reports submitted by devices appear here automatically."
                        } else {
                            "Try clearing your search or selecting a different status filter."
                        },
                    )
                }
            } else {
                items(filteredReports, key = { it.reportId }) { report ->
                    DiagnosticReportCard(
                        report = report,
                        onClick = { onOpenReport(report) },
                    )
                }
            }
        } else {
            if (filteredGroups.isEmpty()) {
                item {
                    AdminEmptyState(
                        icon = Icons.Rounded.BugReport,
                        title = "No grouped issues yet",
                        subtitle = "Errors sharing the same exception, location, and library are automatically grouped here.",
                    )
                }
            } else {
                items(filteredGroups, key = { it.groupId }) { group ->
                    BugGroupCard(
                        group = group,
                        onClick = {
                            val match = reports.firstOrNull { it.reportId == group.latestReportId }
                                ?: reports.firstOrNull { it.signature == group.signature }
                            if (match != null) onOpenReport(match)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticReportCard(
    report: DiagnosticReport,
    onClick: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val sevColor = severityColor(report.severityEnum)
    val statusColor = bugStatusColor(report.statusEnum)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("bug_report_card_${report.reportId}"),
        shape = RoundedCornerShape(18.dp),
        color = tokens.surface,
        border = BorderStroke(
            1.dp,
            if (report.severityEnum == ErrorSeverity.CRITICAL) sevColor.copy(alpha = 0.5f) else tokens.border,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = report.reportId,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accent,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdminStatusPill(report.severityEnum.label.uppercase(), sevColor)
                    AdminStatusPill(report.statusEnum.label.uppercase(), statusColor)
                }
            }

            Text(
                text = report.errorTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = report.exceptionClass,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = tokens.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (report.missingLibrary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.warning.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = tokens.warning, modifier = Modifier.size(14.dp))
                        Text(
                            text = report.missingLibrary,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.warning,
                        )
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tokens.divider),
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = report.userName.ifBlank { "Anonymous User" },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = report.userEmail.ifBlank { report.installationId.ifBlank { "No email" } },
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "v${report.appVersion.ifBlank { "?" }} · ${report.deviceModel.ifBlank { "Unknown" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                    )
                    Text(
                        text = fmtDate(report.lastSeen),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BugGroupCard(
    group: BugGroup,
    onClick: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val sev = ErrorSeverity.fromKey(group.severity)
    val st = BugStatus.fromKey(group.status)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.border),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AdminStatusPill(sev.label.uppercase(), severityColor(sev))
                AdminStatusPill("${group.occurrenceCount}x · ${group.affectedUsers.size} users", tokens.accent)
            }
            Text(group.errorTitle.ifBlank { group.exceptionClass }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
            Text(group.exceptionClass, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = tokens.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Status: ${st.label}", style = MaterialTheme.typography.labelSmall, color = bugStatusColor(st), fontWeight = FontWeight.SemiBold)
                Text("Last seen ${fmtDate(group.lastSeen)}", style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)
            }
        }
    }
}

@Composable
internal fun severityColor(severity: ErrorSeverity): Color {
    val isDark = LocalAuraThemeTokens.current.isDark
    return when (severity) {
        ErrorSeverity.CRITICAL -> AdminPalette.Crimson
        ErrorSeverity.HIGH -> if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C)
        ErrorSeverity.MEDIUM -> AdminPalette.Amber
        ErrorSeverity.LOW -> AdminPalette.Cyan
    }
}

@Composable
internal fun bugStatusColor(status: BugStatus): Color {
    val isDark = LocalAuraThemeTokens.current.isDark
    return when (status) {
        BugStatus.NEW -> AdminPalette.Indigo
        BugStatus.INVESTIGATING -> AdminPalette.Amber
        BugStatus.WAITING_FOR_USER -> AdminPalette.Cyan
        BugStatus.FIX_IN_PROGRESS -> if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        BugStatus.FIXED, BugStatus.RESOLVED -> AdminPalette.Emerald
        BugStatus.DUPLICATE -> if (isDark) Color(0xFF9AA9BB) else Color(0xFF1F2937)
        BugStatus.INVALID_REPORT -> AdminPalette.Crimson
    }
}
