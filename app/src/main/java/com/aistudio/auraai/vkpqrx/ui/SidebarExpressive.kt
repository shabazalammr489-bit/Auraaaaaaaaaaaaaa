@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package Shabaz.aura.ai.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.ui.theme.HarnessGlassMode
import Shabaz.aura.ai.ui.theme.LocalHarnessGlass
import Shabaz.aura.ai.ui.theme.harnessGlass

/**
 * Centralized color tokens for the redesigned Aura AI navigation drawer.
 * Uses the refined midnight-slate and blue palette in dark mode while
 * gracefully adapting to light theme schemes without forcing the whole app.
 */
@Immutable
internal data class AuraDrawerPalette(
    val isDark: Boolean,
    val background: Color,
    val backgroundSecondary: Color,
    val card: Color,
    val elevated: Color,
    val primaryBlue: Color,
    val cyanAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val divider: Color,
    val selectedSurface: Color,
    val selectedBorder: Color,
    val blueTint: Color,
    val cyanTint: Color,
)

@Composable
internal fun rememberAuraDrawerPalette(): AuraDrawerPalette {
    val tokens = Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current
    val global = Shabaz.aura.ai.ui.theme.LocalGlobalThemeStyle.current
    return remember(tokens, global) {
        if (global.isGlobalThemeActive) {
            AuraDrawerPalette(
                isDark = tokens.isDark,
                background = global.navigationBackground,
                backgroundSecondary = global.secondaryBackground,
                card = global.cardSurface,
                elevated = global.cardSurface,
                primaryBlue = global.navigationSelected,
                cyanAccent = global.secondary,
                textPrimary = global.textPrimary,
                textSecondary = global.textSecondary,
                textMuted = global.textSecondary.copy(alpha = 0.78f),
                border = global.border,
                divider = global.border.copy(alpha = 0.72f),
                selectedSurface = global.navigationSelected.copy(alpha = if (tokens.isDark) 0.22f else 0.13f),
                selectedBorder = global.navigationSelected.copy(alpha = 0.45f),
                blueTint = global.navigationSelected.copy(alpha = if (tokens.isDark) 0.20f else 0.12f),
                cyanTint = global.secondary.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
            )
        } else if (tokens.isDark) {
            AuraDrawerPalette(
                isDark = true,
                background = tokens.background,
                backgroundSecondary = tokens.secondaryBackground,
                card = tokens.surface,
                elevated = tokens.surfaceElevated,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                divider = tokens.divider,
                selectedSurface = Color(0xFF162A45),
                selectedBorder = Color(0xFF2D5388),
                blueTint = tokens.accent.copy(alpha = 0.18f),
                cyanTint = tokens.cyanAccent.copy(alpha = 0.16f),
            )
        } else {
            AuraDrawerPalette(
                isDark = false,
                background = tokens.secondaryBackground,
                backgroundSecondary = tokens.background,
                card = tokens.surface,
                elevated = tokens.surfaceElevated,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                divider = tokens.divider,
                selectedSurface = Color(0xFFEBF2FF),
                selectedBorder = Color(0xFF93C5FD),
                blueTint = Color(0xFFEBF2FF),
                cyanTint = tokens.cyanAccent.copy(alpha = 0.12f),
            )
        }
    }
}

internal data class SegmentOption(
    val label: String,
    val icon: ImageVector? = null,
    @DrawableRes val iconRes: Int? = null,
)

/**
 * Modern segmented control with a crisp rounded sliding indicator drawn in the draw phase.
 * The leading edge moves faster than the trailing edge for a responsive, restrained spring motion.
 */
