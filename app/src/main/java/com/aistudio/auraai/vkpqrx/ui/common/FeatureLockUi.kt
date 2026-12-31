package Shabaz.aura.ai.ui.common

import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.FeatureId
import Shabaz.aura.ai.data.FeatureLockEntry
import Shabaz.aura.ai.data.FeatureLockPrompt
import Shabaz.aura.ai.data.FeatureLockReason
import Shabaz.aura.ai.data.FeatureLocks
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
private fun rememberLockAccent(reason: FeatureLockReason): Color {
    val palette = LocalAuraPopupPalette.current
    return when (reason) {
        FeatureLockReason.DEVELOPMENT -> palette.cyanAccent
        FeatureLockReason.MAINTENANCE -> palette.warning
        FeatureLockReason.RESTRICTED -> palette.error
        FeatureLockReason.UNAVAILABLE -> palette.textSecondary
    }
}

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/** Observes a single [FeatureId] from the centralized real-time lock stream. */
@Composable
fun rememberFeatureLock(feature: FeatureId?): FeatureLockEntry? {
    val entries by FeatureLocks.entries.collectAsStateWithLifecycle()
    return feature?.let { entries[it.key] }?.takeIf { it.locked }
}

/** Restrained vector lock-keyhole indicator used beside locked feature entries. */
@Composable
fun LockedFeatureIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Icon(
        painter = painterResource(R.drawable.ic_lock_keyhole),
        contentDescription = stringResource(R.string.feature_lock_cd),
        tint = tint,
        modifier = modifier.size(size),
    )
}

/** Localized label for a [FeatureLockReason]. */
@Composable
fun featureLockReasonLabel(reason: FeatureLockReason): String = when (reason) {
    FeatureLockReason.DEVELOPMENT -> stringResource(R.string.feature_lock_label_development)
    FeatureLockReason.UNAVAILABLE -> stringResource(R.string.feature_lock_label_unavailable)
    FeatureLockReason.MAINTENANCE -> stringResource(R.string.feature_lock_label_maintenance)
    FeatureLockReason.RESTRICTED -> stringResource(R.string.feature_lock_label_restricted)
}

/**
 * Centered blocked-state panel rendered when a locked route is somehow still on
 * screen (for example on desktop split-pane default selection).
 */
@Composable
fun LockedFeatureScreenPlaceholder(
    feature: FeatureId,
    entry: FeatureLockEntry?,
    modifier: Modifier = Modifier,
) {
    val reason = entry?.reason ?: FeatureLockReason.UNAVAILABLE
    val palette = LocalAuraPopupPalette.current
    val accent = rememberLockAccent(reason)
    val message = entry?.resolvedMessage() ?: reason.defaultMessage
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feature_lock_placeholder"),
            shape = RoundedCornerShape(24.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (palette.isDark) 0.14f else 0.11f))
                        .border(1.dp, accent.copy(alpha = if (palette.isDark) 0.28f else 0.22f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lock_keyhole),
                        contentDescription = stringResource(R.string.feature_lock_cd),
                        tint = accent,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Text(
                    text = entry?.resolvedTitle() ?: reason.defaultTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Global host mounted at the app root so tapping ANY locked feature anywhere
 * (or getting locked mid-session) displays the Aura AI unavailable dialog.
 */
@Composable
fun FeatureLockDialogHost() {
    val prompt by FeatureLocks.blockedPrompt.collectAsStateWithLifecycle()
    val current = prompt ?: return
    FeatureLockDialog(
        prompt = current,
        onDismiss = { FeatureLocks.dismissPrompt() },
    )
}

@Composable
fun FeatureLockDialog(
    prompt: FeatureLockPrompt,
    onDismiss: () -> Unit,
) {
    val accent = rememberLockAccent(prompt.reason)
    AuraDialog(
        title = prompt.title,
        subtitle = prompt.featureTitle.takeIf { it.isNotBlank() },
        message = prompt.message,
        variant = AuraPopupVariant.FEATURE_UNAVAILABLE,
        iconRes = R.drawable.ic_lock_keyhole,
        accentOverride = accent,
        onDismissRequest = onDismiss,
        dialogTestTag = "feature_lock_dialog",
    ) {
        AuraPrimaryButton(
            text = stringResource(R.string.feature_lock_close),
            onClick = onDismiss,
            modifier = Modifier.testTag("feature_lock_close_button"),
        )
    }
}
