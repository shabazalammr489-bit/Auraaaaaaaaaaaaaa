package Shabaz.aura.ai.ui.admin

import android.app.DatePickerDialog
import android.content.Context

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.admin.AdminAccessSnapshot
import Shabaz.aura.ai.data.admin.AdminAuthorizationRepository
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.UUID

private data class PermissionSpec(
    val group: String,
    val id: String,
    val title: String,
    val detail: String,
)

private val permissionCatalog = listOf(
    PermissionSpec("Users", "users.view", "View users", "See the limited user directory."),
    PermissionSpec("Users", "users.search", "Search users", "Search by UID, email, or display name."),
    PermissionSpec("Users", "users.profile", "View account profiles", "View permitted account and plan details."),
    PermissionSpec(
        "Tokens",
        Shabaz.aura.ai.data.cloud.FirebaseContract.AdminPermissions.WALLET_MANAGE,
        "Manage token wallets",
        "Grant or deduct balances with audited transactions.",
    ),
    PermissionSpec("Users", "users.suspend", "Suspend users", "Temporarily restrict an account."),
    PermissionSpec("Users", "users.reactivate", "Reactivate users", "Restore an eligible account."),
    PermissionSpec("Users", "users.ban", "Ban users", "Permanently block access; owner review is mandatory."),
    PermissionSpec("Users", "users.unban", "Unban users", "Restore an eligible blocked account."),
    PermissionSpec("Users", "users.request_deletion", "Request deletion", "Queue a safe deletion request for owner approval."),
    PermissionSpec("Users", "users.approve_deletion", "Approve deletion", "Approve a deletion request."),
    PermissionSpec("Users", "users.execute_deletion", "Execute deletion", "Run the approved retention-policy workflow."),
    PermissionSpec("Content", "content.reports.view", "View reports", "Review submitted abuse and support reports."),
    PermissionSpec("Content", "content.reports.manage", "Manage reports", "Resolve or assign reports."),
    PermissionSpec("Content", "content.moderate", "Moderate content", "Moderate supported public content."),
    PermissionSpec("App", "app.announcements.manage", "Manage announcements", "Create and publish app notices."),
    PermissionSpec("App", "app.maintenance.manage", "Manage maintenance", "Control planned maintenance state."),
    PermissionSpec("App", "app.features.manage", "Manage features", "Control feature availability."),
    PermissionSpec("App", "app.configuration.manage", "Manage configuration", "Change permitted app settings."),
    PermissionSpec("Themes", "themes.view", "View themes", "Browse published themes."),
    PermissionSpec("Themes", "themes.preview", "Preview themes", "Preview before publishing."),
    PermissionSpec("Themes", "themes.create", "Create themes", "Create Aura themes."),
    PermissionSpec("Themes", "themes.edit", "Edit themes", "Edit theme colors and styling."),
    PermissionSpec("Themes", "themes.schedule", "Schedule themes", "Schedule monthly or festival themes."),
    PermissionSpec("Themes", "themes.publish", "Publish themes", "Publish scheduled or custom themes."),
    PermissionSpec("Themes", "themes.revert", "Revert themes", "Restore a prior theme configuration."),
    PermissionSpec("Analytics", "analytics.view", "View analytics", "View aggregate service statistics."),
    PermissionSpec("Analytics", "analytics.export", "Export analytics", "Export approved aggregate reports."),
    PermissionSpec("Administration", "admins.view", "View administrators", "View delegated administrator records."),
    PermissionSpec("Administration", "admins.invite", "Invite administrators", "Invite only within delegated scope."),
    PermissionSpec("Administration", "admins.delegated.manage", "Manage delegated admins", "Manage only delegated accounts."),
    PermissionSpec("Administration", "admins.activity.view", "View admin activity", "Review administrator activity records."),
    PermissionSpec("Administration", "approvals.review", "Review approvals", "Review requests within delegated scope."),
    PermissionSpec("Security", "security.alerts.view", "View security alerts", "Review non-root security alerts."),
    PermissionSpec("Security", "security.audit.view", "View audit history", "View immutable administrative history."),
)

private enum class AccessSection(val label: String) {
    ADMINS("Administrators"),
    ROLES("Roles & permissions"),
    APPROVALS("Approval center"),
    SECURITY("Security"),
    AUDIT("Audit history"),
}

