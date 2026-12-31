package Shabaz.aura.ai.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.data.theme.BuiltInThemesCatalog
import Shabaz.aura.ai.data.theme.DEFAULT_THEME_ID
import Shabaz.aura.ai.data.theme.GlobalThemeArtworkStyle
import Shabaz.aura.ai.data.theme.GlobalThemeCardStyle
import Shabaz.aura.ai.data.theme.GlobalThemeColorSet
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.ThemeResolutionEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class GlobalThemeVisualStyle(
    val themeId: String,
    val themeName: String,
    val isDark: Boolean,
    val isGlobalThemeActive: Boolean,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val background: Color,
    val secondaryBackground: Color,
    val surface: Color,
    val cardSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val buttonBackground: Color,
    val buttonText: Color,
    val border: Color,
    val userBubble: Color,
    val userBubbleBorder: Color,
    val assistantSurface: Color,
    val navigationBackground: Color,
    val navigationSelected: Color,
    val inputBackground: Color,
    val inputText: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val cornerRadius: Dp,
    val cardElevation: Dp,
    val cardBorderWidth: Dp,
    val cardStyle: GlobalThemeCardStyle,
    val artworkStyle: GlobalThemeArtworkStyle,
    val gradientEnabled: Boolean,
    val gradientAngleDeg: Float,
    val decorativeIntensity: Float,
    val decorativeLabel: String,
) {
    companion object {
        val DefaultLight = BuiltInThemesCatalog.DEFAULT_AURA_THEME.toVisualStyle(dark = false, forceGlobalActive = false)
        val DefaultDark = BuiltInThemesCatalog.DEFAULT_AURA_THEME.toVisualStyle(dark = true, forceGlobalActive = false)
    }
}

val LocalGlobalThemeStyle = staticCompositionLocalOf { GlobalThemeVisualStyle.DefaultLight }

internal fun parseComposeColor(hex: String, fallback: Color): Color {
    val argb = ThemeResolutionEngine.parseArgbOrNull(hex) ?: return fallback
    return Color(argb.toInt())
}

fun GlobalThemeConfig.colorSetFor(dark: Boolean): GlobalThemeColorSet =
    if (dark) darkColors else lightColors

fun GlobalThemeConfig.isNonDefaultActive(): Boolean =
    id != DEFAULT_THEME_ID || version > 1 || isCustomSaved

fun GlobalThemeConfig.toVisualStyle(
    dark: Boolean,
    forceGlobalActive: Boolean = isNonDefaultActive(),
): GlobalThemeVisualStyle {
    val c = colorSetFor(dark)
    val fb = if (dark) AuraTokensDark else AuraTokensLight
    return GlobalThemeVisualStyle(
        themeId = id,
        themeName = name,
        isDark = dark,
        isGlobalThemeActive = forceGlobalActive,
        primary = parseComposeColor(c.primaryHex, fb.accent),
        secondary = parseComposeColor(c.secondaryHex, fb.cyanAccent),
        accent = parseComposeColor(c.accentHex, fb.accent),
        background = parseComposeColor(c.backgroundHex, fb.background),
        secondaryBackground = parseComposeColor(c.secondaryBackgroundHex, fb.secondaryBackground),
        surface = parseComposeColor(c.surfaceHex, fb.surface),
        cardSurface = parseComposeColor(c.cardSurfaceHex, fb.surfaceElevated),
        textPrimary = parseComposeColor(c.textPrimaryHex, fb.textPrimary),
        textSecondary = parseComposeColor(c.textSecondaryHex, fb.textSecondary),
        buttonBackground = parseComposeColor(c.buttonBackgroundHex, fb.accent),
        buttonText = parseComposeColor(c.buttonTextHex, auraContrastOn(fb.accent)),
        border = parseComposeColor(c.borderHex, fb.border),
        userBubble = parseComposeColor(c.userBubbleHex, if (dark) Color(0xFF162740) else Color(0xFFEBF2FF)),
        userBubbleBorder = parseComposeColor(c.userBubbleBorderHex, if (dark) Color(0xFF2B456B) else Color(0xFFBFDBFE)),
        assistantSurface = parseComposeColor(c.assistantSurfaceHex, fb.secondaryBackground),
        navigationBackground = parseComposeColor(c.navigationBackgroundHex, fb.surface),
        navigationSelected = parseComposeColor(c.navigationSelectedHex, fb.accent),
        inputBackground = parseComposeColor(c.inputBackgroundHex, fb.inputBackground),
        inputText = parseComposeColor(c.inputTextHex, fb.textPrimary),
        gradientStart = parseComposeColor(c.gradientStartHex, fb.background),
        gradientEnd = parseComposeColor(c.gradientEndHex, fb.secondaryBackground),
        cornerRadius = styling.cornerRadiusDp.coerceIn(4f, 32f).dp,
        cardElevation = styling.cardElevationDp.coerceIn(0f, 16f).dp,
        cardBorderWidth = styling.cardBorderWidthDp.coerceIn(0f, 4f).dp,
        cardStyle = styling.cardStyle,
        artworkStyle = styling.artworkStyle,
        gradientEnabled = styling.gradientEnabled,
        gradientAngleDeg = styling.gradientAngleDeg,
        decorativeIntensity = styling.decorativeIntensity.coerceIn(0f, 1f),
        decorativeLabel = styling.decorativeLabel,
    )
}

