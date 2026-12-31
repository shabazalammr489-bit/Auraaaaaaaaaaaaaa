package Shabaz.aura.ai.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import Shabaz.aura.ai.data.ProgressBarStyle
import Shabaz.aura.ai.data.ThemeMode
import Shabaz.aura.ai.data.ThemePalette

val LocalProgressBarStyle = staticCompositionLocalOf { ProgressBarStyle.SQUIGGLY }

/** Chat density, line spacing and side margin from Appearance settings. */
val LocalChatLayout = androidx.compose.runtime.compositionLocalOf { Shabaz.aura.ai.data.ChatLayoutStyle() }

/**
 * Aura AI theme: defaults to Light Theme with Aura's soft slate & crisp white
 * palette while keeping Dark Mode, AMOLED, System, and custom palettes working
 * immediately without restarting the app.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HarnessTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    dynamicColor: Boolean = false,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.SQUIGGLY,
    colorPalette: ThemePalette = ThemePalette.BLUE,
    customPalette: Shabaz.aura.ai.data.CustomThemePalette? = null,
    canvasSeed: Long? = null,
    glassEnabled: Boolean = false,
    liquidGlass: Boolean = false,
    glassTransparency: Float = .5f,
    motionBlurEnabled: Boolean = false,
    motionBlurIntensity: Float = .5f,
    chatLayout: Shabaz.aura.ai.data.ChatLayoutStyle = Shabaz.aura.ai.data.ChatLayoutStyle(),
    globalTheme: Shabaz.aura.ai.data.theme.GlobalThemeConfig? = null,
    updateSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val context = LocalContext.current
    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    val globalActive = globalTheme?.isNonDefaultActive() == true
    val globalVisualStyle = remember(globalTheme, dark, globalActive) {
        globalTheme?.toVisualStyle(dark = dark, forceGlobalActive = globalActive)
            ?: if (dark) GlobalThemeVisualStyle.DefaultDark else GlobalThemeVisualStyle.DefaultLight
    }

    val personal = remember(customPalette, canvasSeed, dark, globalActive) {
        when {
            globalActive -> null
            canvasSeed != null -> canvasColorScheme(canvasSeed, dark)
            customPalette != null -> customPalette.colorScheme(dark)
            else -> null
        }
    }
    val base = when {
        globalActive -> globalTheme!!.toColorScheme(dark)
        personal != null -> personal
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> colorPalette.colorScheme(dark)
    }
    val colorScheme = when {
        themeMode == ThemeMode.AMOLED -> base.amoledSurfaces()
        !dark && !globalActive -> base.crispLightInk()
        else -> base
    }
    val glass = HarnessGlassStyle(
        HarnessGlassMode.resolve(
            glassEnabled && Shabaz.aura.ai.data.FeatureAvailability.HARNESS_GLASS,
            liquidGlass,
            Build.VERSION.SDK_INT,
        ),
        colorScheme.surface,
        glassTransparency,
    )
    val baseTokens = if (dark) AuraTokensDark else AuraTokensLight
    val auraTokens = remember(dark, themeMode, colorScheme, personal, dynamicColor, globalActive, globalVisualStyle) {
        when {
            globalActive -> baseTokens.copy(
                background = if (themeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color.Black else globalVisualStyle.background,
                secondaryBackground = globalVisualStyle.secondaryBackground,
                surface = if (themeMode == ThemeMode.AMOLED) colorScheme.surfaceContainer else globalVisualStyle.surface,
                surfaceElevated = globalVisualStyle.cardSurface,
                textPrimary = globalVisualStyle.textPrimary,
                textSecondary = globalVisualStyle.textSecondary,
                textTertiary = globalVisualStyle.textSecondary.copy(alpha = 0.80f),
                accent = globalVisualStyle.primary,
                cyanAccent = globalVisualStyle.secondary,
                border = globalVisualStyle.border,
                divider = globalVisualStyle.border.copy(alpha = 0.72f),
                inputBackground = globalVisualStyle.inputBackground,
                placeholder = globalVisualStyle.textSecondary.copy(alpha = 0.72f),
                iconColor = globalVisualStyle.textSecondary,
                error = colorScheme.error,
            )
            personal == null && !dynamicColor && colorPalette == ThemePalette.BLUE && themeMode != ThemeMode.AMOLED ->
                baseTokens
            else -> baseTokens.copy(
                background = colorScheme.background,
                secondaryBackground = colorScheme.surfaceContainerLow,
                surface = if (dark) colorScheme.surfaceContainer else colorScheme.surfaceContainerLowest,
                surfaceElevated = if (dark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow,
                textPrimary = if (dark) colorScheme.onSurface else AuraTokensLight.textPrimary,
                textSecondary = if (dark) colorScheme.onSurfaceVariant else AuraTokensLight.textSecondary,
                textTertiary = if (dark) colorScheme.onSurfaceVariant else AuraTokensLight.textTertiary,
                accent = colorScheme.primary,
                cyanAccent = colorScheme.secondary,
                border = colorScheme.outlineVariant,
                divider = colorScheme.outlineVariant,
                inputBackground = if (dark) colorScheme.surfaceContainerLow else colorScheme.surfaceContainer,
                placeholder = if (dark) colorScheme.onSurfaceVariant else AuraTokensLight.placeholder,
                iconColor = if (dark) colorScheme.onSurfaceVariant else AuraTokensLight.iconColor,
                error = colorScheme.error,
            )
        }
    }
    val popupPalette = remember(dark, themeMode, colorScheme, personal, dynamicColor, auraTokens, globalActive) {
        val basePopup = if (dark) AuraPopupDark else AuraPopupLight
        if (!globalActive && personal == null && !dynamicColor && colorPalette == ThemePalette.BLUE && themeMode != ThemeMode.AMOLED) {
            basePopup
        } else {
            basePopup.copy(
                background = auraTokens.secondaryBackground,
                surface = auraTokens.surfaceElevated,
                secondarySurface = auraTokens.inputBackground,
                primaryBlue = auraTokens.accent,
                primaryBlueTint = auraTokens.accent.copy(alpha = if (dark) 0.18f else 0.12f),
                cyanAccent = auraTokens.cyanAccent,
                textPrimary = auraTokens.textPrimary,
                textSecondary = auraTokens.textSecondary,
                textMuted = auraTokens.textTertiary,
                border = auraTokens.border,
                subtleBorder = auraTokens.divider,
                error = auraTokens.error,
            )
        }
    }
    val resolvedShapes = remember(globalActive, globalTheme) {
        if (globalActive) globalTheme!!.toShapes() else HarnessShapes
    }

    CompositionLocalProvider(
        LocalStatusColors provides (if (dark) StatusDark else StatusLight),
        LocalAuraThemeTokens provides auraTokens,
        LocalAuraPopupPalette provides popupPalette,
        LocalGlobalThemeStyle provides globalVisualStyle,
        LocalProgressBarStyle provides progressBarStyle,
        LocalChatLayout provides chatLayout,
        LocalMotionBlur provides MotionBlurStyle(motionBlurEnabled, motionBlurIntensity),
    ) {
        MaterialTheme(
            colorScheme = if (glass.mode == HarnessGlassMode.OFF) colorScheme else colorScheme.copy(
                background = androidx.compose.ui.graphics.Color.Transparent,
                surface = androidx.compose.ui.graphics.Color.Transparent,
            ),
            typography = HarnessTypography,
            shapes = resolvedShapes,
            motionScheme = MotionScheme.standard(),
            content = {
                HarnessGlassRoot(glass) {
                    if (globalVisualStyle.isGlobalThemeActive &&
                        (globalVisualStyle.gradientEnabled || globalVisualStyle.artworkStyle != Shabaz.aura.ai.data.theme.GlobalThemeArtworkStyle.NONE)
                    ) {
                        androidx.compose.foundation.layout.Box {
                            GlobalThemeArtworkBackdrop(
                                style = globalVisualStyle,
                                modifier = androidx.compose.ui.Modifier.matchParentSize(),
                            )
                            content()
                        }
                    } else {
                        content()
                    }
                }
            },
        )
    }
}