@Composable
internal fun SlidingSegmentedControl(
    options: List<SegmentOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
) {
    val palette = rememberAuraDrawerPalette()
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = options.size.coerceAtLeast(1)
    var previous by remember { mutableIntStateOf(selectedIndex) }
    val forward = selectedIndex >= previous
    LaunchedEffect(selectedIndex) { previous = selectedIndex }

    val fast = spring<Float>(dampingRatio = 0.78f, stiffness = 780f)
    val slow = spring<Float>(dampingRatio = 0.86f, stiffness = 360f)
    val start by animateFloatAsState(selectedIndex.toFloat(), if (forward) slow else fast, label = "segment start")
    val end by animateFloatAsState(selectedIndex + 1f, if (forward) fast else slow, label = "segment end")

    val trackShape = RoundedCornerShape(14.dp)
    val pillColor = if (glass) palette.selectedSurface.copy(alpha = 0.85f) else palette.elevated
    val pillBorder = palette.selectedBorder.copy(alpha = if (palette.isDark) 0.7f else 0.55f)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(trackShape)
            .then(
                if (glass) Modifier.harnessGlass(palette.backgroundSecondary, trackShape)
                else Modifier.background(palette.backgroundSecondary, trackShape),
            )
            .border(1.dp, palette.border.copy(alpha = 0.8f), trackShape)
            .padding(4.dp),
    ) {
        val narrow = maxWidth < 175.dp * LocalDensity.current.fontScale
        if (narrow) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEachIndexed { index, option ->
                    val active = index == selectedIndex
                    val tone by animateColorAsState(if (active) pillColor else Color.Transparent, tween(180), label = "segment stack")
                    SegmentLabel(
                        option = option,
                        active = active,
                        enabled = enabled,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(height - 8.dp)
                            .background(tone, RoundedCornerShape(10.dp))
                            .then(
                                if (active) Modifier.border(1.dp, pillBorder, RoundedCornerShape(10.dp)) else Modifier,
                            ),
                    ) { if (!active) onSelect(index) }
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(height - 8.dp)
                    .drawBehind {
                        val segment = size.width / count
                        val left = (if (rtl) count - end else start) * segment
                        val right = (if (rtl) count - start else end) * segment
                        val radius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                        val topLeft = Offset(left, 0f)
                        val rectSize = Size((right - left).coerceAtLeast(0f), size.height)
                        drawRoundRect(
                            color = pillColor,
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = radius,
                        )
                        drawRoundRect(
                            color = palette.primaryBlue.copy(alpha = if (palette.isDark) 0.14f else 0.08f),
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = radius,
                        )
                        drawRoundRect(
                            color = pillBorder,
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = radius,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                        )
                    },
            ) {
                options.forEachIndexed { index, option ->
                    val active = index == selectedIndex
                    SegmentLabel(option, active, enabled, palette, Modifier.weight(1f).fillMaxHeight()) {
                        if (!active) onSelect(index)
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentLabel(
    option: SegmentOption,
    active: Boolean,
    enabled: Boolean,
    palette: AuraDrawerPalette,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val content by animateColorAsState(
        if (active) palette.textPrimary else palette.textSecondary,
        tween(180),
        label = "segment content",
    )
    val iconTint by animateColorAsState(
        if (active) palette.primaryBlue else palette.textSecondary,
        tween(180),
        label = "segment icon",
    )
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.7f, 700f), label = "segment press")
    val itemShape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .clip(itemShape)
            .clickable(press, ripple(color = palette.primaryBlue), enabled = enabled, onClick = onClick)
            .semantics { role = Role.Tab; selected = active }
            .graphicsLayer { scaleX = squish; scaleY = squish }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            option.iconRes != null -> {
                Icon(painterResource(option.iconRes), null, Modifier.size(16.dp), tint = iconTint)
                Spacer(Modifier.width(6.dp))
            }
            option.icon != null -> {
                Icon(option.icon, null, Modifier.size(16.dp), tint = iconTint)
                Spacer(Modifier.width(6.dp))
            }
        }
        Text(
            option.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Plays a short slide and fade whenever [key] changes; drives list swaps without recomposing per frame. */
@Composable
internal fun Modifier.swapEntrance(key: Any, direction: Int): Modifier {
    val reveal = remember { Animatable(1f) }
    var first by remember { mutableIntStateOf(1) }
    LaunchedEffect(key) {
        if (first == 1) { first = 0; return@LaunchedEffect }
        reveal.snapTo(0f)
        reveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 460f))
    }
    val shift = with(LocalDensity.current) { 20.dp.toPx() }
    return graphicsLayer {
        alpha = 0.25f + 0.75f * reveal.value
        translationX = (1f - reveal.value) * shift * direction
    }
}

/** Small spinning mark used to indicate running chats. */
@Composable
internal fun SpinningCookie(color: Color, modifier: Modifier = Modifier, size: Dp = 11.dp) {
    val spin by rememberInfiniteTransition(label = "cookie").animateFloat(
        0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "cookie spin",
    )
    Box(modifier.size(size).graphicsLayer { rotationZ = spin }.background(color, MaterialShapes.Cookie9Sided.toShape()))
}

/** Clean tile inside the expandable Tools & Workspace drawer panel. */
@Composable
internal fun SidebarToolTile(
    label: String,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val palette = rememberAuraDrawerPalette()
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.7f, 700f), label = "tile press")
    val fill by animateColorAsState(if (selected) palette.selectedSurface else palette.elevated, tween(160), label = "tile fill")
    val stroke by animateColorAsState(if (selected) palette.selectedBorder else palette.border, tween(160), label = "tile stroke")
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .graphicsLayer { scaleX = squish; scaleY = squish }
            .clip(shape)
            .then(
                if (glass) Modifier.harnessGlass(fill, shape)
                else Modifier.background(fill, shape),
            )
            .border(1.dp, stroke, shape)
            .clickable(press, ripple(color = palette.primaryBlue), onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 48.dp)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(28.dp)
                .background(if (selected) palette.primaryBlue else palette.card, RoundedCornerShape(8.dp))
                .border(1.dp, if (selected) Color.Transparent else palette.border, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (selected) Shabaz.aura.ai.ui.theme.auraContrastOn(palette.primaryBlue) else palette.textSecondary
            when {
                iconRes != null -> Icon(painterResource(iconRes), null, Modifier.size(15.dp), tint = tint)
                icon != null -> Icon(icon, null, Modifier.size(15.dp), tint = tint)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Balanced bottom navigation action card for Admin, Profile, Providers, and Settings. */
@Composable
internal fun SidebarFooterPill(
    label: String,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    selected: Boolean,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = rememberAuraDrawerPalette()
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.7f, 700f), label = "pill press")
    val fill by animateColorAsState(if (selected) palette.selectedSurface else palette.card, tween(160), label = "pill fill")
    val stroke by animateColorAsState(if (selected) palette.selectedBorder else palette.border.copy(alpha = 0.8f), tween(160), label = "pill stroke")
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier
            .graphicsLayer { scaleX = squish; scaleY = squish }
            .clip(shape)
            .then(
                if (glass) Modifier.harnessGlass(fill, shape)
                else Modifier.background(fill, shape),
            )
            .border(1.dp, stroke, shape)
            .clickable(press, ripple(color = palette.primaryBlue), onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val tint = if (selected) palette.cyanAccent else palette.textSecondary
        when {
            iconRes != null -> Icon(painterResource(iconRes), null, Modifier.size(17.dp), tint = tint)
            icon != null -> Icon(icon, null, Modifier.size(17.dp), tint = tint)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (selected) palette.textPrimary else if (locked) palette.textMuted else palette.textSecondary,
        )
        if (locked) {
            Spacer(Modifier.width(6.dp))
            Shabaz.aura.ai.ui.common.LockedFeatureIcon(
                size = 14.dp,
                tint = palette.textMuted,
            )
        }
    }
}
