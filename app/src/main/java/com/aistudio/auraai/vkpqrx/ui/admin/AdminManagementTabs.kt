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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.FeatureId
import Shabaz.aura.ai.data.FeatureLockCodec
import Shabaz.aura.ai.data.FeatureLockEntry
import Shabaz.aura.ai.data.FeatureLockReason
import Shabaz.aura.ai.data.FeatureLockSyncState
import Shabaz.aura.ai.data.FeatureLocks
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.ui.common.tokenResetCountdownText
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Users

@Composable
internal fun UsersTab(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
    onOpenManageUser: (AuraCloudRepository.UserProfile) -> Unit = {},
) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var users by remember { mutableStateOf<List<AuraCloudRepository.UserProfile>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var visibleCount by remember { mutableStateOf(25) }
    var selected by remember { mutableStateOf<AuraCloudRepository.UserProfile?>(null) }
    var deleting by remember { mutableStateOf<AuraCloudRepository.UserProfile?>(null) }
    var freezing by remember { mutableStateOf<AuraCloudRepository.UserProfile?>(null) }
    var freezeReason by remember { mutableStateOf("") }
    var freezeError by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(0L) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                users = cloud.users(500)
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load users" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        cloud.usersFlow(500)
            .catch {
                error = it.message ?: "Live user updates failed"
                loading = false
            }
            .collect { liveUsers ->
                users = liveUsers
                last = System.currentTimeMillis()
                loading = false
                error = null
                selected = selected?.let { current -> liveUsers.firstOrNull { it.uid == current.uid } ?: current }
            }
    }

    val filterOptions = listOf("All", "Active", "AI Restricted", "Blocked", "Admin")
    val filtered = users.filter { u ->
        val matchesQuery = query.isBlank() ||
            (u.displayName ?: "").contains(query, true) ||
            (u.email ?: "").contains(query, true) ||
            u.uid.contains(query, true)
        val matchesFilter = when (filter) {
            "Active" -> u.status == "active" && u.aiEnabled
            "AI Restricted" -> u.status == "ai_restricted" || (!u.aiEnabled && u.status != "blocked" && u.status != "frozen")
            "Blocked" -> u.status == "frozen" || u.status == "blocked"
            "Admin" -> u.role.equals("admin", ignoreCase = true)
            else -> true
        }
        matchesQuery && matchesFilter
    }
    val pagedUsers = filtered.take(visibleCount)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                label = { Text("Search name, email, or UID") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filterOptions.forEach { option ->
                    val active = option == filter
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { filter = option },
                        shape = RoundedCornerShape(50),
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else LocalAuraThemeTokens.current.border,
                        ),
                    ) {
                        Text(
                            text = option,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        item {
            Text(
                text = "Showing ${filtered.size} of ${users.size} user${if (users.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loading && users.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        }
        if (filtered.isEmpty() && !loading) {
            item {
                AdminEmptyState(
                    icon = Icons.Rounded.Groups,
                    title = "No matching users",
                    subtitle = "Try adjusting your search or filter selection.",
                )
            }
        }
        items(pagedUsers, key = { it.uid }) { u ->
            val blocked = u.status == "blocked" || u.status == "frozen"
            val aiRestricted = u.status == "ai_restricted" || !u.aiEnabled
            val initials = (u.displayName?.takeIf { it.isNotBlank() } ?: u.email ?: "U")
                .trim().take(1).uppercase()
            val avatarColor = if (blocked) AdminPalette.Crimson else if (aiRestricted) AdminPalette.Amber else AdminPalette.Indigo
            val wallet = u.wallet
            val paidColor = if (LocalAuraThemeTokens.current.isDark) Color(0xFF34D399) else Color(0xFF047857)
            val bonusColor = if (LocalAuraThemeTokens.current.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (blocked) AdminPalette.Crimson.copy(alpha = 0.35f) else LocalAuraThemeTokens.current.border,
                ),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(avatarColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = avatarColor,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = u.displayName?.ifBlank { "(No name)" } ?: "(No name)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = u.email ?: u.uid.take(16),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "UID ${u.uid.take(10)}… · Joined ${fmtDate(u.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AdminStatusPill(
                                text = if (blocked) "BLOCKED" else if (aiRestricted) "AI OFF" else "ACTIVE",
                                color = if (blocked) AdminPalette.Crimson else if (aiRestricted) AdminPalette.Amber else AdminPalette.Emerald,
                            )
                            AdminStatusPill(
                                text = if (u.role.equals("admin", true)) "ADMIN" else "USER",
                                color = if (u.role.equals("admin", true)) AdminPalette.Indigo else AdminPalette.Cyan,
                            )
                        }
                    }

                    // Four-bucket wallet summary
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MiniStat("Free", formatCompact(wallet.freeRemaining))
                        MiniStat("Referral", formatCompact(wallet.referralBalance))
                        MiniStat("Bonus", formatCompact(wallet.effectiveBonus()))
                        MiniStat("Paid", formatCompact(wallet.paidBalance))
                        MiniStat("Total", formatCompact(wallet.totalAvailable()))
                    }

                    // Daily Free Usage Progress Bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { wallet.freeFractionRemaining },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = if (wallet.paidBalance > 0L) paidColor else MaterialTheme.colorScheme.primary,
                            trackColor = if (wallet.effectiveBonus() > 0L) bonusColor.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${formatCompact(wallet.freeRemaining)} / ${formatCompact(wallet.freeAllowance)} daily free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${formatCompact(u.totalRequests)} reqs",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = tokenResetCountdownText(wallet.nextResetAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { onOpenManageUser(u) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("manage_user_button_${u.uid}"),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Manage User", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                if (!blocked) {
                                    freezeReason = ""
                                    freezeError = null
                                    freezing = u
                                } else {
                                    scope.launch {
                                        runCatching {
                                            cloud.updateUser(u.uid, mapOf("status" to "active", "freezeReason" to ""), ADMIN_EMAIL, "unfreezeUser")
                                        }.onFailure { error = it.message ?: "Could not unblock account." }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(0.85f).height(48.dp),
                        ) {
                            Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (!blocked) "Block" else "Unblock", maxLines = 1)
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        cloud.updateUser(
                                            u.uid,
                                            mapOf(
                                                "aiEnabled" to !u.aiEnabled,
                                                "status" to if (blocked) u.status else if (u.aiEnabled) "ai_restricted" else "active",
                                                "aiNotice" to if (u.aiEnabled) {
                                                    u.aiNotice.ifBlank { "AI access was paused by an admin. Please contact support." }
                                                } else {
                                                    u.aiNotice
                                                },
                                            ),
                                            ADMIN_EMAIL,
                                            "setAiAccess",
                                            "AI access toggled",
                                        )
                                    }.onFailure { error = it.message ?: "Could not update AI access." }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (u.aiEnabled) Icons.Rounded.AutoAwesome else Icons.Rounded.Block,
                                contentDescription = if (u.aiEnabled) "Restrict AI" else "Enable AI",
                                tint = if (u.aiEnabled) AdminPalette.Emerald else AdminPalette.Amber,
                            )
                        }
                        IconButton(onClick = { deleting = u }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete user data", tint = AdminPalette.Crimson)
                        }
                    }
                }
            }
        }
        if (filtered.size > visibleCount) {
            item {
                OutlinedButton(
                    onClick = { visibleCount += 25 },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("Load more (${filtered.size - visibleCount} remaining)")
                }
            }
        }
    }

    selected?.let { u ->
        UserDetailDialog(
            user = u,
            onDismiss = { selected = null },
            onAction = { selected = null },
            cloud = cloud,
            scope = scope,
        )
    }

    deleting?.let { u ->
        Shabaz.aura.ai.ui.common.AuraDialog(
            title = "Delete account data?",
            message = "Removes ${u.email ?: u.uid}'s profile and recent usage records.",
            variant = Shabaz.aura.ai.ui.common.AuraPopupVariant.CONFIRMATION,
            accentOverride = Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette.current.error,
            onDismissRequest = { deleting = null },
        ) {
            Shabaz.aura.ai.ui.common.AuraDangerButton(
                text = "Delete",
                onClick = {
                    scope.launch {
                        runCatching { cloud.deleteUserData(u.uid, ADMIN_EMAIL, "admin confirmed deletion") }
                            .onFailure { error = it.message ?: "Could not delete account data." }
                        deleting = null
                    }
                },
            )
            Shabaz.aura.ai.ui.common.AuraSecondaryButton(
                text = "Cancel",
                onClick = { deleting = null },
            )
        }
    }

    freezing?.let { u ->
        Shabaz.aura.ai.ui.common.AuraDialog(
            title = "Freeze ${u.displayName ?: u.email ?: "user"}",
            variant = Shabaz.aura.ai.ui.common.AuraPopupVariant.WARNING,
            accentOverride = Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette.current.error,
            centered = false,
            showCloseButton = true,
            onDismissRequest = { freezing = null },
            content = {
                OutlinedTextField(
                    value = freezeReason,
                    onValueChange = { freezeReason = it },
                    label = { Text("Reason shown to user") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                freezeError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            actions = {
                Shabaz.aura.ai.ui.common.AuraDangerButton(
                    text = "Freeze account",
                    onClick = {
                        scope.launch {
                            runCatching {
                                cloud.updateUser(
                                    u.uid,
                                    mapOf("status" to "frozen", "freezeReason" to freezeReason.trim()),
                                    ADMIN_EMAIL,
                                    "freezeUser",
                                    freezeReason.trim(),
                                )
                            }.onSuccess { freezing = null }
                                .onFailure { freezeError = it.message ?: "Could not freeze account." }
                        }
                    },
                )
                Shabaz.aura.ai.ui.common.AuraSecondaryButton(
                    text = "Cancel",
                    onClick = { freezing = null },
                )
            },
        )
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UserDetailDialog(
    user: AuraCloudRepository.UserProfile,
    onDismiss: () -> Unit,
    onAction: () -> Unit,
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
) {
    var usage by remember { mutableStateOf<List<AuraCloudRepository.UsageEvent>>(emptyList()) }
    var limit by remember(user.uid) { mutableStateOf(user.dailyLimitTokens?.toString() ?: "") }
    var extraTokens by remember(user.uid) { mutableStateOf(user.extraDailyTokens.toString()) }
    var aiNotice by remember(user.uid) { mutableStateOf(user.aiNotice) }
    var adminMessage by remember(user.uid) { mutableStateOf("") }
    var saveError by remember { mutableStateOf<String?>(null) }
    var period by remember { mutableStateOf(AuraCloudRepository.UsagePeriod(0L, 0L)) }
    var usageError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(user.uid) {
        runCatching {
            usage = cloud.usageForUser(user.uid, 200)
            period = cloud.usagePeriod(user.uid)
        }.onFailure { usageError = it.message ?: "Could not load usage" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(user.displayName ?: "(No name)", fontWeight = FontWeight.Bold)
                Text(user.email ?: user.uid, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("UID: ${user.uid}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Today: ${formatCompact(period.todayTokens)} tokens · Month: ${formatCompact(period.monthTokens)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Created ${fmtDate(user.createdAt)} · Last seen ${fmtDate(user.lastLoginAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (user.freezeReason.isNotBlank()) {
                    Text("Freeze reason: ${user.freezeReason}", color = AdminPalette.Crimson, style = MaterialTheme.typography.bodySmall)
                }
                usageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(value = limit, onValueChange = { limit = it }, label = { Text("Daily token limit") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = extraTokens, onValueChange = { extraTokens = it }, label = { Text("Extra daily tokens") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = aiNotice, onValueChange = { aiNotice = it }, label = { Text("AI paused message") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                val parsedLimit = limit.toLongOrNull()
                                val parsedExtra = extraTokens.toLongOrNull()
                                if ((limit.isNotBlank() && (parsedLimit == null || parsedLimit < 0)) ||
                                    parsedExtra == null || parsedExtra < 0
                                ) {
                                    saveError = "Token limits must be non-negative whole numbers."
                                    return@launch
                                }
                                runCatching {
                                    cloud.updateUser(
                                        user.uid,
                                        mapOf(
                                            "dailyLimitTokens" to if (limit.isBlank()) null else parsedLimit!!,
                                            "extraDailyTokens" to parsedExtra,
                                            "aiNotice" to aiNotice.trim(),
                                        ),
                                        ADMIN_EMAIL,
                                        "setUserTokenLimits",
                                        "daily limit and extra tokens updated",
                                    )
                                }.onSuccess { onAction() }
                                    .onFailure { saveError = it.message ?: "Could not save user limits." }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("Save") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    cloud.updateUser(user.uid, mapOf("dailyLimitTokens" to null), ADMIN_EMAIL, "clearDailyLimit", "limit cleared")
                                }.onSuccess { onAction() }
                                    .onFailure { saveError = it.message ?: "Could not clear limit." }
                            }
                        },
                        modifier = Modifier.height(48.dp),
                    ) { Text("Clear Limit") }
                }
                OutlinedTextField(
                    value = adminMessage,
                    onValueChange = { adminMessage = it },
                    label = { Text("Send live popup notice to user") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = adminMessage.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                cloud.updateUser(
                                    user.uid,
                                    mapOf(
                                        "adminNotice" to adminMessage.trim(),
                                        "adminNoticeAt" to System.currentTimeMillis(),
                                    ),
                                    ADMIN_EMAIL,
                                    "sendUserNotice",
                                    adminMessage.trim(),
                                )
                            }.onSuccess { onAction() }
                                .onFailure { saveError = it.message ?: "Could not send notice." }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Send Realtime Notice")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------------------------------------------------------------- Routing

@Composable
internal fun RoutingTab(cloud: AuraCloudRepository, scope: CoroutineScope) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var config by remember { mutableStateOf(AuraCloudRepository.RouterConfig()) }
    var failures by remember { mutableStateOf<List<AuraCloudRepository.UsageEvent>>(emptyList()) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(0L) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                config = cloud.routerConfig()
                failures = cloud.recentFailures(100)
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load routing" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        combine(cloud.routerConfigFlow(), cloud.recentFailuresFlow(100)) { liveConfig, liveFailures ->
            liveConfig to liveFailures
        }.catch {
            error = it.message ?: "Live routing updates failed"
            loading = false
        }.collect { (liveConfig, liveFailures) ->
            config = liveConfig
            failures = liveFailures
            last = System.currentTimeMillis()
            loading = false
            error = null
        }
    }

    fun toggle(key: String, value: Boolean) {
        busyKey = key
        scope.launch {
            runCatching { cloud.saveRouterConfig(mapOf(key to value), ADMIN_EMAIL) }
                .onFailure { error = it.message ?: "Could not save routing setting." }
            busyKey = null
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        item { AdminSectionHeader("Routing Policy", "Live rules applied to incoming AI requests") }
        item {
            AdminToggleCard("Automatic Fallback", "Reroute requests immediately on provider failure.", Icons.Rounded.Route, AdminPalette.Cyan, config.autoFallback, busy = busyKey == "autoFallback") { toggle("autoFallback", it) }
        }
        item {
            AdminToggleCard("Intelligent Model Rotation", "Spread traffic across healthy models.", Icons.Rounded.Hub, AdminPalette.Violet, config.autoRotation, busy = busyKey == "autoRotation") { toggle("autoRotation", it) }
        }
        item {
            AdminToggleCard("Rate-Limit Management", "Backoff and switch models on HTTP 429.", Icons.Rounded.Speed, AdminPalette.Emerald, config.rateLimitManagement, busy = busyKey == "rateLimitManagement") { toggle("rateLimitManagement", it) }
        }
        item {
            AdminToggleCard("Health Monitoring", "Track provider uptime and latency anomalies.", Icons.Rounded.HealthAndSafety, AdminPalette.Indigo, config.providerHealthMonitoring, busy = busyKey == "providerHealthMonitoring") { toggle("providerHealthMonitoring", it) }
        }
        item { AdminSectionHeader("Recent Failures", "${failures.size} logged errors") }
        if (failures.isEmpty() && !loading) {
            item { AdminEmptyState(Icons.Rounded.CheckCircle, "Zero recent failures", "Upstream AI providers are responding cleanly.") }
        }
        items(failures, key = { it.id }) { f ->
            val http = f.httpStatus ?: 0
            val badgeColor = when {
                http == 429 -> AdminPalette.Amber
                http >= 500 -> AdminPalette.Crimson
                else -> AdminPalette.Indigo
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = badgeColor)
                    Column(Modifier.weight(1f)) {
                        Text("${f.provider} · ${f.model}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.errorType ?: "error"} · ${fmtDate(f.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!f.email.isNullOrBlank()) Text(f.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (http > 0) AdminStatusPill("HTTP $http", badgeColor)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
internal fun SettingsTab(cloud: AuraCloudRepository, scope: CoroutineScope) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedMsg by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(AuraCloudRepository.PlatformSettings()) }
    var maintenance by remember { mutableStateOf(false) }
    var registration by remember { mutableStateOf(true) }
    var ai by remember { mutableStateOf(true) }
    var dailyTokenLimit by remember { mutableStateOf("") }
    var freeLimitMessage by remember { mutableStateOf("") }
    var welcome by remember { mutableStateOf("") }
    var annTitle by remember { mutableStateOf("") }
    var annBody by remember { mutableStateOf("") }
    var annLevel by remember { mutableStateOf("info") }
    var saving by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(0L) }

    fun applySettings(s: AuraCloudRepository.PlatformSettings) {
        settings = s
        maintenance = s.maintenanceMode
        registration = s.registrationEnabled
        ai = s.aiEnabled
        dailyTokenLimit = s.dailyTokenLimit?.toString() ?: ""
        freeLimitMessage = s.freeLimitMessage
        welcome = s.welcomeMessage
        annTitle = s.announcementTitle
        annBody = s.announcementBody
        annLevel = s.announcementLevel
    }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                applySettings(cloud.platformSettings())
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load settings" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        cloud.platformSettingsFlow()
            .catch {
                error = it.message ?: "Live settings updates failed"
                loading = false
            }
            .collect { liveSettings ->
                applySettings(liveSettings)
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        savedMsg?.let {
            item { AdminStatusPill(it, AdminPalette.Emerald) }
        }
        item { AdminSectionHeader("Core Access") }
        item {
            AdminToggleCard("Maintenance Mode", "Block AI traffic with a live maintenance message.", Icons.Rounded.Build, AdminPalette.Amber, maintenance, enabled = !saving) {
                maintenance = it
            }
        }
        item {
            AdminToggleCard("New User Registration", "Allow new sign-ups.", Icons.Rounded.PersonAdd, AdminPalette.Indigo, registration, enabled = !saving) {
                registration = it
            }
        }
        item {
            AdminToggleCard("AI Service Available", "Master AI completion switch.", Icons.Rounded.AutoAwesome, AdminPalette.Emerald, ai, enabled = !saving) {
                ai = it
            }
        }

        item { AdminSectionHeader("Token Limits & Messaging") }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = dailyTokenLimit, onValueChange = { dailyTokenLimit = it }, label = { Text("Default daily free-token limit (blank = unlimited)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = freeLimitMessage, onValueChange = { freeLimitMessage = it }, label = { Text("Limit / AI pause message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = welcome, onValueChange = { welcome = it }, label = { Text("Welcome popup message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        item { AdminSectionHeader("Global Announcement Banner") }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeveritySelectorRow(selected = annLevel, onSelect = { annLevel = it })
                    OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Banner headline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = annBody, onValueChange = { annBody = it }, label = { Text("Banner body") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        item {
            Button(
                enabled = !saving,
                onClick = {
                    val parsedLimit = dailyTokenLimit.toLongOrNull()
                    if (dailyTokenLimit.isNotBlank() && (parsedLimit == null || parsedLimit < 0)) {
                        error = "Daily free-token limit must be a non-negative number."
                        return@Button
                    }
                    saving = true
                    savedMsg = null
                    scope.launch {
                        runCatching {
                            cloud.savePlatformSettings(
                                mapOf(
                                    "maintenanceMode" to maintenance,
                                    "registrationEnabled" to registration,
                                    "aiEnabled" to ai,
                                    "dailyTokenLimit" to if (dailyTokenLimit.isBlank()) null else parsedLimit!!,
                                    "freeLimitMessage" to freeLimitMessage,
                                    "welcomeMessage" to welcome,
                                    "announcementTitle" to annTitle,
                                    "announcementBody" to annBody,
                                    "announcementLevel" to annLevel,
                                ),
                                ADMIN_EMAIL,
                            )
                        }.onSuccess {
                            savedMsg = "Settings saved & synced live."
                            error = null
                        }.onFailure { error = it.message ?: "Could not save settings." }
                        saving = false
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save & Push Live", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Audit

@Composable
internal fun AuditTab(cloud: AuraCloudRepository, scope: CoroutineScope) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<AuraCloudRepository.AuditEntry>>(emptyList()) }
    var filter by remember { mutableStateOf("All") }
    var last by remember { mutableStateOf(0L) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                entries = cloud.auditLog(200)
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load audit log" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        cloud.auditLogFlow(200)
            .catch {
                error = it.message ?: "Live audit updates failed"
                loading = false
            }
            .collect { liveEntries ->
                entries = liveEntries
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    val filtered = entries.filter { e ->
        when (filter) {
            "Users" -> e.action.contains("User", true) || e.action.contains("AiAccess", true) || e.action.contains("Notice", true)
            "Broadcasts" -> e.action.contains("Announcement", true)
            "Config" -> e.action.contains("Settings", true) || e.action.contains("Router", true)
            else -> true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Users", "Broadcasts", "Config").forEach { opt ->
                    val active = opt == filter
                    Surface(
                        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable { filter = opt },
                        shape = RoundedCornerShape(50),
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = opt,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty() && !loading) {
            item { AdminEmptyState(Icons.Rounded.History, "No audit entries", "Every admin action will appear here in real time.") }
        }
        items(filtered, key = { it.id }) { e ->
            val iconAndColor = when {
                e.action.contains("Announcement", true) -> Icons.Rounded.Campaign to AdminPalette.Violet
                e.action.contains("delete", true) || e.action.contains("freeze", true) -> Icons.Rounded.Block to AdminPalette.Crimson
                e.action.contains("Settings", true) || e.action.contains("Router", true) -> Icons.Rounded.Settings to AdminPalette.Cyan
                else -> Icons.Rounded.History to AdminPalette.Indigo
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(iconAndColor.second.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(iconAndColor.first, contentDescription = null, tint = iconAndColor.second, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(e.action, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            AdminStatusPill(if (e.success) "OK" else "FAILED", if (e.success) AdminPalette.Emerald else AdminPalette.Crimson)
                        }
                        Text("${e.target} · ${fmtDate(e.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Features Locked

@Composable
internal fun FeaturesLockedTab(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
) {
    var query by remember { mutableStateOf("") }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var writeError by remember { mutableStateOf<String?>(null) }
    var editingFeature by remember { mutableStateOf<FeatureId?>(null) }

    val entries by FeatureLocks.entries.collectAsStateWithLifecycle()
    val syncState by FeatureLocks.syncState.collectAsStateWithLifecycle()
    val lastSyncedAt by FeatureLocks.lastSyncedAt.collectAsStateWithLifecycle()
    val syncError by FeatureLocks.lastError.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        FeatureLocks.start()
    }

    val filtered = remember(query) {
        FeatureId.all.filter { f ->
            query.isBlank() || f.title.contains(query, true) || f.key.contains(query, true)
        }
    }
    val lockedCount = remember(entries) {
        FeatureId.all.count { entries[it.key]?.locked == true }
    }
    val isConnecting = syncState == FeatureLockSyncState.CONNECTING || syncState == FeatureLockSyncState.IDLE
    val combinedError = writeError ?: syncError

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            AdminSyncBar(isConnecting, combinedError, lastSyncedAt) {
                writeError = null
                FeatureLocks.reconnect()
            }
        }
        statusMessage?.let { msg ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = AdminPalette.Emerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AdminPalette.Emerald.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AdminPalette.Emerald, modifier = Modifier.size(18.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        IconButton(onClick = { statusMessage = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "$lockedCount Locked · ${FeatureId.all.size - lockedCount} Open",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Applies globally to all users, including admins.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AdminStatusPill(
                            text = when (syncState) {
                                FeatureLockSyncState.LIVE -> "RTDB LIVE"
                                FeatureLockSyncState.FALLBACK -> "FALLBACK"
                                FeatureLockSyncState.ERROR -> "ERROR"
                                else -> "SYNCING"
                            },
                            color = when (syncState) {
                                FeatureLockSyncState.LIVE -> AdminPalette.Emerald
                                FeatureLockSyncState.FALLBACK -> AdminPalette.Amber
                                FeatureLockSyncState.ERROR -> AdminPalette.Crimson
                                else -> AdminPalette.Cyan
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${FeatureId.all.size} registered features · Confirmed writes only",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            enabled = !bulkBusy && busyKey == null && lockedCount > 0,
                            onClick = {
                                bulkBusy = true
                                writeError = null
                                statusMessage = null
                                scope.launch {
                                    val targets = FeatureId.all.filter { entries[it.key]?.locked == true }
                                    var failures = 0
                                    var lastErr: String? = null
                                    for (feature in targets) {
                                        val result = FeatureLocks.setLock(
                                            feature = feature,
                                            locked = false,
                                            adminEmail = ADMIN_EMAIL,
                                            cloud = cloud,
                                        )
                                        if (result.isFailure) {
                                            failures++
                                            lastErr = result.exceptionOrNull()?.message
                                        }
                                    }
                                    if (failures > 0) {
                                        writeError = lastErr ?: "Could not unlock $failures feature(s)."
                                    } else {
                                        statusMessage = "Unlocked all ${targets.size} feature(s) across Firebase."
                                    }
                                    bulkBusy = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("admin_unlock_all_button"),
                        ) {
                            if (bulkBusy) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Unlock All")
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                label = { Text("Filter features") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("admin_filter_features_input"),
            )
        }
        items(filtered, key = { it.key }) { f ->
            val entry = entries[f.key]
            val locked = entry?.locked == true
            val accent = if (locked) AdminPalette.Crimson else AdminPalette.Emerald
            val rowBusy = busyKey == f.key
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("admin_feature_card_${f.key}"),
                shape = RoundedCornerShape(16.dp),
                color = if (locked) AdminPalette.Crimson.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (locked) AdminPalette.Crimson.copy(alpha = 0.35f) else LocalAuraThemeTokens.current.border,
                ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (locked) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_lock_keyhole),
                                    contentDescription = "Locked",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = "Open",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(f.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (locked) "Locked · ${entry?.reason?.label ?: FeatureLockReason.UNAVAILABLE.label}" else "Accessible to all users",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (locked) AdminPalette.Crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (rowBusy) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                        }
                        if (locked) {
                            IconButton(
                                enabled = !bulkBusy && !rowBusy,
                                onClick = { editingFeature = f },
                                modifier = Modifier.testTag("admin_edit_lock_${f.key}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit lock reason",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Switch(
                            checked = locked,
                            enabled = !bulkBusy && !rowBusy,
                            onCheckedChange = { shouldLock ->
                                if (shouldLock) {
                                    // Prompt admin to pick reason / optional custom message before writing.
                                    editingFeature = f
                                } else {
                                    busyKey = f.key
                                    writeError = null
                                    statusMessage = null
                                    scope.launch {
                                        FeatureLocks.setLock(
                                            feature = f,
                                            locked = false,
                                            adminEmail = ADMIN_EMAIL,
                                            cloud = cloud,
                                        ).onSuccess {
                                            statusMessage = "${f.title} unlocked and confirmed in Firebase."
                                        }.onFailure { err ->
                                            writeError = err.message ?: "Could not unlock ${f.title}."
                                        }
                                        busyKey = null
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = AdminPalette.Crimson, checkedThumbColor = auraContrastOn(AdminPalette.Crimson)),
                            modifier = Modifier.testTag("admin_lock_switch_${f.key}"),
                        )
                    }
                    if (locked) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry?.resolvedMessage() ?: FeatureLockReason.UNAVAILABLE.defaultMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!entry?.updatedBy.isNullOrBlank()) {
                                    Text(
                                        text = "Updated by ${entry?.updatedBy}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingFeature?.let { target ->
        val existing = entries[target.key]
        val isSaving = busyKey == target.key
        FeatureLockConfigDialog(
            feature = target,
            initialReason = if (existing?.locked == true) existing.reason else FeatureLockReason.MAINTENANCE,
            initialMessage = if (existing?.locked == true) existing.message else "",
            saving = isSaving,
            onDismiss = { if (!isSaving) editingFeature = null },
            onConfirm = { reason, customMessage ->
                busyKey = target.key
                writeError = null
                statusMessage = null
                scope.launch {
                    FeatureLocks.setLock(
                        feature = target,
                        locked = true,
                        adminEmail = ADMIN_EMAIL,
                        reason = reason,
                        customMessage = customMessage,
                        cloud = cloud,
                    ).onSuccess {
                        editingFeature = null
                        statusMessage = "${target.title} locked (${reason.label}) and confirmed in Firebase."
                    }.onFailure { err ->
                        writeError = err.message ?: "Could not lock ${target.title}."
                    }
                    busyKey = null
                }
            },
        )
    }
}

@Composable
private fun FeatureLockConfigDialog(
    feature: FeatureId,
    initialReason: FeatureLockReason,
    initialMessage: String,
    saving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (FeatureLockReason, String) -> Unit,
) {
    var selectedReason by remember(feature) { mutableStateOf(initialReason) }
    var customMessage by remember(feature) { mutableStateOf(initialMessage) }

    val popupPalette = Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette.current
    Shabaz.aura.ai.ui.common.AuraDialog(
        title = "Lock ${feature.title}",
        message = "This immediately blocks ${feature.title} for every user, including admins, until unlocked.",
        variant = Shabaz.aura.ai.ui.common.AuraPopupVariant.FEATURE_UNAVAILABLE,
        iconRes = R.drawable.ic_lock_keyhole,
        accentOverride = popupPalette.error,
        centered = false,
        showCloseButton = !saving,
        dismissOnBackPress = !saving,
        dismissOnClickOutside = !saving,
        onDismissRequest = { if (!saving) onDismiss() },
        content = {
            Text(
                text = "Lock Reason",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = popupPalette.textPrimary,
            )
            FeatureLockReason.entries.forEach { reason ->
                val selected = selectedReason == reason
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !saving) { selectedReason = reason }
                        .testTag("lock_reason_${reason.key}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) popupPalette.error.copy(alpha = if (popupPalette.isDark) 0.16f else 0.10f) else popupPalette.secondarySurface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) popupPalette.error.copy(alpha = 0.55f) else popupPalette.border,
                    ),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = reason.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) popupPalette.error else popupPalette.textPrimary,
                        )
                        Text(
                            text = reason.defaultMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = popupPalette.textSecondary,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = customMessage,
                onValueChange = { customMessage = it.take(FeatureLockCodec.MAX_CUSTOM_MESSAGE_LENGTH) },
                enabled = !saving,
                label = { Text("Custom message (optional)") },
                placeholder = { Text(selectedReason.defaultMessage) },
                supportingText = { Text("${customMessage.length}/${FeatureLockCodec.MAX_CUSTOM_MESSAGE_LENGTH}") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("lock_custom_message_input"),
            )
        },
        actions = {
            Shabaz.aura.ai.ui.common.AuraDangerButton(
                text = "Confirm Lock",
                enabled = !saving,
                loading = saving,
                onClick = { onConfirm(selectedReason, customMessage) },
                modifier = Modifier.testTag("lock_confirm_button"),
            )
            Shabaz.aura.ai.ui.common.AuraSecondaryButton(
                text = "Cancel",
                enabled = !saving,
                onClick = onDismiss,
            )
        },
    )
}
