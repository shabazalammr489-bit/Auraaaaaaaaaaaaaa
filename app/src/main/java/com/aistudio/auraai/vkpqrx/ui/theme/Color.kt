package Shabaz.aura.ai.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Returns a high-contrast foreground color ([Color.White] or deep midnight ink)
 * for any filled accent surface, preventing washed-out white text on bright
 * Dark-Theme or custom accents.
 */
internal fun auraContrastOn(container: Color): Color =
    if (container.luminance() > 0.22f) Color(0xFF081420) else Color.White

/**
 * Centralized Aura AI Theme Token System.
 *
 * Light Theme (default for all users) and Dark Theme each have their own
 * independently tuned surface, border, divider, input, icon, and typography
 * contrast hierarchy so every screen remains crisp and accessible.
 */
@Immutable
data class AuraThemeTokens(
    val isDark: Boolean,
    val background: Color,
    val secondaryBackground: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val cyanAccent: Color,
    val border: Color,
    val divider: Color,
    val inputBackground: Color,
    val placeholder: Color,
    val iconColor: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
)

internal val AuraTokensLight = AuraThemeTokens(
    isDark = false,
    background = Color(0xFFFFFFFF),
    secondaryBackground = Color(0xFFF7F9FC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF05070A),
    textSecondary = Color(0xFF14181F),
    textTertiary = Color(0xFF232933),
    accent = Color(0xFF2563EB),
    cyanAccent = Color(0xFF0891B2),
    border = Color(0xFFCBD5E1),
    divider = Color(0xFFDDE3EC),
    inputBackground = Color(0xFFF8FAFC),
    placeholder = Color(0xFF333B48),
    iconColor = Color(0xFF0D1117),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    error = Color(0xFFDC2626),
)

internal val AuraTokensDark = AuraThemeTokens(
    isDark = true,
    background = Color(0xFF0B0F14),
    secondaryBackground = Color(0xFF111820),
    surface = Color(0xFF151D27),
    surfaceElevated = Color(0xFF1B2633),
    textPrimary = Color(0xFFF5F7FB),
    textSecondary = Color(0xFFC1CBD8),
    textTertiary = Color(0xFFA0AEC0),
    accent = Color(0xFF60A5FA),
    cyanAccent = Color(0xFF22D3EE),
    border = Color(0xFF2B3746),
    divider = Color(0xFF293443),
    inputBackground = Color(0xFF141D28),
    placeholder = Color(0xFF9AA9BB),
    iconColor = Color(0xFFC1CBD8),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    error = Color(0xFFF87171),
)

val LocalAuraThemeTokens = staticCompositionLocalOf { AuraTokensLight }

internal val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEBF2FF),
    onPrimaryContainer = Color(0xFF0B1F5C),
    secondary = Color(0xFF0891B2),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF082E47),
    tertiary = Color(0xFF1F2733),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEEF2F7),
    onTertiaryContainer = Color(0xFF05070A),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF5F0F0F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF05070A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF05070A),
    surfaceVariant = Color(0xFFF2F5FA),
    onSurfaceVariant = Color(0xFF14181F),
    outline = Color(0xFF3F4856),
    outlineVariant = Color(0xFFCBD5E1),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9FC),
    surfaceContainer = Color(0xFFF2F5FA),
    surfaceContainerHigh = Color(0xFFEAF0F6),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    inverseSurface = Color(0xFF111820),
    inverseOnSurface = Color(0xFFF5F7FB),
    inversePrimary = Color(0xFF93C5FD),
    scrim = Color(0xFF0B0F14),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF081A33),
    primaryContainer = Color(0xFF173256),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF042B35),
    secondaryContainer = Color(0xFF103847),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFA0AEC0),
    onTertiary = Color(0xFF111820),
    tertiaryContainer = Color(0xFF1B2633),
    onTertiaryContainer = Color(0xFFE2E8F0),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF45191F),
    onErrorContainer = Color(0xFFFECACA),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFF5F7FB),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFF5F7FB),
    surfaceVariant = Color(0xFF151D27),
    onSurfaceVariant = Color(0xFFC1CBD8),
    outline = Color(0xFF9AA9BB),
    outlineVariant = Color(0xFF2B3746),
    surfaceContainerLowest = Color(0xFF080B0F),
    surfaceContainerLow = Color(0xFF111820),
    surfaceContainer = Color(0xFF151D27),
    surfaceContainerHigh = Color(0xFF1B2633),
    surfaceContainerHighest = Color(0xFF223040),
    inverseSurface = Color(0xFFF5F7FB),
    inverseOnSurface = Color(0xFF172033),
    inversePrimary = Color(0xFF2563EB),
    scrim = Color(0xFF000000),
)

