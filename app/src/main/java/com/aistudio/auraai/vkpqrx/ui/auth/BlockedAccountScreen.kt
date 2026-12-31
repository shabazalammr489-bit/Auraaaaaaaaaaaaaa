package Shabaz.aura.ai.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.cloud.AccountAppeal
import Shabaz.aura.ai.data.cloud.AppealStatus
import Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.auraContrastOn
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/**
 * Unbypassable full-screen gate displayed whenever the signed-in user's account
 * is blocked by an administrator. Allows reviewing the exact block reason,
 * submitting or tracking an appeal, and signing out.
 */
@Composable
fun BlockedAccountScreen(
    user: AppUserEntity,
    reason: String,
    statusLabel: String = "blocked",
    onSignOut: () -> Unit,
) {
    // Prevent dismissing this screen with the hardware/gesture back button.
    BackHandler(enabled = true) { }

    val palette = LocalAuraPopupPalette.current
    val tokenRepo = remember { AuraTokenCloudRepository() }
    val appeals by remember(user.userId) { tokenRepo.userAppealsFlow(user.userId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var showAppealDialog by remember { mutableStateOf(false) }
    var fullName by remember(user.displayName) { mutableStateOf(user.displayName.orEmpty()) }
    var explanation by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf<String?>(null) }

    val latestAppeal = appeals.firstOrNull()
    val hasActiveAppeal = latestAppeal != null && (
        latestAppeal.status == AppealStatus.PENDING ||
            latestAppeal.status == AppealStatus.UNDER_REVIEW
        )
    val cleanReason = reason.trim().ifBlank { "No reason was provided by the administrator." }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.background,
                        palette.error.copy(alpha = if (palette.isDark) 0.14f else 0.06f),
                        palette.background,
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Official Aura Logo
            Surface(
                shape = CircleShape,
                color = palette.surface,
                border = BorderStroke(1.5.dp, palette.error.copy(alpha = 0.45f)),
                shadowElevation = 8.dp,
            ) {
                Image(
                    painter = painterResource(R.drawable.aura_logo),
                    contentDescription = "Aura AI logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .padding(6.dp)
                        .clip(CircleShape),
                )
            }

            // Warning Badge
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.error.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, palette.error.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dialog_warning),
                        contentDescription = null,
                        tint = palette.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "ACCOUNT ${statusLabel.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.error,
                    )
                }
            }

            Text(
                text = "Your Account Has Been Blocked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Access to Aura AI is disabled for ${user.email.orEmpty().ifBlank { "this account" }} until an administrator reviews and restores your account.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )

            // Exact Reason Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.error.copy(alpha = 0.35f)),
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_dialog_shield_check),
                            contentDescription = null,
                            tint = palette.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Reason for Block",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                    }
                    Text(
                        text = cleanReason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                    )
                }
            }

            // Latest Appeal Status Card
            if (latestAppeal != null) {
                AppealStatusCard(latestAppeal)
            }

            if (feedbackMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.success.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.success.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = feedbackMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.success,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            if (feedbackError != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.error.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.error.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = feedbackError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.error,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    feedbackError = null
                    showAppealDialog = true
                },
                enabled = !hasActiveAppeal,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("blocked_submit_appeal_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryBlue,
                    contentColor = auraContrastOn(palette.primaryBlue),
                    disabledContainerColor = if (palette.isDark) Color(0xFF1F2A38) else Color(0xFFE2E8F0),
                    disabledContentColor = palette.textMuted,
                ),
            ) {
                Text(
                    text = if (hasActiveAppeal) "Appeal ${latestAppeal?.status?.label ?: "Pending"}" else "Submit an Appeal",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("blocked_sign_out_button"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, palette.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dialog_logout),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "Sign Out",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    if (showAppealDialog) {
        AuraDialog(
            title = "Submit an Appeal",
            onDismissRequest = { if (!submitting) showAppealDialog = false },
            variant = AuraPopupVariant.INFO,
            iconRes = R.drawable.ic_dialog_shield_check,
            message = "Explain why your account should be reviewed. Your verified email is attached automatically.",
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("appeal_name_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = user.email.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Verified Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = explanation,
                        onValueChange = { explanation = it.take(1500) },
                        label = { Text("Explanation (min. 10 characters)") },
                        placeholder = { Text("Share relevant context for the admin review team…") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                            .testTag("appeal_message_input"),
                        shape = RoundedCornerShape(14.dp),
                        maxLines = 6,
                    )
                    if (submitting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Submitting appeal securely…", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                    if (feedbackError != null) {
                        Text(feedbackError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.error)
                    }
                }
            },
            actions = {
                AuraPrimaryButton(
                    text = if (submitting) "Submitting…" else "Send Appeal",
                    loading = submitting,
                    enabled = !submitting && fullName.trim().isNotBlank() && explanation.trim().length >= 10,
                    onClick = {
                        submitting = true
                        feedbackError = null
                        scope.launch {
                            runCatching {
                                tokenRepo.submitAppeal(
                                    userId = user.userId,
                                    fullName = fullName,
                                    verifiedEmail = user.email.orEmpty(),
                                    message = explanation,
                                    accountStatusSnapshot = statusLabel,
                                )
                            }.onSuccess {
                                feedbackMessage = "Your appeal has been submitted and is pending administrator review."
                                explanation = ""
                                showAppealDialog = false
                            }.onFailure { err ->
                                feedbackError = err.message ?: "Could not submit your appeal. Please try again."
                            }
                            submitting = false
                        }
                    },
                )
                AuraSecondaryButton(
                    text = "Cancel",
                    enabled = !submitting,
                    onClick = { if (!submitting) showAppealDialog = false },
                )
            },
        )
    }
}

@Composable
private fun AppealStatusCard(appeal: AccountAppeal) {
    val palette = LocalAuraPopupPalette.current
    val accent = when (appeal.status) {
        AppealStatus.APPROVED -> palette.success
        AppealStatus.REJECTED -> palette.error
        AppealStatus.UNDER_REVIEW -> palette.warning
        AppealStatus.PENDING -> palette.primaryBlue
    }
    val submittedDate = remember(appeal.createdAt) {
        if (appeal.createdAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(appeal.createdAt))
        else "Recently"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Latest Appeal",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = appeal.status.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = "Submitted $submittedDate",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
            )
            Text(
                text = appeal.message,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            if (appeal.adminResponse.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.10f),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Admin Response",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                        Text(
                            text = appeal.adminResponse,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                        )
                    }
                }
            }
        }
    }
}
