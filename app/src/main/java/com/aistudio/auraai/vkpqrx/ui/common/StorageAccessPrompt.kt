package Shabaz.aura.ai.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.env.StorageGate
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette

/**
 * Shown over any screen when a tool was stopped at shared storage. While it is
 * visible the stopped call waits, so granting lets the agent carry on by itself.
 */
@Composable
fun StorageAccessPrompt() {
    val request by StorageGate.request.collectAsStateWithLifecycle()
    val access = rememberStorageAccess()
    // Covers the return from Android's settings page and a grant made anywhere else in the app.
    LaunchedEffect(access.granted, request) { StorageGate.refresh() }
    val current = request ?: return
    val palette = LocalAuraPopupPalette.current
    AuraDialog(
        title = stringResource(R.string.storage_prompt_title),
        message = stringResource(R.string.storage_prompt_body),
        variant = AuraPopupVariant.WARNING,
        onDismissRequest = { StorageGate.decline() },
        dialogTestTag = "storage_access_dialog",
        content = {
            Surface(
                color = palette.secondarySurface,
                border = BorderStroke(1.dp, palette.subtleBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = current.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textPrimary,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Text(
                text = stringResource(R.string.storage_prompt_alternative),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
        },
        actions = {
            AuraPrimaryButton(
                text = stringResource(R.string.storage_prompt_grant),
                onClick = access.request,
            )
            AuraSecondaryButton(
                text = stringResource(R.string.storage_prompt_later),
                onClick = { StorageGate.decline() },
            )
        },
    )
}