/**
 * AMOLED surfaces: true-black OLED backgrounds preserving high-contrast text,
 * borders, and accent tokens.
 */
internal fun ColorScheme.amoledSurfaces(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF151D27),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0E14),
    surfaceContainer = Color(0xFF10161F),
    surfaceContainerHigh = Color(0xFF161E29),
    surfaceContainerHighest = Color(0xFF1D2736),
    outlineVariant = Color(0xFF2B3746),
)

/**
 * Ensures Light/White theme foreground ink stays crisp dark-black across
 * all palettes, Material You dynamic schemes, and glass overlays.
 */
internal fun ColorScheme.crispLightInk(): ColorScheme = copy(
    onBackground = Color(0xFF05070A),
    onSurface = Color(0xFF05070A),
    onSurfaceVariant = Color(0xFF14181F),
    onPrimaryContainer = if (onPrimaryContainer.luminance() > 0.08f) lerp(onPrimaryContainer, Color(0xFF05070A), 0.65f) else onPrimaryContainer,
    onSecondaryContainer = if (onSecondaryContainer.luminance() > 0.08f) lerp(onSecondaryContainer, Color(0xFF05070A), 0.65f) else onSecondaryContainer,
    onTertiaryContainer = if (onTertiaryContainer.luminance() > 0.08f) lerp(onTertiaryContainer, Color(0xFF05070A), 0.65f) else onTertiaryContainer,
    outline = Color(0xFF3F4856),
    outlineVariant = if (outlineVariant.luminance() > 0.72f) Color(0xFFCBD5E1) else outlineVariant,
)

@Immutable
class StatusColors(val success: Color, val warning: Color)

internal val StatusLight = StatusColors(
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
)

internal val StatusDark = StatusColors(
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
)

val LocalStatusColors = staticCompositionLocalOf { StatusLight }

/**
 * Centralized semantic tokens for all Aura AI popups, dialogs, bottom sheets,
 * and toast notifications. Fully aligned with [AuraThemeTokens].
 */
@Immutable
data class AuraPopupPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val secondarySurface: Color,
    val primaryBlue: Color,
    val primaryBlueTint: Color,
    val cyanAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val subtleBorder: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val scrim: Color,
)

internal val AuraPopupLight = AuraPopupPalette(
    isDark = false,
    background = Color(0xFFF7F9FC),
    surface = Color(0xFFFFFFFF),
    secondarySurface = Color(0xFFF8FAFC),
    primaryBlue = Color(0xFF2563EB),
    primaryBlueTint = Color(0xFFEBF2FF),
    cyanAccent = Color(0xFF0891B2),
    textPrimary = Color(0xFF05070A),
    textSecondary = Color(0xFF14181F),
    textMuted = Color(0xFF232933),
    border = Color(0xFFCBD5E1),
    subtleBorder = Color(0xFFDDE3EC),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    error = Color(0xFFDC2626),
    scrim = Color(0xFF0B0F14).copy(alpha = 0.42f),
)

internal val AuraPopupDark = AuraPopupPalette(
    isDark = true,
    background = Color(0xFF0B0F14),
    surface = Color(0xFF151D27),
    secondarySurface = Color(0xFF141D28),
    primaryBlue = Color(0xFF60A5FA),
    primaryBlueTint = Color(0xFF60A5FA).copy(alpha = 0.18f),
    cyanAccent = Color(0xFF22D3EE),
    textPrimary = Color(0xFFF5F7FB),
    textSecondary = Color(0xFFC1CBD8),
    textMuted = Color(0xFFA0AEC0),
    border = Color(0xFF2B3746),
    subtleBorder = Color(0xFF293443),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    error = Color(0xFFF87171),
    scrim = Color(0xFF000000).copy(alpha = 0.68f),
)

val LocalAuraPopupPalette = staticCompositionLocalOf { AuraPopupLight }
