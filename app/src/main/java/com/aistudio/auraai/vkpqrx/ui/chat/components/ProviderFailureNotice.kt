package Shabaz.aura.ai.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.llm.HarnessFreeLimit
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton

/** Quota and access restriction notices rendered with Aura's unified popup system. */
@Composable
internal fun ProviderFailureNotice(
    sessionId: String?,
    error: String?,
    busy: Boolean,
    snackbar: SnackbarHostState,
    onDismiss: () -> Unit,
    onSwitchProvider: () -> Unit,
    /** For a temporary limit: wait the suggested time, then resume the task. */
    onWaitAndResume: (retryAfterSeconds: Long?) -> Unit = {},
) {
    val notice = remember(error) { HarnessFreeLimit.notice(error) }
    val accessMessage = remember(error) {
        error?.takeIf { it.startsWith("ACCOUNT_ACCESS_BLOCKED:") }?.substringAfter(':')
    }
    var acknowledged by rememberSaveable(sessionId) { mutableStateOf<String?>(null) }
    LaunchedEffect(busy) { if (busy) acknowledged = null }
    LaunchedEffect(error) {
        if (error != null && notice == null && accessMessage == null) {
            snackbar.showSnackbar(error)
            onDismiss()
        } else if (error != null && error == acknowledged) {
            onDismiss()
        }
    }
    if (accessMessage != null && error != acknowledged) {
        val isTokenExhausted = accessMessage.contains("available tokens", ignoreCase = true)
        AuraDialog(
            title = if (isTokenExhausted) "Token Allowance Used" else "AI Access Restricted",
            onDismissRequest = { acknowledged = error; onDismiss() },
            variant = if (isTokenExhausted) AuraPopupVariant.INFO else AuraPopupVariant.WARNING,
            iconRes = if (isTokenExhausted) R.drawable.ic_token_gift else R.drawable.ic_dialog_shield_check,
            message = accessMessage,
            actions = {
                AuraPrimaryButton(
                    text = "OK",
                    onClick = { acknowledged = error; onDismiss() },
                )
            },
        )
    }
    if (notice != null && error != acknowledged) {
        HarnessFreeLimitDialog(
            notice = notice,
            onDismiss = { acknowledged = error; onDismiss() },
            onWait = {
                acknowledged = error
                onDismiss()
                if (notice.kind == HarnessFreeLimit.Kind.TEMPORARY) onWaitAndResume(notice.retryAfterSeconds)
            },
            onSwitchProvider = {
                acknowledged = error
                onDismiss()
                onSwitchProvider()
            },
        )
    }
}

@Composable
internal fun HarnessFreeLimitDialog(
    notice: HarnessFreeLimit.Notice,
    onDismiss: () -> Unit,
    onSwitchProvider: () -> Unit,
    onWait: () -> Unit = onDismiss,
) {
    AuraDialog(
        title = stringResource(
            if (notice.kind == HarnessFreeLimit.Kind.QUOTA) {
                R.string.harness_free_quota_title
            } else {
                R.string.harness_free_rate_title
            },
        ),
        onDismissRequest = onDismiss,
        variant = AuraPopupVariant.WARNING,
        iconRes = R.drawable.ic_dialog_warning,
        content = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        if (notice.kind == HarnessFreeLimit.Kind.QUOTA) {
                            R.string.harness_free_quota_body
                        } else {
                            R.string.harness_free_rate_body
                        },
                    ),
                )
                notice.retryAfterSeconds?.let { seconds ->
                    val minutes = (seconds / 60 + if (seconds % 60 > 0) 1 else 0)
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val count = if (seconds < 60) seconds.toInt().coerceAtLeast(1) else minutes
                    Text(
                        text = pluralStringResource(
                            if (seconds < 60) R.plurals.harness_free_retry_seconds
                            else R.plurals.harness_free_retry_minutes,
                            count,
                            count,
                        ),
                    )
                }
            }
        },
        actions = {
            AuraPrimaryButton(
                text = stringResource(R.string.harness_switch_provider),
                onClick = onSwitchProvider,
            )
            AuraSecondaryButton(
                text = stringResource(
                    if (notice.kind == HarnessFreeLimit.Kind.QUOTA) {
                        R.string.harness_free_wait
                    } else {
                        R.string.harness_free_wait_resume
                    },
                ),
                onClick = onWait,
            )
        },
    )
}
