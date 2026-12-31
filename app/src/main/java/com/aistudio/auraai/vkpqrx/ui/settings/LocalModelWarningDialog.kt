package Shabaz.aura.ai.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import Shabaz.aura.ai.R
import Shabaz.aura.ai.local.LocalModelManager
import Shabaz.aura.ai.ui.common.AuraDialog
import Shabaz.aura.ai.ui.common.AuraPopupVariant
import Shabaz.aura.ai.ui.common.AuraPrimaryButton
import Shabaz.aura.ai.ui.common.AuraSecondaryButton
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette

@Composable
internal fun LocalModelWarningDialog(manager: LocalModelManager) {
    val warning by manager.consent.warning.collectAsStateWithLifecycle()
    val palette = LocalAuraPopupPalette.current
    warning?.let { request ->
        AuraDialog(
            title = request.title,
            variant = AuraPopupVariant.WARNING,
            centered = false,
            onDismissRequest = request::cancel,
            content = {
                request.messages.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                }
            },
            actions = {
                AuraPrimaryButton(
                    text = stringResource(R.string.settings_action_continue),
                    onClick = request::continueAnyway,
                )
                AuraSecondaryButton(
                    text = stringResource(R.string.settings_action_cancel),
                    onClick = request::cancel,
                )
            },
        )
    }
}
