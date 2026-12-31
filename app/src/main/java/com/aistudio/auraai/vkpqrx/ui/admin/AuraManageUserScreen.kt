package Shabaz.aura.ai.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AccountRiskSignal
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.cloud.AuraNotificationType
import Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository
import Shabaz.aura.ai.data.cloud.AuraTokenPolicy
import Shabaz.aura.ai.data.cloud.DailyUsagePoint
import Shabaz.aura.ai.data.cloud.TokenCategory
import Shabaz.aura.ai.data.cloud.TokenDeductScope
import Shabaz.aura.ai.data.cloud.TokenTransaction
import Shabaz.aura.ai.data.cloud.TokenTransactionType
import Shabaz.aura.ai.data.cloud.TokenWallet
import Shabaz.aura.ai.data.cloud.UserNotificationRecord
import Shabaz.aura.ai.data.cloud.UserTokenAnalytics
import Shabaz.aura.ai.ui.common.AuraDangerButton
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton
import Shabaz.aura.ai.ui.common.SwipeDismissibleSnackbarHost
import Shabaz.aura.ai.ui.common.tokenResetCountdownText
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.LocalStatusColors
import Shabaz.aura.ai.ui.theme.auraContrastOn
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/**
 * Dedicated full-screen Manage User console inside Aura Command.
 * Keeps the selected user clearly pinned in a top banner to prevent editing
 * the wrong account, and organizes real Firebase operations into 8 sections.
 */
@Composable
internal fun AuraManageUserScreen(
    initialUser: AuraCloudRepository.UserProfile,
    cloud: AuraCloudRepository,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val palette = LocalAuraPopupPalette.current
    val tokenRepo = remember { AuraTokenCloudRepository() }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val liveWallet by remember(initialUser.uid) { tokenRepo.observeWallet(initialUser.uid) }
        .collectAsStateWithLifecycle(initialValue = initialUser.wallet)
    var user by remember(initialUser.uid) { mutableStateOf(initialUser) }
    var section by remember { mutableIntStateOf(0) }

    var loadingData by remember(initialUser.uid) { mutableStateOf(true) }
    var analytics by remember(initialUser.uid) { mutableStateOf(UserTokenAnalytics()) }
    var transactions by remember(initialUser.uid) { mutableStateOf<List<TokenTransaction>>(emptyList()) }
    var notifications by remember(initialUser.uid) { mutableStateOf<List<UserNotificationRecord>>(emptyList()) }
    var auditEntries by remember(initialUser.uid) { mutableStateOf<List<AuraCloudRepository.AuditEntry>>(emptyList()) }
    var riskSignal by remember(initialUser.uid) { mutableStateOf(AccountRiskSignal()) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun refreshAll() {
        loadingData = true
        loadError = null
        scope.launch {
            runCatching {
                cloud.profile(initialUser.uid)?.let { user = it }
                analytics = tokenRepo.userAnalytics(initialUser.uid)
                transactions = tokenRepo.userTransactions(initialUser.uid, 120)
                notifications = tokenRepo.userNotificationsHistory(initialUser.uid, 60)
                auditEntries = runCatching { cloud.auditLog(200) }.getOrDefault(emptyList())
                    .filter { it.target == initialUser.uid }
                riskSignal = runCatching { tokenRepo.userRiskSignal(initialUser.uid) }.getOrDefault(AccountRiskSignal())
            }.onFailure { err ->
                loadError = err.message ?: "Failed to load user details."
            }
            loadingData = false
        }
    }

    LaunchedEffect(initialUser.uid) { refreshAll() }

    val sectionNames = remember {
        listOf("Overview", "Token Stats", "Tokens", "History", "Controls", "Notify", "Security", "Activity")
    }
    val statusColors = LocalStatusColors.current
    val paidGreen = statusColors.success
    val bonusAmber = statusColors.warning
    val freeBlue = palette.primaryBlue

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SwipeDismissibleSnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.background(palette.surface)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("manage_user_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Manage User",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = user.email ?: user.uid,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = ::refreshAll) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = palette.textPrimary)
                    }
                }
                // Pinned Selected User Banner (prevents accidental edits to wrong account)
                SelectedUserBanner(user = user, wallet = liveWallet, paidGreen = paidGreen, bonusAmber = bonusAmber)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sectionNames.forEachIndexed { idx, label ->
                        val active = section == idx
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { section = idx }
                                .testTag("manage_user_tab_${label.lowercase().replace(" ", "_")}"),
                            shape = RoundedCornerShape(50),
                            color = if (active) palette.primaryBlue else palette.secondarySurface,
                            border = BorderStroke(
                                1.dp,
                                if (active) palette.primaryBlue else palette.border,
                            ),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) auraContrastOn(palette.primaryBlue) else palette.textPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (loadError != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.error.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, palette.error.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.error,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            when (section) {
                0 -> OverviewSection(user, liveWallet, freeBlue, bonusAmber, paidGreen)
                1 -> TokenStatsSection(analytics, loadingData, freeBlue, bonusAmber, paidGreen)
                2 -> TokensActionSection(
                    user = user,
                    wallet = liveWallet,
                    tokenRepo = tokenRepo,
                    freeBlue = freeBlue,
                    bonusAmber = bonusAmber,
                    paidGreen = paidGreen,
                    onDone = { msg ->
                        scope.launch { snackbar.showSnackbar(msg) }
                        refreshAll()
                    },
                )
                3 -> HistorySection(transactions, loadingData, freeBlue, bonusAmber, paidGreen)
                4 -> ControlsSection(
                    user = user,
                    cloud = cloud,
                    tokenRepo = tokenRepo,
                    onDone = { msg ->
                        scope.launch { snackbar.showSnackbar(msg) }
                        refreshAll()
                    },
                )
                5 -> NotifySection(
                    user = user,
                    notifications = notifications,
                    tokenRepo = tokenRepo,
                    onDone = { msg ->
                        scope.launch { snackbar.showSnackbar(msg) }
                        refreshAll()
                    },
                )
                6 -> SecuritySection(riskSignal, loadingData)
                7 -> ActivitySection(auditEntries, loadingData)
            }
        }
    }
}