fun GlobalThemeConfig.toColorScheme(dark: Boolean): ColorScheme {
    val v = toVisualStyle(dark = dark, forceGlobalActive = true)
    return if (dark) {
        darkColorScheme(
            primary = v.primary,
            onPrimary = auraContrastOn(v.primary),
            primaryContainer = lerp(v.surface, v.primary, 0.24f),
            onPrimaryContainer = v.textPrimary,
            secondary = v.secondary,
            onSecondary = auraContrastOn(v.secondary),
            secondaryContainer = lerp(v.surface, v.secondary, 0.22f),
            onSecondaryContainer = v.textPrimary,
            tertiary = v.accent,
            onTertiary = auraContrastOn(v.accent),
            tertiaryContainer = lerp(v.surface, v.accent, 0.20f),
            onTertiaryContainer = v.textPrimary,
            background = v.background,
            onBackground = v.textPrimary,
            surface = v.surface,
            onSurface = v.textPrimary,
            surfaceVariant = v.secondaryBackground,
            onSurfaceVariant = v.textSecondary,
            outline = v.border,
            outlineVariant = v.border.copy(alpha = 0.72f),
            surfaceContainerLowest = v.background,
            surfaceContainerLow = v.secondaryBackground,
            surfaceContainer = v.surface,
            surfaceContainerHigh = v.cardSurface,
            surfaceContainerHighest = lerp(v.cardSurface, v.primary, 0.08f),
        )
    } else {
        lightColorScheme(
            primary = v.primary,
            onPrimary = auraContrastOn(v.primary),
            primaryContainer = lerp(Color.White, v.primary, 0.14f),
            onPrimaryContainer = v.textPrimary,
            secondary = v.secondary,
            onSecondary = auraContrastOn(v.secondary),
            secondaryContainer = lerp(Color.White, v.secondary, 0.14f),
            onSecondaryContainer = v.textPrimary,
            tertiary = v.accent,
            onTertiary = auraContrastOn(v.accent),
            tertiaryContainer = lerp(Color.White, v.accent, 0.14f),
            onTertiaryContainer = v.textPrimary,
            background = v.background,
            onBackground = v.textPrimary,
            surface = v.surface,
            onSurface = v.textPrimary,
            surfaceVariant = v.secondaryBackground,
            onSurfaceVariant = v.textSecondary,
            outline = v.border,
            outlineVariant = v.border.copy(alpha = 0.85f),
            surfaceContainerLowest = v.surface,
            surfaceContainerLow = v.secondaryBackground,
            surfaceContainer = v.cardSurface,
            surfaceContainerHigh = lerp(v.cardSurface, v.primary, 0.06f),
            surfaceContainerHighest = lerp(v.cardSurface, v.primary, 0.11f),
        )
    }
}

