package Shabaz.aura.ai.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.ConversationConfig
import Shabaz.aura.ai.data.ConversationKind
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.data.db.ProjectEntity
import Shabaz.aura.ai.data.db.SessionEntity
import Shabaz.aura.ai.data.db.WorkProjectEntity
import Shabaz.aura.ai.ui.common.Checkbox
import Shabaz.aura.ai.ui.common.ExpressiveDropdownMenu as DropdownMenu
import Shabaz.aura.ai.ui.common.ExpressiveDropdownMenuItem as DropdownMenuItem
import Shabaz.aura.ai.ui.common.ExpressiveIconButton
import Shabaz.aura.ai.ui.common.SidebarBrandLogo
import Shabaz.aura.ai.ui.common.SidebarBrandName
import Shabaz.aura.ai.ui.common.formatRelativeTime
import Shabaz.aura.ai.ui.theme.HarnessGlassMode
import Shabaz.aura.ai.ui.theme.LocalHarnessGlass
import Shabaz.aura.ai.ui.theme.LocalStatusColors
import Shabaz.aura.ai.ui.theme.expressiveEffectsSpec
import Shabaz.aura.ai.ui.theme.expressiveSpatialSpec
import Shabaz.aura.ai.ui.theme.harnessGlass

@Composable
internal fun AuraDrawerHeader(
    opened: Boolean,
    palette: AuraDrawerPalette,
    onCollapse: () -> Unit,
) {
    val context = LocalContext.current
    var brandReplay by remember { mutableIntStateOf(0) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = context.getString(R.string.ui_replay_intro),
                ) { brandReplay++ },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            SidebarBrandLogo(
                opened = opened,
                size = 32.dp,
                description = context.getString(R.string.ui_aura_icon),
                replay = brandReplay,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                SidebarBrandName(
                    text = "Aura AI",
                    opened = opened,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        color = palette.textPrimary,
                    ),
                    replay = brandReplay,
                )
            }
        }
        IconButton(onClick = onCollapse) {
            Box(
                Modifier
                    .size(34.dp)
                    .background(palette.card, RoundedCornerShape(10.dp))
                    .border(1.dp, palette.border.copy(alpha = 0.8f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_nav_close),
                    contentDescription = context.getString(R.string.ui_collapse_sidebar),
                    modifier = Modifier.size(16.dp),
                    tint = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
internal fun AuraAccountCard(
    user: AppUserEntity,
    palette: AuraDrawerPalette,
    onProfile: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val statusColors = LocalStatusColors.current
    val name = user.displayName?.takeIf(String::isNotBlank) ?: user.email?.substringBefore('@') ?: "Aura user"
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape)
            .then(
                if (glass) Modifier.harnessGlass(palette.card, shape)
                else Modifier.background(palette.card, shape),
            )
            .border(1.dp, palette.border.copy(alpha = 0.85f), shape)
            .clickable(onClick = onProfile)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(40.dp)) {
            AccountAvatar(user.photoUrl, name, 40.dp)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(11.dp)
                    .background(statusColors.success, CircleShape)
                    .border(2.dp, palette.card, CircleShape),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                context.getString(R.string.auth_profile_label),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.3.sp),
                color = palette.cyanAccent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!user.email.isNullOrBlank()) {
                Text(
                    user.email.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onSignOut) {
            Icon(
                painterResource(R.drawable.ic_nav_logout),
                contentDescription = context.getString(R.string.auth_sign_out),
                modifier = Modifier.size(18.dp),
                tint = palette.textSecondary,
            )
        }
    }
}

/**
 * Dynamic primary-action card that smoothly morphs whenever the active mode
 * switches between CODE, CHAT, and WORK. Always delegates to the caller's
 * existing creation handler (`onNewChat`).
 */
