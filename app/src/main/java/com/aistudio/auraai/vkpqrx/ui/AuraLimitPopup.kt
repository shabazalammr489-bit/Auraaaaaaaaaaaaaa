package Shabaz.aura.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton

/**
 * The single limit popup shown when all free fallback models are
 * rate-limited/quota-exhausted. Deliberately two actions only:
 *  - I'll Wait        -> closes; caller queues the message and retries the whole
 *                        fallback chain every 30s in the background.
 *  - Switch Provider  -> opens the Add Provider page; caller returns to chat.
 * It never mentions Harness or any internal model name.
 */
@Composable
fun AuraLimitPopup(
    onWait: () -> Unit,
    onSwitchProvider: () -> Unit,
) {
    AuraDialog(
        title = "Aura is temporarily unavailable",
        message = "Aura's free allowance is temporarily used up. Please wait for it to reset, or switch providers.",
        variant = AuraPopupVariant.WARNING,
        onDismissRequest = onWait,
        dialogTestTag = "aura_limit_dialog",
    ) {
        AuraPrimaryButton(
            text = "I'll Wait",
            onClick = onWait,
            modifier = Modifier.testTag("aura_limit_wait_button"),
        )
        AuraSecondaryButton(
            text = "Switch Provider",
            onClick = onSwitchProvider,
            modifier = Modifier.testTag("aura_limit_switch_provider_button"),
        )
    }
}