@Composable
private fun SelectedUserBanner(
    user: AuraCloudRepository.UserProfile,
    wallet: TokenWallet,
    paidGreen: Color,
    bonusAmber: Color,
) {
    val palette = LocalAuraPopupPalette.current
    val initials = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email ?: "U").trim().take(1).uppercase()
    val statusColor = when (user.status) {
        "blocked", "frozen" -> palette.error
        "ai_restricted" -> bonusAmber
        else -> paidGreen
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = palette.secondarySurface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(initials, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = statusColor)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = user.displayName?.ifBlank { "(No name)" } ?: "(No name)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID: ${user.uid.take(16)}… · Total ${AuraTokenPolicy.format(wallet.totalAvailable())}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AdminStatusPill(user.status.replace("_", " ").uppercase(), statusColor)
                AdminStatusPill(if (user.aiEnabled) "AI ON" else "AI OFF", if (user.aiEnabled) palette.cyanAccent else bonusAmber)
            }
        }
    }
}

@Composable
private fun OverviewSection(
    user: AuraCloudRepository.UserProfile,
    wallet: TokenWallet,
    freeBlue: Color,
    bonusAmber: Color,
    paidGreen: Color,
) {
    val palette = LocalAuraPopupPalette.current
    val effectiveBonus = wallet.effectiveBonus()
    val resetCountdown = tokenResetCountdownText(wallet.nextResetAt)
    val bonusExpiry = wallet.bonusExpiresAt?.takeIf { it > 0L }?.let {
        "Expires ${fmtShortDate(it)}"
    } ?: "No expiration set"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            WalletMetricCard(
                title = "Daily Free Tokens",
                value = "${AuraTokenPolicy.format(wallet.freeRemaining)} / ${AuraTokenPolicy.format(wallet.freeAllowance)}",
                subtitle = resetCountdown,
                accent = freeBlue,
                progress = wallet.freeFractionRemaining,
            )
        }
        item {
            CompactWalletTile(
                title = "Referral Tokens",
                value = AuraTokenPolicy.format(wallet.referralBalance),
                subtitle = "Never expires · Earned ${AuraTokenPolicy.format(wallet.totalReferralGranted)}",
                accent = palette.cyanAccent,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactWalletTile(
                    title = "Bonus Tokens",
                    value = AuraTokenPolicy.format(effectiveBonus),
                    subtitle = bonusExpiry,
                    accent = bonusAmber,
                    modifier = Modifier.weight(1f),
                )
                CompactWalletTile(
                    title = "Paid Tokens",
                    value = AuraTokenPolicy.format(wallet.paidBalance),
                    subtitle = "Granted ${AuraTokenPolicy.format(wallet.totalPaidGranted)}",
                    accent = paidGreen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            WalletMetricCard(
                title = "Total Available Balance",
                value = "${AuraTokenPolicy.format(wallet.totalAvailable())} tokens",
                subtitle = "${AuraTokenPolicy.formatWithLakhHint(wallet.totalAvailable())} · Priority: Daily Free → Referral → Bonus → Paid",
                accent = palette.cyanAccent,
                progress = null,
            )
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Account Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    DetailLine("Email", user.email.orEmpty().ifBlank { "Unavailable" })
                    DetailLine("UID", user.uid)
                    DetailLine("Role", user.role.uppercase())
                    DetailLine("Created", fmtShortDate(user.createdAt))
                    DetailLine("Last Sign-In", fmtShortDate(user.lastLoginAt))
                    DetailLine("Requests", "${AuraTokenPolicy.format(user.totalRequests)} (${user.failedRequests} failed)")
                    if (user.freezeReason.isNotBlank()) {
                        DetailLine("Block Reason", user.freezeReason, valueColor = palette.error)
                    }
                    if (user.aiNotice.isNotBlank()) {
                        DetailLine("AI Restriction Note", user.aiNotice, valueColor = bonusAmber)
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenStatsSection(
    analytics: UserTokenAnalytics,
    loading: Boolean,
    freeBlue: Color,
    bonusAmber: Color,
    paidGreen: Color,
) {
    val palette = LocalAuraPopupPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactWalletTile("Today", AuraTokenPolicy.format(analytics.todayTotal), "Free ${formatCompact(analytics.todayFree)}", freeBlue, Modifier.weight(1f))
                CompactWalletTile("Last 7 Days", AuraTokenPolicy.format(analytics.last7Total), "Avg ${formatCompact(analytics.last7AveragePerDay)}/day", palette.cyanAccent, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactWalletTile("Last 30 Days", AuraTokenPolicy.format(analytics.last30Total), "Avg ${formatCompact(analytics.last30AveragePerDay)}/day", freeBlue, Modifier.weight(1f))
                CompactWalletTile("Lifetime Used", AuraTokenPolicy.format(analytics.lifetimeTotal), "${analytics.lifetimeActiveDays} active days", paidGreen, Modifier.weight(1f))
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Last 7 Days Usage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    if (analytics.last7Total <= 0L) {
                        Text("No token usage recorded in the last 7 days.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    } else {
                        UsageBarChart(analytics.last7Points, freeBlue, palette.cyanAccent)
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Last 30 Days Usage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    if (analytics.last30Total <= 0L) {
                        Text("No token usage recorded in the last 30 days.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    } else {
                        UsageBarChart(analytics.last30Points, freeBlue, palette.cyanAccent)
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lifetime Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    DetailLine("Free Consumed", AuraTokenPolicy.format(analytics.lifetimeFree), freeBlue)
                    DetailLine("Bonus Consumed", AuraTokenPolicy.format(analytics.lifetimeBonus), bonusAmber)
                    DetailLine("Paid Consumed", AuraTokenPolicy.format(analytics.lifetimePaid), paidGreen)
                    DetailLine("Avg / Active Day", AuraTokenPolicy.format(analytics.lifetimeAveragePerActiveDay))
                    DetailLine("Total Admin Granted", AuraTokenPolicy.format(analytics.totalAdminGranted), paidGreen)
                    DetailLine("Total Admin Deducted", AuraTokenPolicy.format(analytics.totalAdminDeducted), palette.error)
                }
            }
        }
    }
}

@Composable
private fun UsageBarChart(points: List<DailyUsagePoint>, barStart: Color, barEnd: Color) {
    val maxVal = (points.maxOfOrNull { it.totalTokens } ?: 1L).coerceAtLeast(1L)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .padding(top = 6.dp),
    ) {
        val count = points.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3f)
        points.forEachIndexed { index, pt ->
            val ratio = (pt.totalTokens.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val barHeight = (size.height * ratio).coerceAtLeast(if (pt.totalTokens > 0L) 6f else 2f)
            val x = index * (barWidth + gap)
            val y = size.height - barHeight
            val color = if (index == count - 1) barEnd else barStart
            drawRoundRect(
                color = if (pt.totalTokens > 0L) color else barStart.copy(alpha = 0.14f),
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(points.firstOrNull()?.dateKey.orEmpty().takeLast(5), style = MaterialTheme.typography.labelSmall, color = LocalAuraPopupPalette.current.textSecondary)
        Text("Peak ${formatCompact(maxVal)}", style = MaterialTheme.typography.labelSmall, color = LocalAuraPopupPalette.current.textSecondary)
        Text(points.lastOrNull()?.dateKey.orEmpty().takeLast(5), style = MaterialTheme.typography.labelSmall, color = LocalAuraPopupPalette.current.textSecondary)
    }
}

@Composable
private fun TokenAmountPresetRow(
    presets: List<Pair<String, Long>>,
    accent: Color,
    onSelect: (Long) -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { (label, value) ->
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = value > 0L) { onSelect(value) },
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = if (value > 0L) 0.12f else 0.04f),
                border = BorderStroke(1.dp, if (value > 0L) accent.copy(alpha = 0.4f) else palette.border),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (value > 0L) accent else palette.textMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TokensActionSection(
    user: AuraCloudRepository.UserProfile,
    wallet: TokenWallet,
    tokenRepo: AuraTokenCloudRepository,
    freeBlue: Color,
    bonusAmber: Color,
    paidGreen: Color,
    onDone: (String) -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val scope = rememberCoroutineScope()

    var bonusAmount by remember { mutableStateOf("") }
    var bonusExpiryDays by remember { mutableStateOf("") }
    var bonusReason by remember { mutableStateOf("") }

    var paidAmount by remember { mutableStateOf("") }
    var paidReason by remember { mutableStateOf("") }

    var deductScope by remember { mutableStateOf(TokenDeductScope.AUTO) }
    var deductAmount by remember { mutableStateOf("") }
    var deductReason by remember { mutableStateOf("") }
    var confirmDeduct by remember { mutableStateOf<Pair<Long, Long>?>(null) } // (before, amount)
    var busy by remember { mutableStateOf(false) }

    val availableForDeduct = when (deductScope) {
        TokenDeductScope.AUTO -> wallet.totalAvailable()
        TokenDeductScope.FREE_DAILY -> wallet.freeRemaining
        TokenDeductScope.REFERRAL -> wallet.referralBalance
        TokenDeductScope.BONUS -> wallet.effectiveBonus()
        TokenDeductScope.PAID -> wallet.paidBalance
    }

    val grantPresets = remember {
        listOf(
            "1K" to 1_000L,
            "10K" to 10_000L,
            "1 Lakh" to 100_000L,
            "10 Lakh" to 1_000_000L,
            "50 Lakh" to 5_000_000L,
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Grant Paid Tokens (green, ADMIN_GRANT + reward popup)
        item {
            val parsedPaid = paidAmount.toLongOrNull() ?: 0L
            ActionCard("Grant Paid Tokens", "Adds non-expiring Paid Tokens (any amount, e.g. 1,000 or 50 Lakh) and sends the one-time reward popup.", paidGreen) {
                TokenAmountPresetRow(
                    presets = grantPresets,
                    accent = paidGreen,
                    onSelect = { paidAmount = it.toString() },
                )
                OutlinedTextField(
                    value = paidAmount,
                    onValueChange = { paidAmount = it.filter(Char::isDigit) },
                    label = { Text("Paid token amount (e.g. 1000 or 5000000)") },
                    supportingText = if (parsedPaid > 0L) {
                        { Text("= ${AuraTokenPolicy.formatWithLakhHint(parsedPaid)} tokens", color = paidGreen) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("grant_paid_amount_input"),
                )
                OutlinedTextField(
                    value = paidReason,
                    onValueChange = { paidReason = it },
                    label = { Text("Reason / reward note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && parsedPaid > 0L,
                    onClick = {
                        val amt = paidAmount.toLongOrNull() ?: return@Button
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.grantTokens(user.uid, TokenCategory.PAID, amt, paidReason, ADMIN_EMAIL)
                            }.onSuccess {
                                paidAmount = ""
                                paidReason = ""
                                onDone("Granted ${AuraTokenPolicy.formatWithLakhHint(amt)} Paid Tokens and queued reward popup.")
                            }.onFailure { onDone(it.message ?: "Could not grant Paid Tokens.") }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = paidGreen, contentColor = auraContrastOn(paidGreen)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("grant_paid_submit_button"),
                ) {
                    Icon(painterResource(R.drawable.ic_token_gift), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Grant Paid Tokens", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Grant Bonus Tokens (gold/amber, optional expiry)
        item {
            val parsedBonus = bonusAmount.toLongOrNull() ?: 0L
            ActionCard("Grant Bonus Tokens", "Adds promotional Bonus Tokens (e.g. 1,000 or 50 Lakh) with an optional expiration window.", bonusAmber) {
                TokenAmountPresetRow(
                    presets = grantPresets,
                    accent = bonusAmber,
                    onSelect = { bonusAmount = it.toString() },
                )
                OutlinedTextField(
                    value = bonusAmount,
                    onValueChange = { bonusAmount = it.filter(Char::isDigit) },
                    label = { Text("Bonus token amount (e.g. 1000 or 5000000)") },
                    supportingText = if (parsedBonus > 0L) {
                        { Text("= ${AuraTokenPolicy.formatWithLakhHint(parsedBonus)} tokens", color = bonusAmber) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("grant_bonus_amount_input"),
                )
                OutlinedTextField(
                    value = bonusExpiryDays,
                    onValueChange = { bonusExpiryDays = it.filter(Char::isDigit) },
                    label = { Text("Expires in days (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bonusReason,
                    onValueChange = { bonusReason = it },
                    label = { Text("Reason / note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && parsedBonus > 0L,
                    onClick = {
                        val amt = bonusAmount.toLongOrNull() ?: return@Button
                        val expDays = bonusExpiryDays.toLongOrNull()?.takeIf { it > 0L }
                        val expMs = expDays?.let { System.currentTimeMillis() + it * AuraTokenPolicy.CYCLE_DURATION_MS }
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.grantTokens(user.uid, TokenCategory.BONUS, amt, bonusReason, ADMIN_EMAIL, expMs)
                            }.onSuccess {
                                bonusAmount = ""
                                bonusExpiryDays = ""
                                bonusReason = ""
                                onDone("Granted ${AuraTokenPolicy.formatWithLakhHint(amt)} Bonus Tokens.")
                            }.onFailure { onDone(it.message ?: "Could not grant Bonus Tokens.") }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = bonusAmber, contentColor = auraContrastOn(bonusAmber)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("grant_bonus_submit_button"),
                ) {
                    Text("Grant Bonus Tokens", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Decrease / Deduct Tokens (Auto or bucket-specific, strict zero-floor guard)
        item {
            ActionCard("Decrease / Deduct Tokens", "Remove tokens from a specific bucket or across the entire account. Balances never drop below zero.", palette.error) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TokenDeductScope.entries.forEach { scopeOption ->
                        val active = scopeOption == deductScope
                        val accent = when (scopeOption) {
                            TokenDeductScope.AUTO -> palette.error
                            TokenDeductScope.FREE_DAILY -> freeBlue
                            TokenDeductScope.REFERRAL -> palette.cyanAccent
                            TokenDeductScope.BONUS -> bonusAmber
                            TokenDeductScope.PAID -> paidGreen
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { deductScope = scopeOption },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) accent.copy(alpha = 0.16f) else palette.secondarySurface,
                            border = BorderStroke(1.dp, if (active) accent else palette.border),
                        ) {
                            Text(
                                text = scopeOption.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) accent else palette.textPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Text(
                    text = "Available in ${deductScope.label}: ${AuraTokenPolicy.formatWithLakhHint(availableForDeduct)} tokens",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
                val deductPresets = remember(availableForDeduct) {
                    buildList {
                        add("1K" to 1_000L.coerceAtMost(availableForDeduct))
                        add("10K" to 10_000L.coerceAtMost(availableForDeduct))
                        add("1 Lakh" to 100_000L.coerceAtMost(availableForDeduct))
                        add("10 Lakh" to 1_000_000L.coerceAtMost(availableForDeduct))
                        add("All" to availableForDeduct)
                    }
                }
                TokenAmountPresetRow(
                    presets = deductPresets,
                    accent = palette.error,
                    onSelect = { if (it > 0L) deductAmount = it.toString() },
                )
                val parsedDeduct = deductAmount.toLongOrNull() ?: 0L
                OutlinedTextField(
                    value = deductAmount,
                    onValueChange = { deductAmount = it.filter(Char::isDigit) },
                    label = { Text("Amount to decrease") },
                    supportingText = if (parsedDeduct > 0L) {
                        { Text("= ${AuraTokenPolicy.formatWithLakhHint(parsedDeduct)} tokens", color = palette.error) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("deduct_amount_input"),
                )
                OutlinedTextField(
                    value = deductReason,
                    onValueChange = { deductReason = it },
                    label = { Text("Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val validDeduct = parsedDeduct > 0L && parsedDeduct <= availableForDeduct
                if (parsedDeduct > availableForDeduct) {
                    Text("Amount exceeds available balance in ${deductScope.label}.", style = MaterialTheme.typography.bodySmall, color = palette.error)
                }
                Button(
                    enabled = !busy && validDeduct,
                    onClick = { confirmDeduct = availableForDeduct to parsedDeduct },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.error, contentColor = auraContrastOn(palette.error)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("deduct_submit_button"),
                ) {
                    Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Decrease Tokens", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    confirmDeduct?.let { (before, amt) ->
        val displayReason = deductReason.trim().ifBlank { "Adjusted by administrator" }
        AuraDialog(
            title = "Confirm Token Deduction",
            onDismissRequest = { confirmDeduct = null },
            variant = AuraPopupVariant.WARNING,
            message = "You are decreasing ${deductScope.label} for ${user.email ?: user.uid}.",
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailLine("Scope", deductScope.label)
                    DetailLine("Before", AuraTokenPolicy.formatWithLakhHint(before))
                    DetailLine("Decrease", "-${AuraTokenPolicy.formatWithLakhHint(amt)}", palette.error)
                    DetailLine("Remaining", AuraTokenPolicy.formatWithLakhHint(before - amt))
                    DetailLine("Reason", displayReason)
                }
            },
            actions = {
                AuraDangerButton(
                    text = "Confirm Decrease",
                    onClick = {
                        confirmDeduct = null
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.deductTokensFromScope(user.uid, deductScope, amt, displayReason, ADMIN_EMAIL)
                            }.onSuccess {
                                deductAmount = ""
                                deductReason = ""
                                onDone("Decreased ${AuraTokenPolicy.formatWithLakhHint(amt)} tokens (${deductScope.label}).")
                            }.onFailure { onDone(it.message ?: "Deduction failed.") }
                            busy = false
                        }
                    },
                )
                AuraSecondaryButton(text = "Cancel", onClick = { confirmDeduct = null })
            },
        )
    }
}

@Composable
private fun HistorySection(
    transactions: List<TokenTransaction>,
    loading: Boolean,
    freeBlue: Color,
    bonusAmber: Color,
    paidGreen: Color,
) {
    val palette = LocalAuraPopupPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        if (!loading && transactions.isEmpty()) {
            item {
                AdminEmptyState(Icons.Rounded.History, "No transactions yet", "Grants, deductions, resets, and AI usage will appear here.")
            }
        }
        items(transactions, key = { it.id }) { tx ->
            val accent = when (tx.type) {
                TokenTransactionType.GRANT_PAID -> paidGreen
                TokenTransactionType.GRANT_BONUS -> bonusAmber
                TokenTransactionType.DEDUCT -> palette.error
                TokenTransactionType.RESET -> freeBlue
                else -> palette.textSecondary
            }
            val sign = if (tx.amount > 0) "+" else ""
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tx.type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text("$sign${AuraTokenPolicy.format(tx.amount)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
                    }
                    Text(tx.reason.ifBlank { tx.category.label }, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    Text(
                        text = "${fmtShortDate(tx.createdAt)} · Free ${formatCompact(tx.balanceAfterFree)} · Bonus ${formatCompact(tx.balanceAfterBonus)} · Paid ${formatCompact(tx.balanceAfterPaid)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                    if (tx.grantSource.isNotBlank()) {
                        Text("Source: ${tx.grantSource}", style = MaterialTheme.typography.labelSmall, color = accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlsSection(
    user: AuraCloudRepository.UserProfile,
    cloud: AuraCloudRepository,
    tokenRepo: AuraTokenCloudRepository,
    onDone: (String) -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val scope = rememberCoroutineScope()
    var aiEnabled by remember(user.aiEnabled) { mutableStateOf(user.aiEnabled) }
    var aiNotice by remember(user.aiNotice) { mutableStateOf(user.aiNotice) }
    var blockReason by remember(user.freezeReason) { mutableStateOf(user.freezeReason) }
    var showBlockConfirm by remember { mutableStateOf(false) }

    val isBlocked = user.status == "blocked" || user.status == "frozen"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ActionCard("AI Response Access", "Pause or restore AI chat access independently from account login.", palette.primaryBlue) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (aiEnabled) "AI Access Enabled" else "AI Access Restricted", fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                    Switch(checked = aiEnabled, onCheckedChange = { aiEnabled = it })
                }
                OutlinedTextField(
                    value = aiNotice,
                    onValueChange = { aiNotice = it },
                    label = { Text("Restriction reason shown to user") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                Button(
                    onClick = {
                        scope.launch {
                            runCatching {
                                val nextStatus = when {
                                    isBlocked -> user.status
                                    !aiEnabled -> "ai_restricted"
                                    else -> "active"
                                }
                                cloud.updateUser(
                                    user.uid,
                                    mapOf(
                                        "aiEnabled" to aiEnabled,
                                        "status" to nextStatus,
                                        "aiNotice" to aiNotice.trim(),
                                    ),
                                    ADMIN_EMAIL,
                                    "updateAiAccess",
                                    aiNotice.trim().ifBlank { if (aiEnabled) "AI restored" else "AI restricted" },
                                )
                                tokenRepo.sendUserNotification(
                                    uid = user.uid,
                                    title = if (aiEnabled) "AI Access Restored" else "AI Access Restricted",
                                    message = if (aiEnabled) "Your Aura AI access is active again." else aiNotice.trim().ifBlank { "AI access has been temporarily restricted by an administrator." },
                                    type = AuraNotificationType.ACCOUNT_STATUS,
                                    adminEmail = ADMIN_EMAIL,
                                )
                            }.onSuccess { onDone(if (aiEnabled) "AI access enabled." else "AI access restricted.") }
                                .onFailure { onDone(it.message ?: "Could not update AI access.") }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(if (aiEnabled) Icons.Rounded.AutoAwesome else Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save AI Access")
                }
            }
        }
        item {
            ActionCard("Account Block Control", "Blocked users see an unbypassable full-screen gate with appeal submission.", palette.error) {
                OutlinedTextField(
                    value = blockReason,
                    onValueChange = { blockReason = it },
                    label = { Text("Required block reason") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                if (!isBlocked) {
                    Button(
                        enabled = blockReason.trim().isNotBlank(),
                        onClick = { showBlockConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.error, contentColor = auraContrastOn(palette.error)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Block Account", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    cloud.updateUser(
                                        user.uid,
                                        mapOf("status" to "active", "freezeReason" to "", "aiEnabled" to true),
                                        ADMIN_EMAIL,
                                        "unblockUser",
                                        "Account restored by admin",
                                    )
                                    tokenRepo.sendUserNotification(
                                        uid = user.uid,
                                        title = "Account Restored",
                                        message = "Your Aura AI account has been unblocked and restored by an administrator.",
                                        type = AuraNotificationType.ACCOUNT_STATUS,
                                        adminEmail = ADMIN_EMAIL,
                                    )
                                }.onSuccess { onDone("Account unblocked and restored.") }
                                    .onFailure { onDone(it.message ?: "Could not unblock account.") }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unblock Account", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showBlockConfirm) {
        AuraDialog(
            title = "Block this account?",
            onDismissRequest = { showBlockConfirm = false },
            variant = AuraPopupVariant.ERROR,
            message = "${user.email ?: user.uid} will immediately lose access to Aura AI and see the reason below.",
            content = { Text(blockReason.trim(), style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary) },
            actions = {
                AuraDangerButton(
                    text = "Confirm Block",
                    onClick = {
                        showBlockConfirm = false
                        scope.launch {
                            runCatching {
                                cloud.updateUser(
                                    user.uid,
                                    mapOf("status" to "blocked", "freezeReason" to blockReason.trim()),
                                    ADMIN_EMAIL,
                                    "blockUser",
                                    blockReason.trim(),
                                )
                            }.onSuccess { onDone("Account blocked.") }
                                .onFailure { onDone(it.message ?: "Could not block account.") }
                        }
                    },
                )
                AuraSecondaryButton(text = "Cancel", onClick = { showBlockConfirm = false })
            },
        )
    }
}

@Composable
private fun NotifySection(
    user: AuraCloudRepository.UserProfile,
    notifications: List<UserNotificationRecord>,
    tokenRepo: AuraTokenCloudRepository,
    onDone: (String) -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ActionCard("Send Direct Notification", "Delivers strictly once through Realtime Database and posts an Android notification.", palette.primaryBlue) {
                OutlinedTextField(value = title, onValueChange = { title = it.take(120) }, label = { Text("Notification title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = message, onValueChange = { message = it.take(600) }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp), maxLines = 5)
                Button(
                    enabled = !sending && title.isNotBlank() && message.isNotBlank(),
                    onClick = {
                        sending = true
                        scope.launch {
                            runCatching {
                                tokenRepo.sendUserNotification(user.uid, title, message, AuraNotificationType.ADMIN_NOTICE, ADMIN_EMAIL)
                            }.onSuccess {
                                title = ""
                                message = ""
                                onDone("Notification sent to user.")
                            }.onFailure { onDone(it.message ?: "Could not send notification.") }
                            sending = false
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Send Notification", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (notifications.isEmpty()) {
            item { Text("No notification history for this account yet.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary) }
        }
        items(notifications, key = { it.id }) { n ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Text(n.message, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    Text(
                        text = "${fmtShortDate(n.createdAt)} · Shown: ${yesNo(n.inAppShown)} · Read: ${yesNo(n.read)} · Dismissed: ${yesNo(n.dismissed)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun SecuritySection(riskSignal: AccountRiskSignal, loading: Boolean) {
    val palette = LocalAuraPopupPalette.current
    val riskColor = when {
        riskSignal.riskScore >= 60 -> palette.error
        riskSignal.riskScore >= 25 -> palette.warning
        else -> palette.success
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, riskColor.copy(alpha = 0.4f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = riskColor)
                        Text("Risk Score: ${riskSignal.riskScore} / 100", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = riskColor)
                    }
                    DetailLine("Pseudonymous Install ID", riskSignal.installHash.ifBlank { "Not recorded yet" })
                    DetailLine("Accounts on Install", riskSignal.associatedAccountsCount.toString())
                    if (riskSignal.riskFlags.isEmpty()) {
                        Text("No elevated risk flags detected.", style = MaterialTheme.typography.bodySmall, color = palette.success)
                    } else {
                        riskSignal.riskFlags.forEach { flag ->
                            Text("• $flag", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                        }
                    }
                    Text(
                        text = "Privacy-preserving: Aura AI only uses a salted SHA-256 hash of a random app-scoped ID with 90-day retention. No IMEI, MAC, or hardware serials are collected, and accounts are never auto-blocked solely on risk signals.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivitySection(entries: List<AuraCloudRepository.AuditEntry>, loading: Boolean) {
    val palette = LocalAuraPopupPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        if (!loading && entries.isEmpty()) {
            item { AdminEmptyState(Icons.Rounded.Shield, "No admin actions logged", "Changes to this account will appear in this audit trail.") }
        }
        items(entries, key = { it.id }) { a ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(a.action, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    if (a.note.isNotBlank()) Text(a.note, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    Text("${a.adminEmail} · ${fmtShortDate(a.createdAt)}", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                }
            }
        }
    }
}

@Composable
private fun WalletMetricCard(title: String, value: String, subtitle: String, accent: Color, progress: Float?) {
    val palette = LocalAuraPopupPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = accent)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.16f),
                )
            }
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
    }
}

@Composable
private fun CompactWalletTile(title: String, value: String, subtitle: String, accent: Color, modifier: Modifier = Modifier) {
    val palette = LocalAuraPopupPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = accent)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ActionCard(title: String, subtitle: String, accent: Color, content: @Composable () -> Unit) {
    val palette = LocalAuraPopupPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
            content()
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String, valueColor: Color? = null) {
    val palette = LocalAuraPopupPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor ?: palette.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun fmtShortDate(epochMs: Long): String =
    if (epochMs <= 0L) "—"
    else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

private fun yesNo(flag: Boolean): String = if (flag) "Yes" else "No"
