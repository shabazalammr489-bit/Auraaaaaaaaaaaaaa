package Shabaz.aura.ai.ui.common

import Shabaz.aura.ai.R
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Semantic variants for Aura AI's unified popup and dialog system.
 */
enum class AuraPopupVariant {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
    CONFIRMATION,
    FEATURE_UNAVAILABLE,
    AUTHENTICATION,
    CUSTOM,
}

/**
 * Semantic kinds for Aura AI toast / snackbar banners.
 */
enum class AuraToastKind {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
    LOADING,
}

@Immutable
data class AuraPopupAccent(
    val tint: Color,
    val containerFill: Color,
    val borderStroke: Color,
    @DrawableRes val defaultIconRes: Int,
)

@Composable
fun rememberAuraPopupAccent(
    variant: AuraPopupVariant,
    accentOverride: Color? = null,
    @DrawableRes iconResOverride: Int? = null,
): AuraPopupAccent {
    val palette = LocalAuraPopupPalette.current
    val baseColor = accentOverride ?: when (variant) {
        AuraPopupVariant.INFO -> palette.primaryBlue
        AuraPopupVariant.SUCCESS -> palette.success
        AuraPopupVariant.WARNING -> palette.warning
        AuraPopupVariant.ERROR -> palette.error
        AuraPopupVariant.CONFIRMATION -> palette.primaryBlue
        AuraPopupVariant.FEATURE_UNAVAILABLE -> palette.cyanAccent
        AuraPopupVariant.AUTHENTICATION -> palette.primaryBlue
        AuraPopupVariant.CUSTOM -> palette.primaryBlue
    }
    val iconRes = iconResOverride ?: when (variant) {
        AuraPopupVariant.INFO -> R.drawable.ic_dialog_info
        AuraPopupVariant.SUCCESS -> R.drawable.ic_dialog_success
        AuraPopupVariant.WARNING -> R.drawable.ic_dialog_warning
        AuraPopupVariant.ERROR -> R.drawable.ic_dialog_error
        AuraPopupVariant.CONFIRMATION -> R.drawable.ic_dialog_help
        AuraPopupVariant.FEATURE_UNAVAILABLE -> R.drawable.ic_lock_keyhole
        AuraPopupVariant.AUTHENTICATION -> R.drawable.ic_dialog_shield_check
        AuraPopupVariant.CUSTOM -> R.drawable.ic_dialog_info
    }
    return remember(baseColor, palette.isDark, iconRes) {
        AuraPopupAccent(
            tint = baseColor,
            containerFill = baseColor.copy(alpha = if (palette.isDark) 0.15f else 0.11f),
            borderStroke = baseColor.copy(alpha = if (palette.isDark) 0.30f else 0.22f),
            defaultIconRes = iconRes,
        )
    }
}

/**
 * Reusable Aura AI modal dialog following the unified Light & Dark design system:
 * rounded 24.dp surface, crisp border, tinted vector icon badge, readable
 * scrollable body, optional close icon, accessible >= 48.dp actions, and
 * reduced-motion-safe entrance animation.
 */
