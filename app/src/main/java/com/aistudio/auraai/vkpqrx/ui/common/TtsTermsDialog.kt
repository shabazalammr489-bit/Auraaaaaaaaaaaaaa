package Shabaz.aura.ai.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.audio.TtsError
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette

/**
 * Groq blocks a model until an organization admin accepts its terms. The API
 * error includes a direct console link, so the dialog hands the user straight
 * to it instead of showing an opaque 400.
 */
@Composable
internal fun TtsTermsDialog(error: TtsError, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val palette = LocalAuraPopupPalette.current
    val url = error.actionUrl ?: GROQ_MODELS_URL
    AuraDialog(
        title = stringResource(R.string.tts_terms_title),
        message = stringResource(R.string.tts_terms_body),
        variant = AuraPopupVariant.INFO,
        iconRes = R.drawable.ic_dialog_shield_check,
        onDismissRequest = onDismiss,
        dialogTestTag = "tts_terms_dialog",
        content = {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.secondarySurface,
                border = BorderStroke(1.dp, palette.subtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = error.message,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
            }
        },
        actions = {
            AuraPrimaryButton(
                text = stringResource(R.string.tts_terms_accept),
                onClick = {
                    runCatching { uriHandler.openUri(url) }
                    onDismiss()
                },
            )
            AuraSecondaryButton(
                text = stringResource(R.string.tts_terms_later),
                onClick = onDismiss,
            )
        },
    )
}

private const val GROQ_MODELS_URL = "https://console.groq.com/models"