fun GlobalThemeConfig.toShapes(): Shapes {
    val base = styling.cornerRadiusDp.coerceIn(4f, 32f)
    return Shapes(
        extraSmall = RoundedCornerShape((base * 0.42f).coerceAtLeast(3f).dp),
        small = RoundedCornerShape((base * 0.60f).coerceAtLeast(4f).dp),
        medium = RoundedCornerShape(base.dp),
        large = RoundedCornerShape((base * 1.22f).coerceAtMost(32f).dp),
        extraLarge = RoundedCornerShape((base * 1.65f).coerceAtMost(36f).dp),
    )
}

/**
 * Renders an atmospheric, readable decorative backdrop behind app content or theme thumbnails
 * using the theme's gradient and [GlobalThemeArtworkStyle].
 */
@Composable
fun GlobalThemeArtworkBackdrop(
    style: GlobalThemeVisualStyle,
    modifier: Modifier = Modifier,
    alphaScale: Float = 1f,
) {
    val intensity = (style.decorativeIntensity * alphaScale).coerceIn(0f, 1f)
    Box(modifier = modifier) {
        if (style.gradientEnabled && intensity > 0.01f) {
            val angleRad = style.gradientAngleDeg * (PI / 180.0)
            val dx = cos(angleRad).toFloat()
            val dy = sin(angleRad).toFloat()
            val gradAlpha = (if (style.isDark) 0.42f else 0.50f) * intensity.coerceAtLeast(0.25f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                style.gradientStart.copy(alpha = gradAlpha),
                                style.background.copy(alpha = 0f),
                                style.gradientEnd.copy(alpha = gradAlpha * 0.85f),
                            ),
                            start = Offset.Zero,
                            end = Offset(
                                1000f * (0.5f + 0.5f * dx),
                                1000f * (0.5f + 0.5f * dy),
                            ),
                        ),
                    ),
            )
        }
        if (style.artworkStyle != GlobalThemeArtworkStyle.NONE && intensity > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawThemeArtworkMotif(
                    artwork = style.artworkStyle,
                    primary = style.primary,
                    secondary = style.secondary,
                    accent = style.accent,
                    alpha = (if (style.isDark) 0.20f else 0.16f) * intensity,
                )
            }
        }
    }
}