@Composable
fun AuraDialog(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AuraPopupVariant = AuraPopupVariant.INFO,
    message: String? = null,
    subtitle: String? = null,
    @DrawableRes iconRes: Int? = null,
    showIcon: Boolean = variant != AuraPopupVariant.CUSTOM || iconRes != null,
    accentOverride: Color? = null,
    centered: Boolean = true,
    showCloseButton: Boolean = false,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    scrollableBody: Boolean = true,
    dialogTestTag: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val accent = rememberAuraPopupAccent(variant, accentOverride, iconRes)
    val reduceMotion = rememberReduceMotion()
    var visible by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) visible = true
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            usePlatformDefaultWidth = false,
        ),
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
            exit = if (reduceMotion) fadeOut(tween(0)) else fadeOut(tween(120)),
        ) {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .widthIn(max = 420.dp)
                    .let { if (dialogTestTag != null) it.testTag(dialogTestTag) else it },
                shape = RoundedCornerShape(24.dp),
                color = palette.surface,
                contentColor = palette.textPrimary,
                border = BorderStroke(1.dp, palette.border),
                tonalElevation = 0.dp,
                shadowElevation = if (palette.isDark) 0.dp else 10.dp,
            ) {
                Box(Modifier.fillMaxWidth()) {
                    if (showCloseButton) {
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .testTag("aura_dialog_close_icon"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dialog_close),
                                contentDescription = stringResource(R.string.settings_action_close),
                                tint = palette.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                top = if (showCloseButton && !centered) 20.dp else 24.dp,
                                bottom = 22.dp,
                            ),
                        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        if (showIcon) {
                            if (centered) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(accent.containerFill)
                                        .border(1.dp, accent.borderStroke, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(accent.defaultIconRes),
                                        contentDescription = null,
                                        tint = accent.tint,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = if (showCloseButton) 36.dp else 0.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(accent.containerFill)
                                            .border(1.dp, accent.borderStroke, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(accent.defaultIconRes),
                                            contentDescription = null,
                                            tint = accent.tint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary,
                                        )
                                        if (!subtitle.isNullOrBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.tint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (centered || !showIcon) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent.tint,
                                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        if (!message.isNullOrBlank() || content != null) {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp)
                                    .let { if (scrollableBody) it.verticalScroll(rememberScrollState()) else it },
                                horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (!message.isNullOrBlank()) {
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textSecondary,
                                        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                content?.invoke(this)
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            content = actions,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AuraPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val palette = LocalAuraPopupPalette.current
    val tokens = LocalAuraThemeTokens.current
    val resolvedContainer = containerColor ?: palette.primaryBlue
    val resolvedContent = contentColor ?: auraContrastOn(resolvedContainer)
    Button(
        onClick = { if (!loading) onClick() },
        enabled = enabled && !loading,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = resolvedContainer,
            contentColor = resolvedContent,
            disabledContainerColor = if (tokens.isDark) Color(0xFF1F2A38) else Color(0xFFE2E8F0),
            disabledContentColor = palette.textMuted,
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = resolvedContent,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun AuraSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalAuraPopupPalette.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (enabled) palette.border else palette.subtleBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = palette.secondarySurface,
            contentColor = palette.textPrimary,
            disabledContainerColor = palette.secondarySurface.copy(alpha = 0.6f),
            disabledContentColor = palette.textMuted,
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun AuraDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val palette = LocalAuraPopupPalette.current
    AuraPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        loading = loading,
        containerColor = palette.error,
        contentColor = auraContrastOn(palette.error),
    )
}

/**
 * Unified Aura AI toast / snackbar surface with semantic SVG status icon,
 * hairline border, crisp theme colors, and optional action button.
 */
@Composable
fun AuraSnackbarBanner(
    data: SnackbarData,
    modifier: Modifier = Modifier,
    kind: AuraToastKind = inferAuraToastKind(data.visuals.message),
) {
    val palette = LocalAuraPopupPalette.current
    val accent = when (kind) {
        AuraToastKind.INFO -> palette.primaryBlue
        AuraToastKind.SUCCESS -> palette.success
        AuraToastKind.WARNING -> palette.warning
        AuraToastKind.ERROR -> palette.error
        AuraToastKind.LOADING -> palette.cyanAccent
    }
    val iconRes = when (kind) {
        AuraToastKind.INFO -> R.drawable.ic_dialog_info
        AuraToastKind.SUCCESS -> R.drawable.ic_dialog_success
        AuraToastKind.WARNING -> R.drawable.ic_dialog_warning
        AuraToastKind.ERROR -> R.drawable.ic_dialog_error
        AuraToastKind.LOADING -> R.drawable.ic_dialog_info
    }
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, accent.copy(alpha = if (palette.isDark) 0.40f else 0.28f)),
        shadowElevation = if (palette.isDark) 2.dp else 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (kind == AuraToastKind.LOADING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = accent,
                    )
                } else {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            data.visuals.actionLabel?.let { actionLabel ->
                TextButton(
                    onClick = { data.performAction() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryBlue,
                    )
                }
            }
        }
    }
}

internal fun inferAuraToastKind(message: String): AuraToastKind {
    val lower = message.lowercase()
    return when {
        listOf("error", "failed", "could not", "unable", "denied", "invalid", "unavailable").any { it in lower } ->
            AuraToastKind.ERROR
        listOf("warning", "limit", "retry", "offline", "missing", "caution").any { it in lower } ->
            AuraToastKind.WARNING
        listOf("saved", "copied", "updated", "connected", "deleted", "unlocked", "locked", "success", "restored", "done", "sent").any { it in lower } ->
            AuraToastKind.SUCCESS
        else -> AuraToastKind.INFO
    }
}