@Composable
internal fun AdminAccessControlTab(
    repository: AdminAuthorizationRepository,
    scope: CoroutineScope,
    onFeedback: (String) -> Unit,
) {
    var snapshot by remember { mutableStateOf<Map<*, *>?>(null) }
    var selectedSection by remember { mutableStateOf(AccessSection.ADMINS) }
    var query by remember { mutableStateOf("") }
    var approvalFilter by remember { mutableStateOf("pending") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var nextAdminCursor by remember { mutableStateOf("") }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showRoleDialog by remember { mutableStateOf(false) }
    var roleBeingEdited by remember { mutableStateOf<Map<*, *>?>(null) }
    var adminBeingEdited by remember { mutableStateOf<Map<*, *>?>(null) }
    var approvalBeingReviewed by remember { mutableStateOf<Map<*, *>?>(null) }
    var reviewDecision by remember { mutableStateOf("approve") }
    var lockdownDialog by remember { mutableStateOf(false) }

    fun load(reset: Boolean = true) {
        scope.launch {
            loading = true
            error = null
            try {
                val oldAdmins = snapshot?.rows("admins").orEmpty()
                val cursor = if (reset) null else nextAdminCursor
                val result = repository.consoleSnapshot(adminCursor = cursor)
                val returned = result.rows("admins")
                snapshot = if (!reset && oldAdmins.isNotEmpty()) {
                    result + ("admins" to (oldAdmins + returned))
                } else {
                    result
                }
                nextAdminCursor = result.string("nextAdminCursor")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not load the secure administration workspace."
            } finally {
                loading = false
            }
        }
    }

    fun mutate(successMessage: String, action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                onFeedback(successMessage)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFeedback(e.message ?: "The server rejected the administrative change.")
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { load() }

    val admins = snapshot.rows("admins")
    val roles = snapshot.rows("roles")
    val invitations = snapshot.rows("invitations")
    val approvals = snapshot.rows("approvals")
    val auditRows = snapshot.rows("audit")
    val alerts = snapshot.rows("securityAlerts")
    val settings = snapshot?.get("settings") as? Map<*, *> ?: emptyMap<String, Any>()
    val pendingCount = snapshot.maybeNumber("pendingApprovalCount", approvals.count { it.string("status") == "pending" || it.string("status") == "needs_info" })
    val activeAdminCount = snapshot.maybeNumber("activeAdminCount", admins.count { it.string("status") == "active" })
    val newAlertCount = snapshot.maybeNumber("newSecurityAlertCount", alerts.count { it.string("status") == "new" })
    val filteredAdmins = admins.filter { admin ->
        query.isBlank() ||
            admin.string("displayName").contains(query, true) ||
            admin.string("email").contains(query, true) ||
            admin.string("uid").contains(query, true)
    }
    val filteredApprovals = approvals.filter { item ->
        when (approvalFilter) {
            "pending" -> item.string("status") == "pending" || item.string("status") == "needs_info"
            "approved" -> item.string("status") == "approved"
            "rejected" -> item.string("status") == "rejected"
            else -> item.string("status") == "auto_approved"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AccessControlHeader(
                activeAdmins = activeAdminCount,
                pending = pendingCount,
                alerts = newAlertCount,
                loading = loading,
                onRefresh = { load() },
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AccessSection.entries.forEach { section ->
                    FilterChip(
                        selected = selectedSection == section,
                        onClick = { selectedSection = section },
                        label = { Text(section.label, maxLines = 1) },
                    )
                }
            }
        }
        if (error != null) {
            item { AccessErrorCard(error = error.orEmpty(), onRetry = { load() }) }
        }
        when (selectedSection) {
            AccessSection.ADMINS -> {
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Search name, email or UID") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                        )
                        Button(onClick = { showInviteDialog = true }) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Invite")
                        }
                    }
                }
                if (loading && admins.isEmpty()) item { LoadingCard() }
                items(
                    invitations.filter { it.string("status") == "pending" },
                    key = { "invite-${it.string("id")}" },
                ) { invitation ->
                    PendingInvitationCard(invitation) {
                        mutate("Invitation revoked.") {
                            repository.revokeInvitation(invitation.string("id"))
                        }
                    }
                }
                if (!loading && filteredAdmins.isEmpty()) {
                    item {
                        AccessEmptyCard(
                            title = "No delegated administrators yet",
                            detail = "Invitations bind to a UID only after the invited person signs in with their own verified account.",
                        )
                    }
                }
                items(filteredAdmins, key = { it.string("uid") }) { admin ->
                    AdminAccountCard(
                        admin = admin,
                        roleName = roles.firstOrNull { it.string("id") == admin.string("roleId") }?.string("name").orEmpty(),
                        onConfigure = { adminBeingEdited = admin },
                        onStatus = { status ->
                            mutate("Administrator access updated.") {
                                repository.setAdminStatus(admin.string("uid"), status)
                            }
                        },
                    )
                }
                if (nextAdminCursor.isNotBlank()) {
                    item {
                        OutlinedButton(
                            onClick = { load(reset = false) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loading,
                        ) {
                            Text(if (loading) "Loading…" else "Load more administrators")
                        }
                    }
                }
            }

            AccessSection.ROLES -> {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Custom roles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Role changes take effect on the next server-authorized action.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = { roleBeingEdited = null; showRoleDialog = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("New role")
                        }
                    }
                }
                items(roles, key = { it.string("id") }) { role ->
                    AdminRoleCard(
                        role = role,
                        assignedCount = admins.count { it.string("roleId") == role.string("id") },
                        onEdit = { roleBeingEdited = role; showRoleDialog = true },
                        onDuplicate = {
                            val duplicatedName = "${role.string("name")} Copy".take(80)
                            mutate("Role duplicated.") {
                                repository.createRole(
                                    duplicatedName,
                                    role.string("description"),
                                    role.strings("permissions").toSet(),
                                )
                            }
                        },
                        onToggle = {
                            mutate("Role state updated.") {
                                repository.updateRole(
                                    roleId = role.string("id"),
                                    name = role.string("name"),
                                    description = role.string("description"),
                                    permissions = role.strings("permissions").toSet(),
                                    enabled = role.string("status") != "active",
                                )
                            }
                        },
                    )
                }
            }

            AccessSection.APPROVALS -> {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("pending", "approved", "rejected", "auto_approved").forEach { filter ->
                            FilterChip(
                                selected = approvalFilter == filter,
                                onClick = { approvalFilter = filter },
                                label = {
                                    Text(
                                        when (filter) {
                                            "auto_approved" -> "Auto-approved"
                                            else -> filter.replaceFirstChar(Char::uppercase)
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
                if (filteredApprovals.isEmpty()) {
                    item {
                        AccessEmptyCard(
                            title = "Nothing in this queue",
                            detail = "Protected actions remain unexecuted until the server records a valid approval.",
                        )
                    }
                }
                items(filteredApprovals, key = { it.string("id") }) { item ->
                    ApprovalRequestCard(
                        request = item,
                        onReview = { decision ->
                            approvalBeingReviewed = item
                            reviewDecision = decision
                        },
                    )
                }
            }

            AccessSection.SECURITY -> {
                item {
                    SecuritySettingsCard(
                        settings = settings,
                        newAlerts = newAlertCount,
                        onInvites = { enabled ->
                            mutate("Invitation setting saved.") {
                                repository.setSecuritySettings(mapOf("invitationsEnabled" to enabled))
                            }
                        },
                        onDefaultMode = { mode ->
                            mutate("Default approval mode saved.") {
                                repository.setSecuritySettings(mapOf("defaultApprovalMode" to mode))
                            }
                        },
                        onLockdown = { lockdownDialog = true },
                    )
                }
                if (alerts.isEmpty()) {
                    item { AccessEmptyCard("No security alerts", "Unauthorized callable actions are recorded by the trusted service.") }
                }
                items(alerts, key = { it.string("id") }) { alert ->
                    SecurityAlertCard(alert)
                }
            }

            AccessSection.AUDIT -> {
                if (auditRows.isEmpty()) {
                    item { AccessEmptyCard("Audit history is empty", "The server writes append-only records for admin-system operations.") }
                }
                items(auditRows, key = { it.string("id") }) { entry -> AuditEntryCard(entry) }
            }
        }
    }

    if (showInviteDialog) {
        AdminInvitationDialog(
            roles = roles.filter { it.string("status") == "active" },
            onDismiss = { showInviteDialog = false },
            onInvite = { name, email, description, roleId ->
                showInviteDialog = false
                mutate("Invitation created. The recipient must sign in with their verified account to activate it.") {
                    repository.inviteAdmin(email, name, description, roleId)
                }
            },
        )
    }
    if (showRoleDialog) {
        RoleEditorDialog(
            role = roleBeingEdited,
            onDismiss = { roleBeingEdited = null; showRoleDialog = false },
            onSave = { id, name, description, permissions ->
                roleBeingEdited = null
                showRoleDialog = false
                mutate("Custom role saved.") {
                    if (id.isBlank()) repository.createRole(name, description, permissions)
                    else repository.updateRole(id, name, description, permissions, enabled = true)
                }
            },
        )
    }
    adminBeingEdited?.let { admin ->
        AdminConfigurationDialog(
            admin = admin,
            roles = roles.filter { it.string("status") == "active" },
            onDismiss = { adminBeingEdited = null },
            onSave = { roleId, name, description, overrides, policy, expiresAt ->
                adminBeingEdited = null
                mutate("Administrator configuration saved.") {
                    repository.updateAdminAssignment(
                        adminUid = admin.string("uid"),
                        roleId = roleId,
                        displayName = name,
                        description = description,
                        permissionOverrides = overrides,
                        expiresAt = expiresAt,
                    )
                    repository.setApprovalPolicy(admin.string("uid"), policy)
                }
            },
            onStatus = { status ->
                adminBeingEdited = null
                mutate("Administrator access updated.") {
                    repository.setAdminStatus(admin.string("uid"), status)
                }
            },
        )
    }
    approvalBeingReviewed?.let { request ->
        ApprovalDecisionDialog(
            request = request,
            decision = reviewDecision,
            onDismiss = { approvalBeingReviewed = null },
            onSubmit = { reason ->
                approvalBeingReviewed = null
                mutate(
                    when (reviewDecision) {
                        "approve" -> "Approved action executed by Aura."
                        "reject" -> "Approval request rejected."
                        else -> "More information requested."
                    },
                ) {
                    repository.reviewApproval(request.string("id"), reviewDecision, reason)
                }
            },
        )
    }
    if (lockdownDialog) {
        EmergencyLockdownDialog(
            currentlyEnabled = settings["emergencyLockdown"] == true,
            onDismiss = { lockdownDialog = false },
            onConfirm = { enabled, reason ->
                lockdownDialog = false
                mutate(if (enabled) "Emergency lockdown activated." else "Emergency lockdown released.") {
                    repository.setEmergencyLockdown(enabled, reason)
                }
            },
        )
    }
}

@Composable
private fun AccessControlHeader(
    activeAdmins: Int,
    pending: Int,
    alerts: Int,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(AdminPalette.Indigo.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_admin_roles),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Admin Access", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Server-authorized roles, approvals and security controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRefresh, enabled = !loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh admin data")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill("Active admins", activeAdmins.toString(), R.drawable.ic_admin_roles, Modifier.weight(1f))
                MetricPill("Awaiting review", pending.toString(), R.drawable.ic_admin_approval, Modifier.weight(1f))
                MetricPill("Security alerts", alerts.toString(), R.drawable.ic_admin_security, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, icon: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(icon), null, tint = Color.Unspecified, modifier = Modifier.size(23.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun AdminAccountCard(
    admin: Map<*, *>,
    roleName: String,
    onConfigure: () -> Unit,
    onStatus: (String) -> Unit,
) {
    val status = admin.string("status")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(AdminPalette.Indigo.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        admin.string("displayName").take(1).ifBlank { "A" }.uppercase(),
                        color = AdminPalette.Indigo,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(admin.string("displayName").ifBlank { "(No display name)" }, fontWeight = FontWeight.SemiBold)
                    Text(admin.string("email"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(status)
            }
            Text(
                text = "$roleName  ·  ${admin.string("uid")}  ·  Last active ${admin.time("lastActiveAt")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onConfigure, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Configure")
                }
                if (status == "active") {
                    TextButton(onClick = { onStatus("suspended") }) { Text("Suspend") }
                } else if (status == "suspended") {
                    TextButton(onClick = { onStatus("active") }) { Text("Restore") }
                }
                if (status != "revoked") {
                    TextButton(
                        onClick = { onStatus("revoked") },
                        colors = ButtonDefaults.textButtonColors(contentColor = AdminPalette.Crimson),
                    ) { Text("Revoke") }
                }
            }
        }
    }
}

@Composable
private fun PendingInvitationCard(invitation: Map<*, *>, onRevoke: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, AdminPalette.Amber.copy(alpha = 0.4f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.PersonAdd, null, tint = AdminPalette.Amber)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(invitation.string("displayName"), fontWeight = FontWeight.SemiBold)
                Text(
                    "${invitation.string("email")} · pending verification",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Role ${invitation.string("roleId")} · expires ${invitation.time("expiresAt")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRevoke) { Text("Revoke") }
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val color = when (status) {
        "active" -> Color(0xFF16845B)
        "revoked", "expired", "blocked" -> AdminPalette.Crimson
        else -> Color(0xFFB36B00)
    }
    Surface(color = color.copy(alpha = 0.12f), shape = RoundedCornerShape(50)) {
        Text(status.replace('_', ' ').replaceFirstChar(Char::uppercase), color = color, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@Composable
private fun AdminRoleCard(
    role: Map<*, *>,
    assignedCount: Int,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onToggle: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_admin_roles), null, tint = Color.Unspecified, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(role.string("name"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(role.string("description"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(role.string("status"))
            }
            Text(
                "${role.strings("permissions").size} permissions · $assignedCount administrator${if (assignedCount == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text("Edit")
                }
                IconButton(onClick = onDuplicate) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate role") }
                TextButton(onClick = onToggle) {
                    Text(if (role.string("status") == "active") "Disable" else "Enable")
                }
            }
        }
    }
}

@Composable
private fun ApprovalRequestCard(request: Map<*, *>, onReview: (String) -> Unit) {
    val status = request.string("status")
    val target = request["target"] as? Map<*, *> ?: emptyMap<String, Any>()
    val pending = status == "pending" || status == "needs_info"
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (pending) AdminPalette.Amber.copy(alpha = 0.45f) else LocalAuraThemeTokens.current.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_admin_approval),
                    null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(request.string("actionType"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusPill(status)
            }
            Text(
                "${request.string("adminName")} · ${request.string("adminEmail")} · ${request.string("adminRole")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Target: ${target.string("displayName").ifBlank { target.string("uid") }} · ${target.string("email")}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(request.string("reason"), style = MaterialTheme.typography.bodyMedium)
            Text(request.string("potentialImpact"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Before: ${request["previous"].asMap().string("status")}  →  Proposed: ${request["proposed"].asMap().string("status")}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Request ${request.string("id")} · ${request.time("createdAt")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (pending) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onReview("approve") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("Approve")
                    }
                    OutlinedButton(onClick = { onReview("reject") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("Reject")
                    }
                    TextButton(onClick = { onReview("request_info") }) { Text("More info") }
                }
            }
        }
    }
}

@Composable
private fun SecuritySettingsCard(
    settings: Map<*, *>,
    newAlerts: Int,
    onInvites: (Boolean) -> Unit,
    onDefaultMode: (String) -> Unit,
    onLockdown: () -> Unit,
) {
    val lockdown = settings["emergencyLockdown"] == true
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, if (lockdown) AdminPalette.Crimson.copy(alpha = 0.5f) else LocalAuraThemeTokens.current.border),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_admin_security),
                    null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Admin security", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("$newAlerts new security alert${if (newAlerts == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SettingSwitchRow(
                title = "Administrator invitations",
                detail = "Invited emails receive no access until verified sign-in and acceptance.",
                checked = settings["invitationsEnabled"] != false,
                onCheckedChange = onInvites,
            )
            HorizontalDivider()
            Text("Default approval mode for new administrators", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("always" to "Always review", "selective" to "Selective", "trusted" to "Trusted").forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.string("defaultApprovalMode").ifBlank { "always" } == mode,
                        onClick = { onDefaultMode(mode) },
                        label = { Text(label) },
                    )
                }
            }
            Surface(
                color = if (lockdown) AdminPalette.Crimson.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (lockdown) "Emergency lockdown is active" else "Emergency lockdown is off",
                        fontWeight = FontWeight.SemiBold,
                        color = if (lockdown) AdminPalette.Crimson else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        if (lockdown) "Delegated admin writes are blocked; owner access remains available."
                        else "Activating this blocks delegated writes and leaves owner access available.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onLockdown,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (lockdown) MaterialTheme.colorScheme.primary else AdminPalette.Crimson,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (lockdown) "Release lockdown" else "Emergency lockdown")
                    }
                }
            }
            Text(
                "Daily delegated admin cap: ${settings.number("maxDelegatedAdmins", 1000)} · Invitation expiry: ${settings.number("invitationExpiryDays", 7)} days",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, detail: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SecurityAlertCard(alert: Map<*, *>) {
    InformationCard(
        icon = Icons.Rounded.Security,
        title = alert.string("type").replace('_', ' ').replaceFirstChar(Char::uppercase),
        subtitle = "${alert.string("severity").uppercase()} · ${alert.time("createdAt")}",
        body = alert.string("description"),
        accent = AdminPalette.Crimson,
    )
}

@Composable
private fun AuditEntryCard(entry: Map<*, *>) {
    InformationCard(
        icon = Icons.Rounded.History,
        title = entry.string("event").replace('.', ' ').replace('_', ' ').replaceFirstChar(Char::uppercase),
        subtitle = "${entry.string("actorName").ifBlank { entry.string("actorEmail") }} · ${entry.time("createdAt")}",
        body = listOf(
            entry.string("targetType").takeIf(String::isNotBlank)?.let { "Target: $it ${entry.string("targetId")}" },
            entry.string("reason").takeIf(String::isNotBlank),
            entry.string("result").takeIf(String::isNotBlank)?.let { "Result: $it" },
        ).filterNotNull().joinToString(" · "),
        accent = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun InformationCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    body: String,
    accent: Color,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = accent, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AccessEmptyCard(title: String, detail: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(18.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccessErrorCard(error: String, onRetry: () -> Unit) {
    Surface(color = AdminPalette.Crimson.copy(alpha = 0.08f), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(error, modifier = Modifier.weight(1f), color = AdminPalette.Crimson, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun LoadingCard() {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun AdminInvitationDialog(
    roles: List<Map<*, *>>,
    onDismiss: () -> Unit,
    onInvite: (String, String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var roleId by remember { mutableStateOf(roles.firstOrNull()?.string("id").orEmpty()) }
    var roleMenu by remember { mutableStateOf(false) }
    val selectedRole = roles.firstOrNull { it.string("id") == roleId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite administrator") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true)
                OutlinedTextField(email, { email = it }, label = { Text("Verified account email") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Responsibility") }, minLines = 2)
                Box {
                    OutlinedButton(onClick = { roleMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedRole?.string("name") ?: "Select a role")
                    }
                    DropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }) {
                        roles.forEach { role ->
                            DropdownMenuItem(
                                text = { Text(role.string("name")) },
                                onClick = { roleId = role.string("id"); roleMenu = false },
                            )
                        }
                    }
                }
                Text(
                    "This creates an invitation only. Access is activated only after the recipient signs in with this verified email.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && email.isNotBlank() && roleId.isNotBlank(),
                onClick = { onInvite(name.trim(), email.trim(), description.trim(), roleId) },
            ) { Text("Create invitation") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RoleEditorDialog(
    role: Map<*, *>?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Set<String>) -> Unit,
) {
    val roleId = role?.string("id").orEmpty()
    var name by remember(roleId) { mutableStateOf(role?.string("name").orEmpty()) }
    var description by remember(roleId) { mutableStateOf(role?.string("description").orEmpty()) }
    var permissions by remember(roleId) { mutableStateOf(role?.strings("permissions").orEmpty().toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (roleId.isBlank()) "Create custom role" else "Edit role") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Role name") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, minLines = 2)
                Text("${permissions.size} permissions selected", style = MaterialTheme.typography.labelMedium)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 390.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    permissionCatalog.groupBy { it.group }.forEach { (group, entries) ->
                        Text(group, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        entries.forEach { permission ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                    permissions = if (permission.id in permissions) permissions - permission.id else permissions + permission.id
                                }.padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = permission.id in permissions,
                                    onCheckedChange = { checked ->
                                        permissions = if (checked) permissions + permission.id else permissions - permission.id
                                    },
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(permission.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(permission.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onSave(roleId, name.trim(), description.trim(), permissions) },
            ) { Text("Save role") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AdminConfigurationDialog(
    admin: Map<*, *>,
    roles: List<Map<*, *>>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Map<String, Boolean>, Map<String, Any?>, Long?) -> Unit,
    onStatus: (String) -> Unit,
) {
    val adminUid = admin.string("uid")
    var name by remember(adminUid) { mutableStateOf(admin.string("displayName")) }
    var description by remember(adminUid) { mutableStateOf(admin.string("description")) }
    var roleId by remember(adminUid) { mutableStateOf(admin.string("roleId")) }
    var overrides by remember(adminUid) { mutableStateOf(admin.booleanMap("permissionOverrides")) }
    var roleMenu by remember { mutableStateOf(false) }
    var approvalMode by remember(adminUid) {
        mutableStateOf(admin.map("approvalPolicy").string("mode").ifBlank { "always" })
    }
    var allowedActions by remember(adminUid) {
        mutableStateOf(admin.map("approvalPolicy").strings("allowedActions").toSet())
    }
    var dailyLimit by remember(adminUid) {
        mutableStateOf(admin.map("approvalPolicy").number("maxOperationsPerDay", 100).toString())
    }
    var expiresAt by remember(adminUid) {
        mutableStateOf((admin["expiresAt"] as? Number)?.toLong())
    }
    val context = LocalContext.current
    val role = roles.firstOrNull { it.string("id") == roleId }
    val basePermissions = role?.strings("permissions").orEmpty().toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure administrator") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(admin.string("email"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Responsibility") }, minLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Permission expiry", fontWeight = FontWeight.Medium)
                        Text(
                            expiresAt?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "No expiry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showExpiryPicker(context, expiresAt) { expiresAt = it } }) {
                        Text("Choose")
                    }
                    if (expiresAt != null) {
                        TextButton(onClick = { expiresAt = null }) { Text("Clear") }
                    }
                }
                Box {
                    OutlinedButton(onClick = { roleMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(role?.string("name") ?: "Select role")
                    }
                    DropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }) {
                        roles.forEach { candidate ->
                            DropdownMenuItem(
                                text = { Text(candidate.string("name")) },
                                onClick = { roleId = candidate.string("id"); roleMenu = false },
                            )
                        }
                    }
                }
                Text("Individual permission overrides", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Overrides apply on top of the selected role. The server still checks every action.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                permissionCatalog.forEach { permission ->
                    val enabled = overrides[permission.id] ?: (permission.id in basePermissions)
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            val newValue = !enabled
                            overrides = overrides.toMutableMap().apply {
                                if (newValue == (permission.id in basePermissions)) remove(permission.id)
                                else put(permission.id, newValue)
                            }
                        }.padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = enabled,
                            onCheckedChange = { newValue ->
                                overrides = overrides.toMutableMap().apply {
                                    if (newValue == (permission.id in basePermissions)) remove(permission.id)
                                    else put(permission.id, newValue)
                                }
                            },
                        )
                        Text(permission.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(permission.group, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
                Text("Approval policy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("always" to "Always review", "selective" to "Selective", "trusted" to "Trusted").forEach { (mode, label) ->
                        FilterChip(
                            selected = approvalMode == mode,
                            onClick = { approvalMode = mode },
                            label = { Text(label) },
                        )
                    }
                }
                if (approvalMode == "selective") {
                    listOf("users.suspend", "users.reactivate").forEach { action ->
                        val checked = action in allowedActions
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { yes ->
                                    allowedActions = if (yes) allowedActions + action else allowedActions - action
                                },
                            )
                            Text(
                                "${action.substringAfter('.')} without manual approval",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = dailyLimit,
                    onValueChange = { if (it.all(Char::isDigit)) dailyLimit = it },
                    label = { Text("Maximum executed actions per day") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (admin.string("status") == "active") {
                        TextButton(onClick = { onStatus("suspended") }) { Text("Suspend") }
                    } else if (admin.string("status") == "suspended") {
                        TextButton(onClick = { onStatus("active") }) { Text("Restore") }
                    }
                    TextButton(
                        onClick = { onStatus("revoked") },
                        colors = ButtonDefaults.textButtonColors(contentColor = AdminPalette.Crimson),
                    ) { Text("Revoke access") }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && roleId.isNotBlank() && (dailyLimit.toIntOrNull() ?: 0) in 1..10000,
                onClick = {
                    onSave(
                        roleId,
                        name.trim(),
                        description.trim(),
                        overrides,
                        mapOf(
                            "mode" to approvalMode,
                            "allowedActions" to if (approvalMode == "selective") allowedActions.toList() else emptyList<String>(),
                            "maxOperationsPerDay" to (dailyLimit.toIntOrNull() ?: 100),
                        ),
                        expiresAt,
                    )
                },
            ) { Text("Save changes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ApprovalDecisionDialog(
    request: Map<*, *>,
    decision: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var reason by remember(request.string("id"), decision) {
        mutableStateOf(
            when (decision) {
                "approve" -> "Reviewed the exact requested action and target."
                "reject" -> ""
                else -> ""
            },
        )
    }
    val title = when (decision) {
        "approve" -> "Approve and execute?"
        "reject" -> "Reject request?"
        else -> "Request more information"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${request.string("actionType")} · ${request.string("targetId")}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Opening this review does not execute the operation. Approval executes only the stored action and target.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(reason, { reason = it }, label = { Text("Decision reason") }, minLines = 2)
            }
        },
        confirmButton = {
            Button(enabled = reason.trim().isNotEmpty(), onClick = { onSubmit(reason.trim()) }) {
                Text(if (decision == "approve") "Approve & execute" else if (decision == "reject") "Reject" else "Request info")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EmergencyLockdownDialog(
    currentlyEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, String) -> Unit,
) {
    var reason by remember(currentlyEnabled) { mutableStateOf("") }
    val enabling = !currentlyEnabled
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (enabling) "Activate emergency lockdown?" else "Release emergency lockdown?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (enabling) "Delegated administrator writes and approvals will be blocked. Owner access remains available."
                    else "Delegated access will resume under current roles and policies.",
                )
                OutlinedTextField(reason, { reason = it }, label = { Text("Reason") }, minLines = 2)
            }
        },
        confirmButton = {
            Button(
                enabled = reason.trim().length >= 5,
                onClick = { onConfirm(enabling, reason.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (enabling) AdminPalette.Crimson else MaterialTheme.colorScheme.primary,
                ),
            ) { Text(if (enabling) "Activate lockdown" else "Release lockdown") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun AdminInvitationAcceptanceScreen(
    repository: AdminAuthorizationRepository,
    onBack: () -> Unit,
    onAccepted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.PersonAdd, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(14.dp))
            Text("Aura administrator invitation", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "This invitation is bound to the verified email on your currently signed-in account. Accepting it activates only the role selected by the Head Owner.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
            )
            if (error != null) Text(error.orEmpty(), color = AdminPalette.Crimson, modifier = Modifier.padding(bottom = 12.dp))
            Button(
                enabled = !loading,
                onClick = {
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            repository.acceptInvitation()
                            onAccepted()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: "The invitation could not be accepted."
                        } finally {
                            loading = false
                        }
                    }
                },
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Accept invitation")
            }
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
internal fun DelegatedAdminScreen(
    access: AdminAccessSnapshot,
    repository: AdminAuthorizationRepository,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val actions = listOf(
        "users.suspend" to "Suspend",
        "users.reactivate" to "Reactivate",
        "users.ban" to "Ban",
        "users.unban" to "Unban",
        "users.request_deletion" to "Request deletion",
    ).filter { it.first in access.permissions }
    var selectedAction by remember(access.uid) { mutableStateOf(actions.firstOrNull()?.first.orEmpty()) }
    var targetUid by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var idempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, contentDescription = "Back") }
                    Column(Modifier.weight(1f)) {
                        Text("Admin workspace", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(access.roleName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(access.status)
                }
            }
            if (access.emergencyLockdown) {
                item {
                    Surface(color = AdminPalette.Crimson.copy(alpha = 0.12f), shape = RoundedCornerShape(16.dp)) {
                        Text(
                            "Emergency lockdown is active. Delegated write actions are blocked.",
                            color = AdminPalette.Crimson,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            item {
                AccessEmptyCard(
                    title = "Your delegated access",
                    detail = "Only server-confirmed permissions are shown. Private chats, uploaded files and ownership controls are not included.",
                )
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Protected user action", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (actions.isEmpty()) {
                            Text("Your role has no user status actions. Contact the Head Owner for an access change.")
                        } else {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                actions.forEach { (action, label) ->
                                    FilterChip(
                                        selected = selectedAction == action,
                                        onClick = { selectedAction = action },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = targetUid,
                                onValueChange = { targetUid = it },
                                label = { Text("Target user UID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = reason,
                                onValueChange = { reason = it },
                                label = { Text("Reason (at least 10 characters)") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                enabled = !loading && !access.emergencyLockdown &&
                                    selectedAction.isNotBlank() && targetUid.isNotBlank() && reason.trim().length >= 10,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    scope.launch {
                                        loading = true
                                        result = null
                                        try {
                                            val response = repository.requestAction(
                                                selectedAction,
                                                targetUid.trim(),
                                                reason.trim(),
                                                idempotencyKey,
                                            )
                                            result = "Request ${response.string("status")} · ${response.string("requestId")}"
                                            reason = ""
                                            idempotencyKey = UUID.randomUUID().toString()
                                            onFeedback(result.orEmpty())
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            result = e.message ?: "The server denied the action."
                                            onFeedback(result.orEmpty())
                                        } finally {
                                            loading = false
                                        }
                                    }
                                },
                            ) {
                                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Text("Submit protected action")
                            }
                            Text(
                                "The server checks your current role, target, approval policy and lockdown state. Pending requests do not change the account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        result?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            item {
                Text("Assigned permissions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    permissionCatalog.filter { it.id in access.permissions }.forEach { permission ->
                        Text("- ${permission.title}  ·  ${permission.group}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (access.permissions.isEmpty()) {
                        Text("No permissions are currently assigned.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Close admin workspace") }
            }
        }
    }
}

private fun Map<*, *>?.rows(key: String): List<Map<*, *>> =
    ((this?.get(key) as? List<*>) ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }

private fun Map<*, *>?.map(key: String): Map<*, *> =
    this?.get(key) as? Map<*, *> ?: emptyMap<String, Any>()

private fun Any?.asMap(): Map<*, *> = this as? Map<*, *> ?: emptyMap<String, Any>()

private fun Map<*, *>.string(key: String): String = this[key] as? String ?: ""

private fun Map<*, *>.strings(key: String): List<String> =
    (this[key] as? List<*>)?.filterIsInstance<String>().orEmpty()

private fun Map<*, *>.booleanMap(key: String): Map<String, Boolean> =
    (this[key] as? Map<*, *>)
        ?.entries
        ?.mapNotNull { (permission, enabled) ->
            val name = permission as? String
            val value = enabled as? Boolean
            if (name != null && value != null) name to value else null
        }
        ?.toMap()
        .orEmpty()

private fun Map<*, *>.number(key: String, default: Int): Int =
    (this[key] as? Number)?.toInt() ?: default

private fun Map<*, *>?.maybeNumber(key: String, default: Int): Int =
    this?.get(key)?.let { (it as? Number)?.toInt() } ?: default

private fun Map<*, *>.time(key: String): String {
    val timestamp = (this[key] as? Number)?.toLong() ?: return "Time unavailable"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
}

private fun showExpiryPicker(
    context: Context,
    current: Long?,
    onSelected: (Long) -> Unit,
) {
    val calendar = Calendar.getInstance().apply {
        if (current != null) timeInMillis = current
    }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            val selected = Calendar.getInstance().apply {
                set(year, month, day, 23, 59, 59)
                set(Calendar.MILLISECOND, 999)
            }
            onSelected(selected.timeInMillis)
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH),
    ).show()
}
