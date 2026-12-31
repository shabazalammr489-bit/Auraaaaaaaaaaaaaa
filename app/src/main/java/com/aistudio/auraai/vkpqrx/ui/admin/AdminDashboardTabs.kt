package Shabaz.aura.ai.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.data.FeatureId
import Shabaz.aura.ai.data.FeatureLocks
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Overview

@Composable
internal fun OverviewTab(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
    isLive: Boolean,
    onNavigateTab: (Int) -> Unit,
    onOpenBroadcast: () -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var users by remember { mutableStateOf<List<AuraCloudRepository.UserProfile>>(emptyList()) }
    var usage by remember { mutableStateOf<List<AuraCloudRepository.UsageEvent>>(emptyList()) }
    var settings by remember { mutableStateOf(AuraCloudRepository.PlatformSettings()) }
    var last by remember { mutableStateOf(0L) }
    var togglingKey by remember { mutableStateOf<String?>(null) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                users = cloud.users(500)
                usage = cloud.usageSince(System.currentTimeMillis() - 30L * 86400000L, 5000)
                settings = cloud.platformSettings()
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load overview" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        combine(
            cloud.usersFlow(500),
            cloud.usageSinceFlow(System.currentTimeMillis() - 30L * 86400000L, 5000),
            cloud.platformSettingsFlow(),
        ) { liveUsers, liveUsage, liveSettings -> Triple(liveUsers, liveUsage, liveSettings) }
            .catch {
                error = it.message ?: "Live overview updates failed"
                loading = false
            }
            .collect { (liveUsers, liveUsage, liveSettings) ->
                users = liveUsers
                usage = liveUsage
                settings = liveSettings
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    fun quickToggle(key: String, value: Boolean) {
        togglingKey = key
        scope.launch {
            runCatching {
                cloud.savePlatformSettings(mapOf(key to value), ADMIN_EMAIL)
            }.onFailure { error = it.message ?: "Could not update $key" }
            togglingKey = null
        }
    }

    val totalUsers = users.size
    val activeUsers = users.count { it.status == "active" && it.aiEnabled }
    val newToday = users.count { it.createdAt >= dayStart(0) }
    val requests = usage.size
    val failed = usage.count { it.status != "success" }
    val successRate = if (requests > 0) ((requests - failed) * 100f / requests) else 100f
    val tokens = usage.sumOf { it.totalTokens }
    val rateLimits = usage.count { it.errorType?.contains("rate", ignoreCase = true) == true }
    val locks by FeatureLocks.state.collectAsStateWithLifecycle()
    val lockedCount = locks.values.count { it }

    val statusColor = when {
        settings.maintenanceMode -> AdminPalette.Amber
        !settings.aiEnabled -> AdminPalette.Crimson
        else -> AdminPalette.Emerald
    }
    val statusHeadline = when {
        settings.maintenanceMode -> "Maintenance Mode Active"
        !settings.aiEnabled -> "Global AI Service Paused"
        else -> "All Systems Operational"
    }
    val statusSub = when {
        settings.maintenanceMode -> "Users see the maintenance notice in real time."
        !settings.aiEnabled -> "AI requests are currently paused across all accounts."
        else -> if (isLive) "Realtime DB connected · Changes push instantly" else "Syncing live Firebase streams"
    }

    // Build 7-day request histogram
    val last7Days = (-6..0).map { offset ->
        val start = dayStart(offset)
        val key = dayOf(start)
        shortDayLabel(start) to usage.count { dayOf(it.createdAt) == key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }

        // Executive Hero Status Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                tonalElevation = 2.dp,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    statusColor.copy(alpha = 0.18f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.04f),
                                ),
                            ),
                        )
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(statusColor.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = when {
                                        settings.maintenanceMode -> Icons.Rounded.Build
                                        !settings.aiEnabled -> Icons.Rounded.CloudOff
                                        else -> Icons.Rounded.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = statusHeadline,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = statusSub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            QuickActionChip(
                                label = "Broadcast",
                                icon = Icons.Rounded.Campaign,
                                accent = MaterialTheme.colorScheme.primary,
                                active = false,
                                busy = false,
                                onClick = onOpenBroadcast,
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionChip(
                                label = if (settings.maintenanceMode) "End Maint." else "Maint.",
                                icon = Icons.Rounded.Build,
                                accent = AdminPalette.Amber,
                                active = settings.maintenanceMode,
                                busy = togglingKey == "maintenanceMode",
                                onClick = { quickToggle("maintenanceMode", !settings.maintenanceMode) },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionChip(
                                label = if (settings.aiEnabled) "AI ON" else "AI OFF",
                                icon = Icons.Rounded.AutoAwesome,
                                accent = if (settings.aiEnabled) AdminPalette.Emerald else AdminPalette.Crimson,
                                active = !settings.aiEnabled,
                                busy = togglingKey == "aiEnabled",
                                onClick = { quickToggle("aiEnabled", !settings.aiEnabled) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        if (loading && users.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        // KPI Grid
        item {
            AdminSectionHeader(
                title = "Platform Snapshot",
                subtitle = "Real-time counts (capped at 500 users / 5K requests)",
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard(
                    label = "Total Users",
                    value = formatCompact(totalUsers.toLong()),
                    icon = Icons.Rounded.Groups,
                    accent = AdminPalette.Indigo,
                    subtitle = "$activeUsers active",
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "New Today",
                    value = newToday.toString(),
                    icon = Icons.Rounded.PersonAdd,
                    accent = AdminPalette.Cyan,
                    subtitle = "${users.count { it.createdAt >= dayStart(-29) }} this month",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard(
                    label = "Requests (30d)",
                    value = formatCompact(requests.toLong()),
                    icon = Icons.Rounded.Bolt,
                    accent = AdminPalette.Emerald,
                    subtitle = "${String.format("%.1f", successRate)}% success",
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "Tokens (30d)",
                    value = formatCompact(tokens),
                    icon = Icons.Rounded.Token,
                    accent = AdminPalette.Violet,
                    subtitle = "${usage.map { it.model }.distinct().size} models used",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard(
                    label = "Errors (30d)",
                    value = failed.toString(),
                    icon = Icons.Rounded.ErrorOutline,
                    accent = if (failed > 0) AdminPalette.Crimson else AdminPalette.Emerald,
                    subtitle = "$rateLimits rate limits",
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "Feature Locks",
                    value = "$lockedCount/${FeatureId.all.size}",
                    icon = Icons.Rounded.Lock,
                    accent = if (lockedCount > 0) AdminPalette.Amber else AdminPalette.Emerald,
                    subtitle = if (lockedCount > 0) "Restricted" else "All open",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 7-day request chart
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("7-Day Activity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Live AI requests per day", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AdminStatusPill(
                            text = "${last7Days.sumOf { it.second }} req",
                            color = AdminPalette.Indigo,
                        )
                    }
                    AdminBarChart(
                        bars = last7Days,
                        barColor = AdminPalette.Indigo.copy(alpha = 0.55f),
                        peakColor = AdminPalette.Indigo,
                    )
                }
            }
        }

        // Quick navigation cards
        item {
            AdminSectionHeader(title = "Command Shortcuts")
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShortcutTile("Live Control", "Instant switches", Icons.Rounded.Bolt, AdminPalette.Emerald, Modifier.weight(1f)) { onNavigateTab(1) }
                ShortcutTile("Users", "Freeze & quotas", Icons.Rounded.VerifiedUser, AdminPalette.Indigo, Modifier.weight(1f)) { onNavigateTab(2) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShortcutTile("Analytics", "Models & tokens", Icons.Rounded.BarChart, AdminPalette.Violet, Modifier.weight(1f)) { onNavigateTab(3) }
                ShortcutTile("Audit Log", "Admin trail", Icons.Rounded.History, AdminPalette.Cyan, Modifier.weight(1f)) { onNavigateTab(7) }
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !busy, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (active) accent else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = if (active) 1f else 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = if (active) auraContrastOn(accent) else accent,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) auraContrastOn(accent) else accent,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (active) auraContrastOn(accent) else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ShortcutTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- Live Control

@Composable
internal fun LiveControlTab(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
    isLive: Boolean,
    onOpenBroadcast: () -> Unit,
    onNavigateLocks: () -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(AuraCloudRepository.PlatformSettings()) }
    var router by remember { mutableStateOf(AuraCloudRepository.RouterConfig()) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(0L) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val locks by FeatureLocks.state.collectAsStateWithLifecycle()

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                settings = cloud.platformSettings()
                router = cloud.routerConfig()
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load realtime controls" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        combine(cloud.platformSettingsFlow(), cloud.routerConfigFlow()) { s, r -> s to r }
            .catch {
                error = it.message ?: "Realtime control stream disconnected"
                loading = false
            }
            .collect { (s, r) ->
                settings = s
                router = r
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    fun togglePlatform(key: String, value: Boolean, msg: String) {
        busyKey = key
        feedback = null
        scope.launch {
            runCatching {
                cloud.savePlatformSettings(mapOf(key to value), ADMIN_EMAIL)
            }.onSuccess {
                feedback = msg
            }.onFailure {
                error = it.message ?: "Failed to update $key"
            }
            busyKey = null
        }
    }

    fun toggleRouter(key: String, value: Boolean, msg: String) {
        busyKey = key
        feedback = null
        scope.launch {
            runCatching {
                cloud.saveRouterConfig(mapOf(key to value), ADMIN_EMAIL)
            }.onSuccess {
                feedback = msg
            }.onFailure {
                error = it.message ?: "Failed to update $key"
            }
            busyKey = null
        }
    }

    val hasGlobalBanner = settings.announcementTitle.isNotBlank() && settings.announcementBody.isNotBlank()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }

        feedback?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AdminPalette.Emerald.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AdminPalette.Emerald.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AdminPalette.Emerald, modifier = Modifier.size(18.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = AdminPalette.Emerald)
                    }
                }
            }
        }

        // Realtime Connection Status Strip
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = if (isLive) AdminPalette.Emerald else AdminPalette.Amber,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (isLive) "Realtime Sync Connected" else "Fallback Sync Active",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Writes are managed securely through Firebase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AdminLiveIndicator(isLive = isLive)
                }
            }
        }

        item { AdminSectionHeader("Instant Platform Switches", "Changes take effect immediately on all connected devices") }
        item {
            AdminToggleCard(
                title = "Global AI Service",
                subtitle = "Master kill switch for AI completions across all users.",
                icon = Icons.Rounded.AutoAwesome,
                accent = if (settings.aiEnabled) AdminPalette.Emerald else AdminPalette.Crimson,
                checked = settings.aiEnabled,
                busy = busyKey == "aiEnabled",
                onCheckedChange = { togglePlatform("aiEnabled", it, if (it) "AI service enabled globally." else "AI service paused globally.") },
            )
        }
        item {
            AdminToggleCard(
                title = "Maintenance Mode",
                subtitle = "Temporarily pause AI access and display the maintenance alert.",
                icon = Icons.Rounded.Build,
                accent = AdminPalette.Amber,
                checked = settings.maintenanceMode,
                busy = busyKey == "maintenanceMode",
                onCheckedChange = { togglePlatform("maintenanceMode", it, if (it) "Maintenance mode activated." else "Maintenance mode turned off.") },
            )
        }
        item {
            AdminToggleCard(
                title = "New User Registration",
                subtitle = "Allow new accounts to sign up and sync profiles.",
                icon = Icons.Rounded.PersonAdd,
                accent = AdminPalette.Indigo,
                checked = settings.registrationEnabled,
                busy = busyKey == "registrationEnabled",
                onCheckedChange = { togglePlatform("registrationEnabled", it, if (it) "Registration reopened." else "Registration paused.") },
            )
        }

        item { AdminSectionHeader("Live AI Router Controls") }
        item {
            AdminToggleCard(
                title = "Automatic Fallback",
                subtitle = "Switch providers seamlessly when an upstream call fails.",
                icon = Icons.Rounded.Route,
                accent = AdminPalette.Cyan,
                checked = router.autoFallback,
                busy = busyKey == "autoFallback",
                onCheckedChange = { toggleRouter("autoFallback", it, "Automatic fallback updated.") },
            )
        }
        item {
            AdminToggleCard(
                title = "Model Rotation",
                subtitle = "Load-balance requests intelligently across healthy models.",
                icon = Icons.Rounded.Hub,
                accent = AdminPalette.Violet,
                checked = router.autoRotation,
                busy = busyKey == "autoRotation",
                onCheckedChange = { toggleRouter("autoRotation", it, "Model rotation updated.") },
            )
        }
        item {
            AdminToggleCard(
                title = "Rate-Limit Guard",
                subtitle = "Auto-throttle and reroute around HTTP 429 limits.",
                icon = Icons.Rounded.Speed,
                accent = AdminPalette.Emerald,
                checked = router.rateLimitManagement,
                busy = busyKey == "rateLimitManagement",
                onCheckedChange = { toggleRouter("rateLimitManagement", it, "Rate-limit guard updated.") },
            )
        }

        item { AdminSectionHeader("Live Broadcast & Locks") }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Broadcast Popup Control", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (hasGlobalBanner) "Global banner: ${settings.announcementTitle}" else "Push an instant popup modal to all online users.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenBroadcast,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("live_control_broadcast_button"),
                        ) {
                            Text("Launch Popup")
                        }
                        if (hasGlobalBanner) {
                            OutlinedButton(
                                onClick = {
                                    busyKey = "clearBanner"
                                    scope.launch {
                                        runCatching {
                                            cloud.savePlatformSettings(
                                                mapOf("announcementTitle" to "", "announcementBody" to ""),
                                                ADMIN_EMAIL,
                                            )
                                        }.onSuccess { feedback = "Global banner cleared." }
                                            .onFailure { error = it.message }
                                        busyKey = null
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminPalette.Crimson),
                            ) {
                                Text("Clear Banner")
                            }
                        }
                    }
                }
            }
        }
        item {
            val lockedCount = locks.values.count { it }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onNavigateLocks),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AdminPalette.Amber.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = AdminPalette.Amber)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Feature Gates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = "$lockedCount of ${FeatureId.all.size} features currently locked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AdminStatusPill(
                        text = "MANAGE",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (settings.updatedAt > 0L) {
            item {
                Text(
                    text = "Last updated ${fmtDate(settings.updatedAt)} by ${settings.updatedBy.ifBlank { "system" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Analytics

@Composable
internal fun AnalyticsTab(cloud: AuraCloudRepository, scope: CoroutineScope) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var usage by remember { mutableStateOf<List<AuraCloudRepository.UsageEvent>>(emptyList()) }
    var last by remember { mutableStateOf(0L) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                usage = cloud.usageSince(System.currentTimeMillis() - 30L * 86400000L, 5000)
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load analytics" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        cloud.usageSinceFlow(System.currentTimeMillis() - 30L * 86400000L, 5000)
            .catch {
                error = it.message ?: "Live analytics updates failed"
                loading = false
            }
            .collect { liveUsage ->
                usage = liveUsage
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    val total = usage.size
    val success = usage.count { it.status == "success" }
    val failed = usage.count { it.status != "success" }
    val successRate = if (total > 0) (success * 100f / total) else 100f
    val tokens = usage.sumOf { it.totalTokens }
    val input = usage.sumOf { it.inputTokens }
    val output = usage.sumOf { it.outputTokens }
    val byProvider = usage.groupBy { it.provider }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
    val byModel = usage.groupBy { it.model }.mapValues { it.value.size }.entries.sortedByDescending { it.value }.take(12)
    val errorTypes = usage.filter { it.status != "success" }
        .groupBy { it.errorType?.ifBlank { "unknown" } ?: "unknown" }
        .mapValues { it.value.size }
        .entries.sortedByDescending { it.value }
    val last14Days = (-13..0).map { offset ->
        val start = dayStart(offset)
        val key = dayOf(start)
        shortDayLabel(start) to usage.count { dayOf(it.createdAt) == key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        if (loading && usage.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Total Req", formatCompact(total.toLong()), Icons.Rounded.Bolt, AdminPalette.Indigo, "$success OK", Modifier.weight(1f))
                AdminMetricCard("Success Rate", "${String.format("%.1f", successRate)}%", Icons.Rounded.CheckCircle, AdminPalette.Emerald, "$failed failed", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Total Tokens", formatCompact(tokens), Icons.Rounded.Token, AdminPalette.Violet, "In ${formatCompact(input)}", Modifier.weight(1f))
                AdminMetricCard("Output Tokens", formatCompact(output), Icons.Rounded.AutoAwesome, AdminPalette.Cyan, "30-day window", Modifier.weight(1f))
            }
        }

        // 14-day chart
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Daily Requests (Last 14 Days)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    AdminBarChart(
                        bars = last14Days,
                        barColor = AdminPalette.Cyan.copy(alpha = 0.55f),
                        peakColor = AdminPalette.Indigo,
                    )
                }
            }
        }

        if (usage.isEmpty() && !loading) {
            item {
                AdminEmptyState(
                    icon = Icons.Rounded.BarChart,
                    title = "No usage recorded yet",
                    subtitle = "Live request charts and model breakdowns will appear as users chat with Aura AI.",
                )
            }
        } else {
            if (byProvider.isNotEmpty()) {
                item {
                    BreakdownCard("By Provider", total, byProvider.map { it.key to it.value }, AdminPalette.Indigo)
                }
            }
            if (byModel.isNotEmpty()) {
                item {
                    BreakdownCard("Top Models", total, byModel.map { it.key to it.value }, AdminPalette.Violet)
                }
            }
            if (errorTypes.isNotEmpty()) {
                item {
                    BreakdownCard("Error Breakdown", failed, errorTypes.map { it.key to it.value }, AdminPalette.Crimson)
                }
            }
        }
    }
}

@Composable
private fun BreakdownCard(
    title: String,
    total: Int,
    entries: List<Pair<String, Int>>,
    accent: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                AdminStatusPill("${entries.size} tracked", accent)
            }
            entries.forEach { (label, count) ->
                AdminProgressBarRow(label, count, total, accent)
            }
        }
    }
}