internal fun DrawScope.drawThemeArtworkMotif(
    artwork: GlobalThemeArtworkStyle,
    primary: Color,
    secondary: Color,
    accent: Color,
    alpha: Float,
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    when (artwork) {
        GlobalThemeArtworkStyle.NONE -> Unit
        GlobalThemeArtworkStyle.AURORA_MESH -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = alpha * 1.4f), Color.Transparent),
                    center = Offset(w * 0.82f, h * 0.16f),
                    radius = w * 0.55f,
                ),
                center = Offset(w * 0.82f, h * 0.16f),
                radius = w * 0.55f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = alpha * 1.2f), Color.Transparent),
                    center = Offset(w * 0.14f, h * 0.86f),
                    radius = w * 0.50f,
                ),
                center = Offset(w * 0.14f, h * 0.86f),
                radius = w * 0.50f,
            )
        }
        GlobalThemeArtworkStyle.SNOWFALL -> {
            val flakes = listOf(
                0.15f to 0.12f, 0.35f to 0.08f, 0.72f to 0.15f, 0.88f to 0.24f,
                0.22f to 0.38f, 0.62f to 0.42f, 0.85f to 0.62f, 0.18f to 0.76f,
                0.52f to 0.84f, 0.78f to 0.89f,
            )
            flakes.forEachIndexed { idx, (fx, fy) ->
                val cx = w * fx
                val cy = h * fy
                val r = (6f + (idx % 3) * 4f)
                drawCircle(primary.copy(alpha = alpha * 0.9f), radius = r * 0.4f, center = Offset(cx, cy))
                for (arm in 0 until 3) {
                    val a = arm * (PI / 3.0)
                    val dx = cos(a).toFloat() * r
                    val dy = sin(a).toFloat() * r
                    drawLine(
                        color = secondary.copy(alpha = alpha * 0.85f),
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy),
                        strokeWidth = 1.6f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        GlobalThemeArtworkStyle.BLOSSOM -> {
            val petals = listOf(0.84f to 0.14f, 0.18f to 0.22f, 0.76f to 0.66f, 0.28f to 0.82f)
            petals.forEachIndexed { idx, (px, py) ->
                val cx = w * px
                val cy = h * py
                val r = 18f + (idx % 2) * 8f
                for (p in 0 until 5) {
                    val angle = p * (2.0 * PI / 5.0)
                    drawCircle(
                        color = (if (idx % 2 == 0) secondary else primary).copy(alpha = alpha * 0.85f),
                        radius = r * 0.38f,
                        center = Offset(cx + cos(angle).toFloat() * r * 0.45f, cy + sin(angle).toFloat() * r * 0.45f),
                    )
                }
                drawCircle(accent.copy(alpha = alpha), radius = r * 0.2f, center = Offset(cx, cy))
            }
        }
        GlobalThemeArtworkStyle.LANTERN_GLOW -> {
            val orbs = listOf(0.18f to 0.16f, 0.84f to 0.18f, 0.50f to 0.12f, 0.12f to 0.86f, 0.88f to 0.82f)
            orbs.forEachIndexed { idx, (ox, oy) ->
                val c = Offset(w * ox, h * oy)
                val rad = w * (0.20f + (idx % 2) * 0.08f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = alpha * 1.5f), primary.copy(alpha = alpha * 0.4f), Color.Transparent),
                        center = c,
                        radius = rad,
                    ),
                    center = c,
                    radius = rad,
                )
            }
        }
        GlobalThemeArtworkStyle.CONFETTI -> {
            val pieces = listOf(
                0.12f to 0.14f, 0.28f to 0.20f, 0.72f to 0.12f, 0.88f to 0.22f,
                0.16f to 0.74f, 0.42f to 0.86f, 0.68f to 0.78f, 0.86f to 0.88f,
            )
            pieces.forEachIndexed { i, (px, py) ->
                val col = when (i % 3) {
                    0 -> primary
                    1 -> secondary
                    else -> accent
                }.copy(alpha = alpha * 1.15f)
                drawRect(
                    color = col,
                    topLeft = Offset(w * px, h * py),
                    size = Size(12f + (i % 3) * 4f, 6f),
                )
            }
        }
        GlobalThemeArtworkStyle.FIREWORKS -> {
            val bursts = listOf(0.82f to 0.16f, 0.20f to 0.24f, 0.78f to 0.82f)
            bursts.forEachIndexed { bIdx, (bx, by) ->
                val cx = w * bx
                val cy = h * by
                val r = minOf(w, h) * (0.14f + bIdx * 0.02f)
                val col = if (bIdx % 2 == 0) secondary else accent
                for (ray in 0 until 10) {
                    val a = ray * (2.0 * PI / 10.0)
                    drawLine(
                        color = col.copy(alpha = alpha * 1.1f),
                        start = Offset(cx + cos(a).toFloat() * r * 0.2f, cy + sin(a).toFloat() * r * 0.2f),
                        end = Offset(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        GlobalThemeArtworkStyle.TRI_COLOR -> {
            val pathTop = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h * 0.06f)
                cubicTo(w * 0.65f, h * 0.10f, w * 0.35f, h * 0.02f, 0f, h * 0.07f)
                close()
            }
            drawPath(pathTop, primary.copy(alpha = alpha * 1.25f))
            val pathBottom = Path().apply {
                moveTo(0f, h)
                lineTo(w, h)
                lineTo(w, h * 0.93f)
                cubicTo(w * 0.65f, h * 0.89f, w * 0.35f, h * 0.97f, 0f, h * 0.92f)
                close()
            }
            drawPath(pathBottom, secondary.copy(alpha = alpha * 1.25f))
        }
        GlobalThemeArtworkStyle.RANGOLI -> {
            val corners = listOf(w to 0f, 0f to h)
            corners.forEachIndexed { idx, (cx, cy) ->
                val baseR = minOf(w, h) * 0.26f
                listOf(1f, 0.72f, 0.45f).forEachIndexed { ring, scale ->
                    drawCircle(
                        color = (if ((ring + idx) % 2 == 0) primary else accent).copy(alpha = alpha),
                        radius = baseR * scale,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.2f),
                    )
                }
            }
        }
        GlobalThemeArtworkStyle.HEARTS -> {
            val spots = listOf(0.84f to 0.15f, 0.16f to 0.22f, 0.80f to 0.80f)
            spots.forEachIndexed { idx, (sx, sy) ->
                val cx = w * sx
                val cy = h * sy
                val r = 10f + idx * 3f
                val col = (if (idx % 2 == 0) primary else secondary).copy(alpha = alpha * 0.95f)
                drawCircle(col, r * 0.55f, Offset(cx - r * 0.42f, cy - r * 0.2f))
                drawCircle(col, r * 0.55f, Offset(cx + r * 0.42f, cy - r * 0.2f))
                val p = Path().apply {
                    moveTo(cx - r * 0.92f, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx + r * 0.92f, cy)
                    close()
                }
                drawPath(p, col)
            }
        }
        GlobalThemeArtworkStyle.WAVES -> {
            for (band in 0 until 3) {
                val baseY = h * (0.78f + band * 0.06f)
                val path = Path().apply {
                    moveTo(0f, baseY)
                    cubicTo(w * 0.3f, baseY - 28f, w * 0.7f, baseY + 28f, w, baseY - 12f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                val col = if (band % 2 == 0) primary else secondary
                drawPath(path, col.copy(alpha = alpha * 0.55f))
            }
        }
        GlobalThemeArtworkStyle.AUTUMN_LEAVES -> {
            val leaves = listOf(0.18f to 0.14f, 0.82f to 0.20f, 0.22f to 0.78f, 0.86f to 0.86f)
            leaves.forEachIndexed { idx, (lx, ly) ->
                val cx = w * lx
                val cy = h * ly
                val p = Path().apply {
                    moveTo(cx, cy - 14f)
                    lineTo(cx + 10f, cy)
                    lineTo(cx, cy + 14f)
                    lineTo(cx - 10f, cy)
                    close()
                }
                drawPath(p, (if (idx % 2 == 0) primary else secondary).copy(alpha = alpha))
            }
        }
        GlobalThemeArtworkStyle.STARLIGHT -> {
            val stars = listOf(
                0.15f to 0.12f, 0.45f to 0.09f, 0.78f to 0.15f,
                0.24f to 0.30f, 0.86f to 0.42f, 0.14f to 0.82f, 0.76f to 0.86f,
            )
            stars.forEachIndexed { i, (sx, sy) ->
                val cx = w * sx
                val cy = h * sy
                val r = 7f + (i % 3) * 3f
                val col = (if (i % 2 == 0) secondary else accent).copy(alpha = alpha * 1.1f)
                drawLine(col, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 1.8f, cap = StrokeCap.Round)
                drawLine(col, Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 1.8f, cap = StrokeCap.Round)
            }
            // Delicate crescent ring
            drawCircle(
                color = primary.copy(alpha = alpha * 0.65f),
                radius = minOf(w, h) * 0.12f,
                center = Offset(w * 0.85f, h * 0.14f),
                style = Stroke(width = 2f),
            )
        }
    }
}
