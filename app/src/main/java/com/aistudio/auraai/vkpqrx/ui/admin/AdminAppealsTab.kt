package Shabaz.aura.ai.ui.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AccountAppeal
import Shabaz.aura.ai.data.cloud.AppealStatus
import Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository
import Shabaz.aura.ai.ui.common.AuraDangerButton
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.auraContrastOn
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Dedicated Aura Command tab for reviewing blocked-account appeals.
 * Never auto-unblocks — restoration requires explicit admin approval and toggle.
 */
@Composable
internal fun AdminAppealsTab(
    scope: CoroutineScope,
    onFeedback: (String) -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val tokenRepo = remember { AuraTokenCloudRepository() }
    val appeals by remember { tokenRepo.appealsFlow(200) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var statusFilter by remember { mutableStateOf("All") }
    var activeAppeal by remember { mutableStateOf<AccountAppeal?>(null) }
    var adminResponse by remember { mutableStateOf("") }
    var explicitUnblock by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val pendingCount = appeals.count { it.status == AppealStatus.PENDING || it.status == AppealStatus.UNDER_REVIEW }
    val filters = listOf("All", "Pending", "Under Review", "Approved", "Rejected")
    val filtered = appeals.filter { appeal ->
        when (statusFilter) {
            "Pending" -> appeal.status == AppealStatus.PENDING
            "Under Review" -> appeal.status == AppealStatus.UNDER_REVIEW
            "Approved" -> appeal.status == AppealStatus.APPROVED
            "Rejected" -> appeal.status == AppealStatus.REJECTED
            else -> true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = if (pendingCount > 0) palette.warning.copy(alpha = 0.14f) else palette.surface,
                border = BorderStroke(1.dp, if (pendingCount > 0) palette.warning.copy(alpha = 0.45f) else palette.border),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Account Appeals", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text("$pendingCount awaiting administrator review", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                    AdminStatusPill("$pendingCount OPEN", if (pendingCount > 0) palette.warning else palette.success)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { label ->
                    val active = statusFilter == label
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { statusFilter = label },
                        shape = RoundedCornerShape(50),
                        color = if (active) palette.primaryBlue else palette.secondarySurface,
                        border = BorderStroke(1.dp, if (active) palette.primaryBlue else palette.border),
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
        if (filtered.isEmpty()) {
            item {
                AdminEmptyState(
                    icon = Icons.Rounded.Gavel,
                    title = "No appeals in this view",
                    subtitle = "Appeals submitted from blocked accounts will appear here in real time.",
                )
            }
        }
        items(filtered, key = { it.id }) { appeal ->
            val accent = when (appeal.status) {
                AppealStatus.APPROVED -> palette.success
                AppealStatus.REJECTED -> palette.error
                AppealStatus.UNDER_REVIEW -> palette.warning
                AppealStatus.PENDING -> palette.primaryBlue
            }
            val submitted = remember(appeal.createdAt) {
                if (appeal.createdAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(appeal.createdAt))
                else "Recently"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        activeAppeal = appeal
                        adminResponse = appeal.adminResponse
                        explicitUnblock = false
                    },
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(appeal.fullName.ifBlank { "Unnamed User" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            Text(appeal.verifiedEmail.ifBlank { appeal.userId }, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        AdminStatusPill(appeal.status.label.uppercase(), accent)
                    }
                    Text(appeal.message, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("Submitted $submitted · Tap to review", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                }
            }
        }
    }

    activeAppeal?.let { appeal ->
        AuraDialog(
            title = "Review Account Appeal",
            onDismissRequest = { if (!busy) activeAppeal = null },
            variant = AuraPopupVariant.INFO,
            iconRes = R.drawable.ic_dialog_shield_check,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${appeal.fullName} · ${appeal.verifiedEmail}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Text(appeal.message, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                    OutlinedTextField(
                        value = adminResponse,
                        onValueChange = { adminResponse = it.take(800) },
                        label = { Text("Admin response to user") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp),
                        maxLines = 4,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Unblock account if approving", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        Switch(checked = explicitUnblock, onCheckedChange = { explicitUnblock = it })
                    }
                }
            },
            actions = {
                AuraPrimaryButton(
                    text = if (explicitUnblock) "Approve & Unblock Account" else "Approve Appeal",
                    enabled = !busy,
                    containerColor = palette.success,
                    onClick = {
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.updateAppeal(appeal, AppealStatus.APPROVED, adminResponse, ADMIN_EMAIL, explicitUnblock)
                            }.onSuccess {
                                activeAppeal = null
                                onFeedback(if (explicitUnblock) "Appeal approved and account unblocked." else "Appeal approved.")
                            }.onFailure { onFeedback(it.message ?: "Failed to update appeal.") }
                            busy = false
                        }
                    },
                )
                AuraSecondaryButton(
                    text = "Mark Under Review",
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.updateAppeal(appeal, AppealStatus.UNDER_REVIEW, adminResponse, ADMIN_EMAIL, false)
                            }.onSuccess {
                                activeAppeal = null
                                onFeedback("Appeal marked under review.")
                            }.onFailure { onFeedback(it.message ?: "Failed to update appeal.") }
                            busy = false
                        }
                    },
                )
                AuraDangerButton(
                    text = "Reject Appeal",
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            runCatching {
                                tokenRepo.updateAppeal(appeal, AppealStatus.REJECTED, adminResponse, ADMIN_EMAIL, false)
                            }.onSuccess {
                                activeAppeal = null
                                onFeedback("Appeal rejected.")
                            }.onFailure { onFeedback(it.message ?: "Failed to reject appeal.") }
                            busy = false
                        }
                    },
                )
            },
        )
    }
}
