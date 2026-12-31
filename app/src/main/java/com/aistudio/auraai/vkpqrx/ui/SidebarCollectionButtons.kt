package Shabaz.aura.ai.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.ui.theme.HarnessGlassMode
import Shabaz.aura.ai.ui.theme.LocalHarnessGlass
import Shabaz.aura.ai.ui.theme.expressiveEffectsSpec
import Shabaz.aura.ai.ui.theme.expressiveSpatialSpec
import Shabaz.aura.ai.ui.theme.harnessGlass

/**
 * Refined collection filter chips for Chat mode (Saved & Archived).
 * Uses the unified drawer palette and crisp vector icons while preserving exact toggle behavior.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SidebarCollectionButtons(
    savedCount: Int,
    showSaved: Boolean,
    showArchived: Boolean,
    onToggleSaved: () -> Unit,
    onToggleArchived: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = rememberAuraDrawerPalette()
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(
            visible = savedCount > 0,
            enter = fadeIn(expressiveEffectsSpec()) +
                expandHorizontally(expressiveSpatialSpec<IntSize>(), expandFrom = Alignment.Start) +
                scaleIn(expressiveSpatialSpec<Float>(), initialScale = .85f),
            exit = fadeOut(expressiveEffectsSpec()) +
                shrinkHorizontally(expressiveSpatialSpec<IntSize>(), shrinkTowards = Alignment.Start) +
                scaleOut(expressiveSpatialSpec<Float>(), targetScale = .85f),
        ) {
            CollectionChip(
                checked = showSaved,
                onClick = onToggleSaved,
                label = context.getString(R.string.sidebar_saved),
                description = context.getString(R.string.sidebar_saved_count_description, savedCount),
                iconRes = R.drawable.ic_nav_bookmark,
                count = savedCount,
                palette = palette,
            )
        }
        CollectionChip(
            checked = showArchived,
            onClick = onToggleArchived,
            label = context.getString(R.string.ui_archived),
            description = context.getString(R.string.ui_archived_chats),
            iconRes = R.drawable.ic_nav_archive,
            count = null,
            palette = palette,
        )
    }
}

@Composable
private fun CollectionChip(
    checked: Boolean,
    onClick: () -> Unit,
    label: String,
    description: String,
    @DrawableRes iconRes: Int,
    count: Int?,
    palette: AuraDrawerPalette,
) {
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.7f, 700f), label = "chip press")
    val bg by animateColorAsState(if (checked) palette.selectedSurface else palette.card, tween(180), label = "chip bg")
    val stroke by animateColorAsState(if (checked) palette.selectedBorder else palette.border.copy(alpha = 0.8f), tween(180), label = "chip border")
    val content by animateColorAsState(if (checked) palette.textPrimary else palette.textSecondary, tween(180), label = "chip text")
    val iconTint by animateColorAsState(if (checked) palette.cyanAccent else palette.textMuted, tween(180), label = "chip icon")
    val shape = RoundedCornerShape(12.dp)

    Row(
        Modifier
            .graphicsLayer { scaleX = squish; scaleY = squish }
            .clip(shape)
            .then(
                if (glass) Modifier.harnessGlass(bg.copy(alpha = 0.72f), shape)
                else Modifier.background(bg, shape),
            )
            .border(1.dp, stroke, shape)
            .clickable(press, ripple(color = palette.primaryBlue), onClick = onClick)
            .semantics {
                role = Role.Checkbox
                selected = checked
                contentDescription = description
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(iconRes), null, Modifier.size(16.dp), tint = iconTint)
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) {
            Spacer(Modifier.width(7.dp))
            AnimatedContent(
                targetState = count,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically(expressiveSpatialSpec()) { if (up) it else -it } + fadeIn(expressiveEffectsSpec())) togetherWith
                        (slideOutVertically(expressiveSpatialSpec()) { if (up) -it else it } + fadeOut(expressiveEffectsSpec()))
                },
                label = "collection count",
            ) { value ->
                Text(
                    value.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (checked) palette.cyanAccent else palette.textMuted,
                    modifier = Modifier
                        .background(if (checked) palette.blueTint else palette.elevated, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}
