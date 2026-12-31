package Shabaz.aura.ai.ui.admin.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import Shabaz.aura.ai.data.theme.GlobalThemeCategory
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.ThemeResolutionEngine
import Shabaz.aura.ai.ui.theme.GlobalThemeArtworkBackdrop
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import Shabaz.aura.ai.ui.theme.toVisualStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ThemeCategoryBadge(category: GlobalThemeCategory, monthNumber: Int? = null) {
    val (label, tint) = when (category) {
        GlobalThemeCategory.MONTHLY -> (monthNumber?.let { "Month $it" } ?: "Monthly") to Color(0xFF0284C7)
        GlobalThemeCategory.FESTIVAL -> "Festival" to Color(0xFFD97706)
        GlobalThemeCategory.CUSTOM -> "Custom" to Color(0xFF7C3AED)
        GlobalThemeCategory.DEFAULT -> "Default" to Color(0xFF2563EB)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun ThemePaletteDots(
    theme: GlobalThemeConfig,
    darkPreview: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = theme.toVisualStyle(darkPreview)
    val swatches = listOf(style.primary, style.secondary, style.accent, style.userBubble, style.cardSurface)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        swatches.forEach { col ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(col)
                    .border(1.dp, style.border.copy(alpha = 0.7f), CircleShape),
            )
        }
    }
}

/**
 * Miniature realistic app thumbnail inside every theme card showing background artwork,
 * gradient, assistant card, user chat bubble, input pill, and corner radius.
 */
@Composable
internal fun ThemeMiniThumbnail(
    theme: GlobalThemeConfig,
    darkPreview: Boolean = LocalAuraThemeTokens.current.isDark,
    modifier: Modifier = Modifier,
) {
    val style = theme.toVisualStyle(darkPreview)
    val corner = style.cornerRadius.coerceIn(6.dp, 20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(106.dp)
            .clip(RoundedCornerShape(corner))
            .background(style.background)
            .border(1.dp, style.border, RoundedCornerShape(corner)),
    ) {
        GlobalThemeArtworkBackdrop(
            style = style,
            modifier = Modifier.fillMaxSize(),
            alphaScale = 1.15f,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Mini top app bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(style.primary, style.secondary))),
                    )
                    Text(
                        text = "Aura AI",
                        color = style.textPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Surface(
                    color = style.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = style.decorativeLabel.ifBlank { style.cardStyle.name },
                        color = style.primary,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Mini chat exchange: assistant card + user bubble
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    color = style.cardSurface,
                    shape = RoundedCornerShape((corner * 0.65f).coerceAtLeast(4.dp)),
                    border = BorderStroke(0.8.dp, style.border),
                    modifier = Modifier.fillMaxWidth(0.74f),
                ) {
                    Text(
                        text = "How can I help today?",
                        color = style.textPrimary,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Surface(
                        color = style.userBubble,
                        shape = RoundedCornerShape((corner * 0.65f).coerceAtLeast(4.dp)),
                        border = BorderStroke(0.8.dp, style.userBubbleBorder),
                    ) {
                        Text(
                            text = "Generate release notes",
                            color = style.textPrimary,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                }
            }

            // Mini composer pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(style.inputBackground)
                    .border(0.8.dp, style.border, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Message Aura...",
                    color = style.textSecondary.copy(alpha = 0.8f),
                    fontSize = 8.sp,
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(style.buttonBackground),
                )
            }
        }
    }
}

@Composable
internal fun ThemePreviewCard(
    theme: GlobalThemeConfig,
    isActive: Boolean,
    isScheduledNow: Boolean,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAuraThemeTokens.current
    val darkPreview = tokens.isDark || isSystemInDarkTheme()
    val dateLabel = formatFestivalDateLabel(theme)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("theme_card_${theme.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            tokens.surfaceElevated
        },
        border = BorderStroke(
            width = if (isActive) 1.8.dp else 1.dp,
            color = if (isActive) tokens.accent else tokens.border,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = theme.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        ThemeCategoryBadge(theme.category, theme.monthNumber)
                    }
                    if (theme.description.isNotBlank()) {
                        Text(
                            text = theme.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isActive) {
                        Color(0xFF15803D).copy(alpha = 0.16f)
                    } else if (isScheduledNow) {
                        Color(0xFFD97706).copy(alpha = 0.16f)
                    } else {
                        tokens.inputBackground
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isActive) Color(0xFF15803D).copy(alpha = 0.45f) else tokens.border,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Active",
                                tint = if (tokens.isDark) Color(0xFF34D399) else Color(0xFF15803D),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = when {
                                isActive -> "ACTIVE"
                                isScheduledNow -> "SCHEDULED"
                                else -> "INACTIVE"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                isActive -> if (tokens.isDark) Color(0xFF34D399) else Color(0xFF15803D)
                                isScheduledNow -> Color(0xFFD97706)
                                else -> tokens.textSecondary
                            },
                        )
                    }
                }
            }

            ThemeMiniThumbnail(theme = theme, darkPreview = darkPreview)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ThemePaletteDots(theme = theme, darkPreview = darkPreview)
                if (dateLabel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                } else {
                    Text(
                        text = "v${theme.version} · ${theme.styling.cornerRadiusDp.toInt()}dp",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textTertiary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPreview,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("preview_theme_${theme.id}"),
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Preview", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_theme_${theme.id}"),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onApply,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = auraContrastOn(tokens.accent),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("apply_theme_${theme.id}"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isActive) "Reapply" else "Apply", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun ConfirmApplyThemeDialog(
    theme: GlobalThemeConfig,
    isPublishing: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val validationErrors = ThemeResolutionEngine.validateThemeConfig(theme)
    AlertDialog(
        onDismissRequest = { if (!isPublishing) onDismiss() },
        title = { Text("Publish Global Theme?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Applying \"${theme.name}\" will immediately update Aura AI's appearance for all connected users in real time via Firebase.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (validationErrors.isNotEmpty()) {
                    Text(
                        text = "Validation error: ${validationErrors.first()}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = "Category: ${theme.category.name} · Version v${theme.version + 1} · Previous theme will be saved in Theme History for instant rollback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isPublishing && validationErrors.isEmpty(),
                modifier = Modifier.testTag("confirm_publish_theme_button"),
            ) {
                Text(if (isPublishing) "Publishing..." else "Publish Globally")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isPublishing,
                modifier = Modifier.testTag("cancel_publish_theme_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

internal fun formatFestivalDateLabel(theme: GlobalThemeConfig): String? {
    if (theme.category != GlobalThemeCategory.FESTIVAL) return null
    val start = theme.festivalStartEpochMs
    val end = theme.festivalEndEpochMs
    if (start != null && end != null) {
        val fmt = SimpleDateFormat("MMM d", Locale.US)
        return "${fmt.format(Date(start))} – ${fmt.format(Date(end))}"
    }
    val m = theme.festivalDefaultMonth
    val d = theme.festivalDefaultDay
    if (m != null && d != null) {
        val monthName = SimpleDateFormat("MMM", Locale.US).format(
            java.util.Calendar.getInstance().apply { set(java.util.Calendar.MONTH, (m - 1).coerceIn(0, 11)) }.time,
        )
        return "Default: $monthName $d"
    }
    return "Configurable dates"
}