@Composable
internal fun AuraNewConversationCard(
    kind: ConversationKind,
    enabled: Boolean,
    palette: AuraDrawerPalette,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.98f else 1f, spring(0.7f, 700f), label = "new card press")

    val accentColor by animateColorAsState(
        when (kind) {
            ConversationKind.CODE -> palette.primaryBlue
            ConversationKind.CHAT -> palette.cyanAccent
            ConversationKind.WORK -> palette.primaryBlue
        },
        tween(200),
        label = "new card accent",
    )
    val iconContainerFill by animateColorAsState(
        when (kind) {
            ConversationKind.CODE -> palette.blueTint
            ConversationKind.CHAT -> palette.cyanTint
            ConversationKind.WORK -> palette.blueTint
        },
        tween(200),
        label = "new card icon bg",
    )
    val shape = RoundedCornerShape(16.dp)
    val cardBg = if (palette.isDark) palette.selectedSurface.copy(alpha = 0.78f) else palette.elevated
    val cardBorder = accentColor.copy(alpha = if (enabled) 0.42f else 0.16f)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer { scaleX = squish; scaleY = squish }
            .clip(shape)
            .then(
                if (glass) Modifier.harnessGlass(cardBg, shape)
                else Modifier.background(cardBg, shape),
            )
            .border(1.dp, cardBorder, shape)
            .clickable(
                interactionSource = press,
                indication = ripple(color = accentColor),
                enabled = enabled,
                onClick = onClick,
            )
            .heightIn(min = 66.dp)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(iconContainerFill, RoundedCornerShape(12.dp))
                .border(1.dp, accentColor.copy(alpha = 0.34f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = kind,
                transitionSpec = {
                    fadeIn(tween(170)) togetherWith fadeOut(tween(110))
                },
                label = "new card icon",
            ) { current ->
                Icon(
                    painterResource(
                        when (current) {
                            ConversationKind.CODE -> R.drawable.ic_nav_terminal
                            ConversationKind.CHAT -> R.drawable.ic_nav_chat_plus
                            ConversationKind.WORK -> R.drawable.ic_nav_work
                        },
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = accentColor,
                )
            }
        }
        AnimatedContent(
            targetState = kind,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                (fadeIn(tween(180, 40)) + slideInVertically(spring(0.85f, 520f)) { it / 3 }) togetherWith
                    (fadeOut(tween(100)) + slideOutVertically(tween(100)) { -it / 4 })
            },
            label = "new card copy",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    context.getString(
                        when (current) {
                            ConversationKind.CODE -> R.string.conversation_new_code_chat
                            ConversationKind.CHAT -> R.string.settings_telegram_new_chat
                            ConversationKind.WORK -> R.string.conversation_new_work_session
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    context.getString(
                        when (current) {
                            ConversationKind.CODE -> R.string.ui_new_code_chat_description
                            ConversationKind.CHAT -> R.string.ui_new_chat_description
                            ConversationKind.WORK -> R.string.ui_new_work_session_description
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier
                .size(28.dp)
                .background(palette.card.copy(alpha = 0.72f), CircleShape)
                .border(1.dp, palette.border.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_nav_arrow_up_right),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = accentColor,
            )
        }
    }
}

@Composable
internal fun AuraSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    narrow: Boolean,
    palette: AuraDrawerPalette,
    onSearchDone: () -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        if (focused) palette.primaryBlue.copy(alpha = 0.75f) else palette.border.copy(alpha = 0.85f),
        tween(180),
        label = "search border",
    )
    val fill by animateColorAsState(
        if (focused) palette.elevated else palette.card,
        tween(180),
        label = "search fill",
    )
    val shape = RoundedCornerShape(13.dp)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
        cursorBrush = SolidColor(palette.primaryBlue),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearchDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = context.getString(R.string.ui_search_chats_and_messages) },
        decorationBox = { field ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .then(
                        if (glass) Modifier.harnessGlass(fill, shape)
                        else Modifier.background(fill, shape),
                    )
                    .border(1.dp, borderColor, shape)
                    .padding(start = 13.dp, end = if (query.isEmpty()) 13.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_nav_search),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (focused) palette.cyanAccent else palette.textMuted,
                )
                Spacer(Modifier.width(9.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            if (narrow) context.getString(R.string.ui_search_chats)
                            else context.getString(R.string.ui_search_chats_and_messages),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    field()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            painterResource(R.drawable.ic_nav_close),
                            contentDescription = context.getString(R.string.settings_search_clear),
                            modifier = Modifier.size(15.dp),
                            tint = palette.textSecondary,
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun AuraSectionLabel(
    label: String,
    palette: AuraDrawerPalette,
    @DrawableRes iconRes: Int? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (iconRes != null) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = palette.textSecondary,
            )
        }
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun AuraEmptyState(
    @DrawableRes iconRes: Int,
    message: String,
    palette: AuraDrawerPalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(palette.card, RoundedCornerShape(12.dp))
                .border(1.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(iconRes), null, Modifier.size(19.dp), tint = palette.textMuted)
        }
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
        )
    }
}

