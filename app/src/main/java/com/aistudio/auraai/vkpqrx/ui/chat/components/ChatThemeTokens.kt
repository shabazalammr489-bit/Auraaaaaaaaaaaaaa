package Shabaz.aura.ai.ui.chat.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import Shabaz.aura.ai.ui.theme.LocalStatusColors

/**
 * Centralized color tokens for the Aura AI ChatView.
 * Uses the refined midnight-slate and electric-blue palette in dark mode while
 * gracefully adapting to light theme schemes without altering the rest of the app.
 */
@Immutable
internal data class AuraChatPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val secondarySurface: Color,
    val elevatedSurface: Color,
    val primaryBlue: Color,
    val cyanAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val divider: Color,
    val userBubble: Color,
    val userBubbleBorder: Color,
    val blueTint: Color,
    val cyanTint: Color,
    val success: Color,
    val successTint: Color,
    val error: Color,
    val errorTint: Color,
)

@Composable
internal fun rememberAuraChatPalette(): AuraChatPalette {
    val tokens = Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current
    val global = Shabaz.aura.ai.ui.theme.LocalGlobalThemeStyle.current
    return remember(tokens, global) {
        if (global.isGlobalThemeActive) {
            AuraChatPalette(
                isDark = tokens.isDark,
                background = tokens.background,
                surface = global.assistantSurface,
                secondarySurface = global.cardSurface,
                elevatedSurface = global.cardSurface,
                primaryBlue = global.primary,
                cyanAccent = global.secondary,
                textPrimary = global.textPrimary,
                textSecondary = global.textSecondary,
                textMuted = global.textSecondary.copy(alpha = 0.78f),
                border = global.border,
                divider = global.border.copy(alpha = 0.7f),
                userBubble = global.userBubble,
                userBubbleBorder = global.userBubbleBorder,
                blueTint = global.primary.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
                cyanTint = global.secondary.copy(alpha = if (tokens.isDark) 0.14f else 0.12f),
                success = tokens.success,
                successTint = tokens.success.copy(alpha = if (tokens.isDark) 0.14f else 0.12f),
                error = tokens.error,
                errorTint = tokens.error.copy(alpha = if (tokens.isDark) 0.15f else 0.12f),
            )
        } else if (tokens.isDark) {
            AuraChatPalette(
                isDark = true,
                background = tokens.background,
                surface = tokens.secondaryBackground,
                secondarySurface = tokens.surface,
                elevatedSurface = tokens.surfaceElevated,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                divider = tokens.divider,
                userBubble = Color(0xFF162740),
                userBubbleBorder = Color(0xFF2B456B),
                blueTint = tokens.accent.copy(alpha = 0.16f),
                cyanTint = tokens.cyanAccent.copy(alpha = 0.14f),
                success = tokens.success,
                successTint = tokens.success.copy(alpha = 0.14f),
                error = tokens.error,
                errorTint = tokens.error.copy(alpha = 0.15f),
            )
        } else {
            AuraChatPalette(
                isDark = false,
                background = tokens.secondaryBackground,
                surface = tokens.surface,
                secondarySurface = tokens.inputBackground,
                elevatedSurface = tokens.surfaceElevated,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                divider = tokens.divider,
                userBubble = Color(0xFFEBF2FF),
                userBubbleBorder = Color(0xFFBFDBFE),
                blueTint = tokens.accent.copy(alpha = 0.10f),
                cyanTint = tokens.cyanAccent.copy(alpha = 0.12f),
                success = tokens.success,
                successTint = tokens.success.copy(alpha = 0.12f),
                error = tokens.error,
                errorTint = Color(0xFFFEE2E2),
            )
        }
    }
}