@Composable
internal fun AuraWorkspaceHeaderRow(
    workspace: ProjectEntity?,
    count: Int,
    open: Boolean,
    holdsSelection: Boolean,
    palette: AuraDrawerPalette,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val press = remember { MutableInteractionSource() }
    val name = workspace?.name ?: context.getString(R.string.sidebar_workspace_other)
    val turn by animateFloatAsState(if (open) 90f else 0f, expressiveSpatialSpec(), label = "workspace chevron")
    val fill by animateColorAsState(
        if (holdsSelection) palette.selectedSurface else if (open) Color.Transparent else palette.card.copy(alpha = 0.72f),
        expressiveEffectsSpec(),
        label = "workspace row color",
    )
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(shape)
            .background(fill, shape)
            .then(
                if (holdsSelection) Modifier.border(1.dp, palette.selectedBorder, shape) else Modifier,
            )
            .clickable(interactionSource = press, indication = ripple(color = palette.primaryBlue), onClick = onToggle)
            .semantics {
                contentDescription = "${context.getString(if (open) R.string.ui_collapse else R.string.ui_expand)} $name"
                stateDescription = context.getString(if (open) R.string.ui_expanded else R.string.ui_collapsed)
            }
            .heightIn(min = 42.dp)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_nav_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = turn },
            tint = palette.textMuted,
        )
        Box(
            Modifier
                .size(24.dp)
                .background(palette.elevated, RoundedCornerShape(7.dp))
                .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when (workspace?.kind) {
                "APP" -> Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(13.dp), tint = palette.cyanAccent)
                "SSH" -> Icon(Icons.Outlined.Dns, null, Modifier.size(13.dp), tint = palette.cyanAccent)
                "SHELL" -> Icon(painterResource(R.drawable.ic_nav_terminal), null, Modifier.size(13.dp), tint = palette.cyanAccent)
                null -> Icon(painterResource(R.drawable.ic_nav_chat), null, Modifier.size(13.dp), tint = palette.textSecondary)
                else -> Icon(painterResource(R.drawable.ic_nav_folder), null, Modifier.size(13.dp), tint = palette.primaryBlue)
            }
        }
        Text(
            name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (holdsSelection) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted,
            modifier = Modifier
                .background(palette.elevated, CircleShape)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraProjectRow(
    project: WorkProjectEntity,
    expanded: Boolean,
    pinned: Boolean,
    archived: Boolean,
    selected: Boolean,
    count: Int,
    palette: AuraDrawerPalette,
    onExpand: () -> Unit,
    onNewChat: () -> Unit,
    creationEnabled: Boolean,
    onAction: (SidebarProjectAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val press = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        if (selected) palette.selectedSurface else palette.card,
        expressiveEffectsSpec(),
        label = "project row color",
    )
    val stroke by animateColorAsState(
        if (selected) palette.selectedBorder else palette.border,
        expressiveEffectsSpec(),
        label = "project row border",
    )
    val turn by animateFloatAsState(if (expanded) 90f else 0f, expressiveSpatialSpec(), label = "project chevron")
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, stroke, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .secondaryClick { menu = true }
                .combinedClickable(
                    interactionSource = press,
                    indication = ripple(color = palette.primaryBlue),
                    onClick = onExpand,
                    onLongClick = { menu = true },
                )
                .semantics {
                    contentDescription = "${if (expanded) context.getString(R.string.ui_collapse) else context.getString(R.string.ui_expand)} ${project.name}"
                    stateDescription = if (expanded) context.getString(R.string.ui_expanded) else context.getString(R.string.ui_collapsed)
                }
                .heightIn(min = 52.dp)
                .padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_nav_chevron_right),
                contentDescription = null,
                modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = turn },
                tint = palette.textMuted,
            )
            Box(
                Modifier
                    .size(30.dp)
                    .background(if (selected) palette.blueTint else palette.elevated, RoundedCornerShape(9.dp))
                    .border(1.dp, if (selected) palette.selectedBorder else palette.border.copy(alpha = 0.6f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_nav_projects),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (selected) palette.cyanAccent else palette.textSecondary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                    maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Shabaz.aura.ai.ui.chat.components.projectWorkspaceCount(context, project),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                )
            }
            if (pinned) {
                Icon(painterResource(R.drawable.ic_nav_pin), null, Modifier.size(12.dp), tint = palette.cyanAccent)
            }
            Text(
                count.toString(),
                Modifier
                    .background(palette.elevated, CircleShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
            )
        }
        IconButton(
            onClick = onNewChat,
            enabled = creationEnabled && !archived,
            modifier = Modifier.semantics { contentDescription = context.getString(R.string.ui_new_chat_in, project.name) },
        ) {
            Icon(painterResource(R.drawable.ic_nav_code), null, Modifier.size(16.dp), tint = palette.textSecondary)
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    painterResource(R.drawable.ic_nav_more),
                    context.getString(R.string.ui_actions_for_project, project.name),
                    Modifier.size(18.dp),
                    tint = palette.textSecondary,
                )
            }
            DropdownMenu(menu, { menu = false }) {
                if (!archived) {
                    DropdownMenuItem(
                        text = { Text(context.getString(R.string.ui_new_code_chat)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_nav_code), null, Modifier.size(18.dp)) },
                        enabled = creationEnabled,
                        modifier = Modifier.semantics { contentDescription = context.getString(R.string.ui_new_chat_in, project.name) },
                        onClick = { menu = false; onNewChat() },
                    )
                }
                listOf(
                    Triple(SidebarProjectAction.OPEN, context.getString(R.string.ui_open_project), Icons.Outlined.FolderOpen),
                    Triple(SidebarProjectAction.RENAME, context.getString(R.string.ui_rename_project), Icons.Outlined.Edit),
                    Triple(
                        SidebarProjectAction.PIN,
                        if (pinned) context.getString(R.string.ui_unpin_project) else context.getString(R.string.ui_pin_project),
                        Icons.Outlined.PushPin,
                    ),
                    Triple(
                        SidebarProjectAction.ARCHIVE,
                        if (archived) context.getString(R.string.ui_restore_project) else context.getString(R.string.ui_archive_project),
                        Icons.Outlined.Archive,
                    ),
                ).forEach { (action, label, icon) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = { Icon(icon, null) },
                        onClick = { menu = false; onAction(action) },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(context.getString(R.string.ui_delete_project), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onAction(SidebarProjectAction.DELETE) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraChatRow(
    chat: SessionEntity,
    selected: Boolean,
    pinned: Boolean,
    archived: Boolean,
    activity: SidebarActivity?,
    projectName: String?,
    indented: Boolean,
    palette: AuraDrawerPalette,
    onClick: () -> Unit,
    onActions: () -> Unit,
    onAction: (SidebarChatAction) -> Unit,
    selecting: Boolean = false,
    checked: Boolean = false,
) {
    val press = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val statusColors = LocalStatusColors.current
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val hasDraft = remember(chat.conversationJson) {
        ConversationConfig.decode(chat.conversationJson).draftText.isNotBlank()
    }
    val active = (selecting && checked) || (!selecting && selected)
    val rowColor by animateColorAsState(
        if (active) palette.selectedSurface
        else if (focused) palette.elevated
        else Color.Transparent,
        expressiveEffectsSpec(),
        label = "Chat selection",
    )
    val rowBorder by animateColorAsState(
        if (active) palette.selectedBorder else Color.Transparent,
        expressiveEffectsSpec(),
        label = "Chat selection border",
    )
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (indented) 26.dp else 12.dp, end = 12.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (indented) {
            Box(
                Modifier
                    .width(1.dp)
                    .height(44.dp)
                    .background(palette.divider),
            )
            Spacer(Modifier.width(8.dp))
        }
        Row(
            Modifier
                .weight(1f)
                .clip(rowShape)
                .background(rowColor, rowShape)
                .border(1.dp, rowBorder, rowShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .secondaryClick(onActions)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Menu || (event.key == Key.F10 && event.isShiftPressed)) {
                            if (event.type == KeyEventType.KeyUp) onActions()
                            true
                        } else false
                    }
                    .combinedClickable(
                        interactionSource = press,
                        indication = ripple(color = palette.primaryBlue),
                        onClick = onClick,
                        onLongClick = onActions,
                        onLongClickLabel = context.getString(R.string.ui_chat_actions),
                    )
                    .semantics {
                        this.selected = if (selecting) checked else selected
                        if (selecting) {
                            role = Role.Checkbox
                            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                        }
                        contentDescription = context.getString(
                            if (selecting) R.string.sidebar_select_chat else R.string.ui_open_1656,
                            chat.title,
                        )
                    }
                    .heightIn(min = 50.dp)
                    .padding(start = 11.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (selecting) {
                    Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(22.dp))
                } else {
                    Icon(
                        painterResource(R.drawable.ic_nav_chat),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (active) palette.cyanAccent else palette.textMuted,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            chat.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = palette.textPrimary,
                            maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (hasDraft) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .background(palette.cyanAccent, CircleShape),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val color = when (activity) {
                            SidebarActivity.WORKING -> statusColors.success
                            SidebarActivity.NEEDS_YOU -> statusColors.warning
                            null -> palette.textMuted
                        }
                        if (activity == SidebarActivity.WORKING) SpinningCookie(color, size = 10.dp)
                        if (activity == SidebarActivity.NEEDS_YOU) {
                            Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(12.dp), tint = color)
                        }
                        Text(
                            listOfNotNull(
                                when (activity) {
                                    SidebarActivity.WORKING -> context.getString(R.string.ui_working_1753)
                                    SidebarActivity.NEEDS_YOU -> context.getString(R.string.ui_needs_you)
                                    null -> projectName
                                },
                                if (archived) context.getString(R.string.ui_archived) else null,
                                if (activity == null) formatRelativeTime(chat.updatedAt) else null,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (pinned) {
                    Icon(
                        painterResource(R.drawable.ic_nav_pin),
                        contentDescription = context.getString(R.string.ui_pinned),
                        modifier = Modifier.size(12.dp),
                        tint = palette.cyanAccent,
                    )
                }
            }
            if (!selecting) {
                Box {
                    ExpressiveIconButton(onClick = { menu = true }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                        Icon(
                            painterResource(R.drawable.ic_nav_more),
                            contentDescription = context.getString(R.string.settings_provider_actions_cd, chat.title),
                            modifier = Modifier.size(17.dp),
                            tint = palette.textMuted,
                        )
                    }
                    DropdownMenu(menu, { menu = false }) {
                        listOf(
                            Triple(SidebarChatAction.SELECT, context.getString(R.string.sidebar_select), Icons.Outlined.Checklist),
                            Triple(SidebarChatAction.RENAME, context.getString(R.string.ui_rename), Icons.Outlined.Edit),
                            Triple(
                                SidebarChatAction.PIN,
                                if (pinned) context.getString(R.string.ui_unpin) else context.getString(R.string.ui_pin),
                                Icons.Outlined.PushPin,
                            ),
                            Triple(SidebarChatAction.DETAILS, context.getString(R.string.ui_chat_details), Icons.Outlined.Info),
                            Triple(
                                SidebarChatAction.ARCHIVE,
                                if (archived) context.getString(R.string.ui_unarchive) else context.getString(R.string.ui_archive),
                                Icons.Outlined.Archive,
                            ),
                            Triple(SidebarChatAction.DELETE, context.getString(R.string.settings_action_delete), Icons.Outlined.DeleteOutline),
                        ).forEach { (action, label, icon) ->
                            DropdownMenuItem(
                                text = { Text(label, color = if (action == SidebarChatAction.DELETE) scheme.error else scheme.onSurface) },
                                leadingIcon = { Icon(icon, null, tint = if (action == SidebarChatAction.DELETE) scheme.error else scheme.onSurfaceVariant) },
                                onClick = { menu = false; onAction(action) },
                            )
                        }
                    }
                }
            }
        }
    }
}
