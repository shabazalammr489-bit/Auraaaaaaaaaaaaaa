package Shabaz.aura.ai.ui

import Shabaz.aura.ai.R
import Shabaz.aura.ai.agent.RunManager
import Shabaz.aura.ai.data.ConversationConfig
import Shabaz.aura.ai.data.ConversationKind
import Shabaz.aura.ai.data.MessageHit
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.data.db.ProjectEntity
import Shabaz.aura.ai.data.db.SavedAnswerRow
import Shabaz.aura.ai.data.db.SessionEntity
import Shabaz.aura.ai.data.db.WorkProjectEntity
import Shabaz.aura.ai.ui.common.ExpressiveIconButton
import Shabaz.aura.ai.ui.common.SwipeDismissibleSnackbarHost
import Shabaz.aura.ai.ui.common.TextButton
import Shabaz.aura.ai.ui.theme.HarnessGlassMode
import Shabaz.aura.ai.ui.theme.HarnessGlassSurface as Surface
import Shabaz.aura.ai.ui.theme.LocalHarnessGlass
import Shabaz.aura.ai.ui.theme.LocalHarnessGlassBackdrop
import Shabaz.aura.ai.ui.theme.expressiveEffectsSpec
import Shabaz.aura.ai.ui.theme.expressiveSpatialSpec
import Shabaz.aura.ai.ui.theme.harnessGlass
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal enum class SidebarProjectAction { OPEN, RENAME, PIN, ARCHIVE, DELETE }
internal enum class SidebarChatAction { SELECT, RENAME, PIN, ARCHIVE, DETAILS, DELETE }
internal enum class SidebarActivity { WORKING, NEEDS_YOU }

internal fun sidebarActivity(running: Boolean, pendingPlan: String?, live: RunManager.LiveRunState? = null): SidebarActivity? = when {
    !pendingPlan.isNullOrBlank() || live?.pendingApproval != null || live?.pendingQuestion != null ||
        live?.pendingEnvironment != null || !live?.pendingPlan.isNullOrBlank() -> SidebarActivity.NEEDS_YOU
    running || live?.running == true -> SidebarActivity.WORKING
    else -> null
}

/** Pinned and archived rows appear once; legacy chats keep a reachable home. */
internal data class SidebarChats(
    val pinned: List<SessionEntity>,
    val projects: Map<String, List<SessionEntity>>,
    val other: List<SessionEntity>,
    val archived: List<SessionEntity>,
) {
    companion object {
        fun of(projects: List<ProjectEntity>, sessions: List<SessionEntity>, pinned: Set<String>, archived: Set<String>): SidebarChats {
            val known = projects.mapTo(mutableSetOf()) { it.id }
            val active = sessions.filterNot { it.id in archived }
            val rest = active.filterNot { it.id in pinned }
            return SidebarChats(
                active.filter { it.id in pinned },
                rest.filter { it.projectId in known }.groupBy { it.projectId!! },
                rest.filter { it.projectId !in known },
                sessions.filter { it.id in archived },
            )
        }
    }
}

/**
 * Completely redesigned Aura AI navigation drawer.
 * Preserves every existing mode, callback, search query, workspace tool, project action,
 * multi-select toolbar, and account control with a clean midnight-slate & blue visual system.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProjectNavigationSidebar(
    projects: List<ProjectEntity>,
    sessions: List<SessionEntity>,
    selectedSession: String?,
    selectedProject: String?,
    pinned: Set<String>,
    archived: Set<String>,
    query: String,
    onQueryChange: (String) -> Unit,
    messageHits: List<MessageHit>,
    fuzzy: Boolean,
    onFuzzyChange: () -> Unit,
    activity: @Composable (SessionEntity) -> SidebarActivity?,
    onNewChat: () -> Unit,
    onChat: (String) -> Unit,
    onMessage: (MessageHit) -> Unit,
    onProjectChat: (WorkProjectEntity) -> Unit,
    onProjects: () -> Unit,
    onChatActions: (SessionEntity) -> Unit,
    onAction: (SessionEntity, SidebarChatAction) -> Unit,
    onBuild: () -> Unit,
    onTerminal: () -> Unit,
    onAutomation: () -> Unit,
    onProviders: () -> Unit,
    onSettings: () -> Unit,
    onAdmin: () -> Unit = {},
    isAdmin: Boolean = false,
    workspaceLabel: String,
    workspaceSummary: String,
    onWorkspaces: () -> Unit,
    onCollapse: () -> Unit,
    currentRoute: String?,
    projectCreationEnabled: Boolean = true,
    changesSummary: String? = null,
    onChanges: () -> Unit = {},
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    projectsView: Boolean = false,
    onProjectsViewChange: (Boolean) -> Unit = {},
    projectPins: Set<String> = emptySet(),
    projectArchives: Set<String> = emptySet(),
    onProjectAction: (WorkProjectEntity, SidebarProjectAction) -> Unit = { _, _ -> },
    workProjects: List<WorkProjectEntity> = emptyList(),
    onCreateProject: () -> Unit = {},
    chatOnly: Boolean = false,
    activeKind: ConversationKind = if (chatOnly) ConversationKind.CHAT else ConversationKind.CODE,
    sectionSwitchEnabled: Boolean = true,
    onSelectSection: (ConversationKind) -> Unit = {},
    selectedChats: Set<String> = emptySet(),
    onSelectedChatsChange: (Set<String>) -> Unit = {},
    onSelectedChatsAction: (Set<String>, SidebarChatAction) -> Unit = { _, _ -> },
    selectionBusy: Boolean = false,
    savedAnswers: List<SavedAnswerRow> = emptyList(),
    onOpenSavedAnswer: (SavedAnswerRow) -> Unit = {},
    opened: Boolean = true,
    currentUser: AppUserEntity? = null,
    onSignOut: () -> Unit = {},
    onProfile: () -> Unit = {},
) {
    val uiContext = LocalContext.current
    val palette = rememberAuraDrawerPalette()
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    var expandedProjects by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var collapsedWorkspaces by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(projectsView, chatOnly, activeKind) { showArchived = false; showSaved = false }
    LaunchedEffect(savedAnswers.isEmpty()) { if (savedAnswers.isEmpty()) showSaved = false }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    var footerHeight by remember { mutableStateOf(0.dp) }
    val currentProject = sessions.firstOrNull { it.id == selectedSession }?.workProjectId ?: selectedProject
    val expanded = expandedProjects
    val grouped = remember(projects, sessions, pinned, archived) { SidebarChats.of(projects, sessions, pinned, archived) }
    val matching = remember(sessions, projects, query) {
        val names = projects.associate { it.id to it.name }
        val q = query.trim()
        sessions.filter { it.title.contains(q, true) || names[it.projectId]?.contains(q, true) == true }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val selection = selectedChats intersect sessions.mapTo(mutableSetOf()) { it.id }
    val selecting = selection.isNotEmpty() || selectionBusy
    val selectableIds = when {
        query.isNotBlank() -> (matching.map { it.id } + messageHits.map { it.sessionId }).toSet() intersect sessions.mapTo(mutableSetOf()) { it.id }
        showSaved -> emptySet()
        projectsView -> sessions.filter {
            it.id !in archived && it.workProjectId in expandedProjects &&
                workProjects.any { p -> p.id == it.workProjectId && (p.id in projectArchives) == showArchived }
        }.mapTo(mutableSetOf()) { it.id }
        showArchived -> grouped.archived.mapTo(mutableSetOf()) { it.id }
        else -> sessions.filter { it.id !in archived }.mapTo(mutableSetOf()) { it.id }
    }
    fun toggle(id: String) {
        if (!selectionBusy) onSelectedChatsChange(if (id in selection) selection - id else selection + id)
    }
    androidx.activity.compose.BackHandler(selecting && !selectionBusy) { onSelectedChatsChange(emptySet()) }

    @Composable
    fun ChatRow(chat: SessionEntity, indented: Boolean = false, showProject: Boolean = false) {
        AuraChatRow(
            chat = chat,
            selected = chat.id == selectedSession,
            pinned = chat.id in pinned,
            archived = chat.id in archived,
            activity = activity(chat),
            projectName = if (showProject) projects.firstOrNull { it.id == chat.projectId }?.name else null,
            indented = indented,
            palette = palette,
            onClick = { keyboard?.hide(); if (selecting) toggle(chat.id) else onChat(chat.id) },
            onActions = { if (selecting) toggle(chat.id) else onChatActions(chat) },
            onAction = { if (it == SidebarChatAction.SELECT) onSelectedChatsChange(selection + chat.id) else onAction(chat, it) },
            selecting = selecting,
            checked = chat.id in selection,
        )
    }

    @Composable
    fun FooterDock() {
        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { footerHeight = with(density) { it.height.toDp() } }
                .background(if (glass) Color.Transparent else palette.backgroundSecondary),
        ) {
            HorizontalDivider(color = palette.divider, thickness = 1.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!chatOnly) {
                    val turn by animateFloatAsState(
                        if (toolsOpen) 180f else 0f,
                        spring(0.7f, 520f),
                        label = "tools chevron",
                    )
                    val panelShape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(panelShape)
                            .then(
                                if (glass) Modifier.harnessGlass(palette.card, panelShape)
                                else Modifier.background(palette.card, panelShape),
                            )
                            .border(1.dp, palette.border.copy(alpha = 0.85f), panelShape),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { toolsOpen = !toolsOpen }
                                .semantics {
                                    stateDescription = if (toolsOpen) uiContext.getString(R.string.ui_expanded) else uiContext.getString(R.string.ui_collapsed)
                                }
                                .heightIn(min = 50.dp)
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .background(palette.blueTint, RoundedCornerShape(9.dp))
                                    .border(1.dp, palette.selectedBorder.copy(alpha = 0.7f), RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_nav_workspace), null, Modifier.size(16.dp), tint = palette.cyanAccent)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    uiContext.getString(R.string.ui_tools),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    changesSummary ?: workspaceSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                painterResource(R.drawable.ic_nav_chevron_down),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = turn },
                                tint = palette.textSecondary,
                            )
                        }
                        AnimatedVisibility(
                            visible = toolsOpen,
                            enter = expandVertically(spring(0.8f, 440f)) + fadeIn(tween(180)),
                            exit = shrinkVertically(spring(0.9f, 680f)) + fadeOut(tween(120)),
                        ) {
                            Column(
                                Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                HorizontalDivider(
                                    Modifier.padding(bottom = 2.dp),
                                    color = palette.divider,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SidebarToolTile(
                                        label = "Terminal",
                                        iconRes = R.drawable.ic_nav_terminal,
                                        modifier = Modifier.weight(1f),
                                        selected = currentRoute?.startsWith("terminal") == true,
                                        onClick = onTerminal,
                                    )
                                    SidebarToolTile(
                                        label = "Build & test",
                                        iconRes = R.drawable.ic_nav_build,
                                        modifier = Modifier.weight(1f),
                                        selected = currentRoute?.startsWith("build-test") == true,
                                        onClick = onBuild,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SidebarToolTile(
                                        label = uiContext.getString(R.string.ui_scheduled_tasks),
                                        iconRes = R.drawable.ic_nav_clock,
                                        modifier = Modifier.weight(1f),
                                        selected = currentRoute == "automation",
                                        onClick = onAutomation,
                                    )
                                    changesSummary?.let {
                                        SidebarToolTile(
                                            label = it,
                                            icon = Icons.Outlined.Difference,
                                            modifier = Modifier.weight(1f),
                                            onClick = onChanges,
                                        )
                                    }
                                }
                                SidebarToolTile(
                                    label = workspaceLabel,
                                    iconRes = R.drawable.ic_nav_folder,
                                    modifier = Modifier.fillMaxWidth(),
                                    subtitle = workspaceSummary,
                                    onClick = onWorkspaces,
                                )
                            }
                        }
                    }
                }

                // Balanced Admin & Profile row
                if (isAdmin || currentUser != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isAdmin) {
                            SidebarFooterPill(
                                label = "Admin",
                                iconRes = R.drawable.ic_nav_admin,
                                selected = currentRoute == "admin",
                                modifier = Modifier.weight(1f),
                                onClick = onAdmin,
                            )
                        }
                        if (currentUser != null) {
                            SidebarFooterPill(
                                label = uiContext.getString(R.string.auth_profile_title),
                                iconRes = R.drawable.ic_nav_profile,
                                selected = currentRoute == "profile",
                                modifier = Modifier.weight(1f),
                                onClick = onProfile,
                            )
                        }
                    }
                }

                // Balanced Providers & Settings row
                val providersLocked = Shabaz.aura.ai.ui.common.rememberFeatureLock(Shabaz.aura.ai.data.FeatureId.MODELS) != null
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SidebarFooterPill(
                        label = uiContext.getString(R.string.settings_providers_title),
                        iconRes = R.drawable.ic_nav_providers,
                        selected = currentRoute == "providers",
                        locked = providersLocked,
                        modifier = Modifier.weight(1f),
                        onClick = onProviders,
                    )
                    SidebarFooterPill(
                        label = uiContext.getString(R.string.settings_page_title),
                        iconRes = R.drawable.ic_nav_settings,
                        selected = currentRoute == "settings",
                        modifier = Modifier.weight(1f),
                        onClick = onSettings,
                    )
                }
            }
        }
    }

    val panelBackdrop = if (glass) com.kyant.backdrop.backdrops.rememberLayerBackdrop() else null
    Surface(
        color = palette.background,
        contentColor = palette.textPrimary,
        centerOpacityFloor = if (glass) .48f else 0f,
        exportedBackdrop = panelBackdrop,
        shape = if (glass) RoundedCornerShape(32.dp) else RectangleShape,
        modifier = Modifier
            .fillMaxSize()
            .focusable()
            .semantics { contentDescription = uiContext.getString(R.string.ui_project_and_chat_sidebar) },
    ) {
        CompositionLocalProvider(LocalHarnessGlassBackdrop provides (panelBackdrop ?: LocalHarnessGlassBackdrop.current)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val short = maxHeight < 460.dp
                val narrow = maxWidth < 280.dp

                @Composable
                fun HeaderSection() {
                    Column(Modifier.fillMaxWidth()) {
                        if (selecting) {
                            ChatSelectionToolbar(
                                count = if (selectionBusy) selectedChats.size else selection.size,
                                allSelected = selectableIds.isNotEmpty() && selection.containsAll(selectableIds),
                                allArchived = selection.all { it in archived },
                                busy = selectionBusy,
                                onClose = { onSelectedChatsChange(emptySet()) },
                                onSelectAll = {
                                    onSelectedChatsChange(
                                        if (selection.containsAll(selectableIds)) emptySet() else selection + selectableIds,
                                    )
                                },
                                onAction = { onSelectedChatsAction(selection, it) },
                            )
                        } else {
                            AuraDrawerHeader(opened = opened, palette = palette, onCollapse = onCollapse)
                            currentUser?.let { user -> AuraAccountCard(user, palette, onProfile, onSignOut) }
                            Spacer(Modifier.size(4.dp))
                            Shabaz.aura.ai.ui.chat.components.ConversationSectionSwitcher(
                                config = ConversationConfig(activeKind),
                                enabled = sectionSwitchEnabled,
                                onSelect = onSelectSection,
                            )
                            AuraNewConversationCard(
                                kind = activeKind,
                                enabled = projectCreationEnabled,
                                palette = palette,
                                onClick = onNewChat,
                            )
                        }
                        if (!selecting || !short) {
                            AuraSearchField(
                                query = query,
                                onQueryChange = onQueryChange,
                                narrow = narrow,
                                palette = palette,
                                onSearchDone = { keyboard?.hide() },
                            )
                            if (chatOnly) {
                                SidebarCollectionButtons(
                                    savedCount = savedAnswers.size,
                                    showSaved = showSaved,
                                    showArchived = showArchived,
                                    onToggleSaved = { onQueryChange(""); showArchived = false; showSaved = !showSaved },
                                    onToggleArchived = { onQueryChange(""); showSaved = false; showArchived = !showArchived },
                                )
                            } else {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SlidingSegmentedControl(
                                        options = listOf(
                                            SegmentOption(uiContext.getString(R.string.ui_chats), iconRes = R.drawable.ic_nav_chats),
                                            SegmentOption(uiContext.getString(R.string.ui_projects), iconRes = R.drawable.ic_nav_projects),
                                        ),
                                        selectedIndex = if (projectsView) 1 else 0,
                                        onSelect = { onProjectsViewChange(it == 1) },
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { onQueryChange(""); showArchived = !showArchived }) {
                                        Box(
                                            Modifier
                                                .size(36.dp)
                                                .background(
                                                    if (showArchived) palette.selectedSurface else palette.card,
                                                    RoundedCornerShape(10.dp),
                                                )
                                                .border(
                                                    1.dp,
                                                    if (showArchived) palette.selectedBorder else palette.border.copy(alpha = 0.8f),
                                                    RoundedCornerShape(10.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (showArchived) {
                                                Icon(
                                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                                    contentDescription = uiContext.getString(
                                                        R.string.ui_back_to_active,
                                                        if (projectsView) "projects" else "chats",
                                                    ),
                                                    modifier = Modifier.size(16.dp),
                                                    tint = palette.cyanAccent,
                                                )
                                            } else {
                                                Icon(
                                                    painterResource(R.drawable.ic_nav_archive),
                                                    contentDescription = uiContext.getString(
                                                        R.string.ui_show_archived,
                                                        if (projectsView) "projects" else "chats",
                                                    ),
                                                    modifier = Modifier.size(16.dp),
                                                    tint = palette.textSecondary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (query.isNotBlank()) {
                                TextButton(
                                    onClick = onFuzzyChange,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                        .semantics {
                                            stateDescription = if (fuzzy) uiContext.getString(R.string.ui_contains_text)
                                            else uiContext.getString(R.string.ui_match_words)
                                        },
                                ) {
                                    Icon(Icons.Outlined.Tune, null, Modifier.size(14.dp), tint = palette.cyanAccent)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (fuzzy) uiContext.getString(R.string.ui_contains_text)
                                        else uiContext.getString(R.string.ui_match_words),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.cyanAccent,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            Modifier.padding(top = 6.dp),
                            color = palette.divider.copy(alpha = 0.7f),
                            thickness = 1.dp,
                        )
                    }
                }

                Column(Modifier.fillMaxSize()) {
                    if (!short || selecting) HeaderSection()
                    val listDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
                    LazyColumn(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .swapEntrance(Triple(activeKind, projectsView, showArchived), (if (chatOnly || !projectsView) 1 else -1) * listDirection),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
                    ) {
                        if (short && !selecting) item(key = "sidebar-header") { HeaderSection() }
                        if (query.isNotBlank()) {
                            if (matching.isNotEmpty()) {
                                item { AuraSectionLabel(uiContext.getString(R.string.ui_chats), palette, R.drawable.ic_nav_chats) }
                                items(matching, key = { "search:${it.id}" }) { ChatRow(it, showProject = true) }
                            }
                            if (messageHits.isNotEmpty()) {
                                item { AuraSectionLabel(uiContext.getString(R.string.ui_messages), palette, R.drawable.ic_nav_search) }
                                items(messageHits, key = { "message:${it.messageId}" }) { hit ->
                                    MessageHitRow(
                                        hit,
                                        query,
                                        fuzzy,
                                        selectionChecked = if (selecting) hit.sessionId in selection else null,
                                    ) {
                                        keyboard?.hide()
                                        if (selecting) toggle(hit.sessionId) else onMessage(hit)
                                    }
                                }
                            }
                            if (matching.isEmpty() && messageHits.isEmpty()) item {
                                AuraEmptyState(
                                    iconRes = R.drawable.ic_nav_search,
                                    message = uiContext.getString(R.string.ui_no_chats_found_try_another_title_or),
                                    palette = palette,
                                )
                            }
                        } else if (projectsView) {
                            item {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (showArchived) uiContext.getString(R.string.ui_archived_projects).uppercase()
                                        else uiContext.getString(R.string.ui_your_projects).uppercase(),
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.textMuted,
                                    )
                                    TextButton(onClick = onProjects) {
                                        Text(uiContext.getString(R.string.ui_manage_projects), style = MaterialTheme.typography.labelSmall, color = palette.cyanAccent)
                                    }
                                    ExpressiveIconButton(onClick = onCreateProject) {
                                        Box(
                                            Modifier
                                                .size(30.dp)
                                                .background(palette.blueTint, RoundedCornerShape(9.dp))
                                                .border(1.dp, palette.selectedBorder, RoundedCornerShape(9.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_nav_plus),
                                                uiContext.getString(R.string.wp_create_project),
                                                Modifier.size(16.dp),
                                                tint = palette.cyanAccent,
                                            )
                                        }
                                    }
                                }
                            }
                            val visibleProjects = workProjects.filter { (it.id in projectArchives) == showArchived }
                                .sortedBy { if (it.id in projectPins) 0 else 1 }
                            visibleProjects.forEachIndexed { index, project ->
                                val chats = sessions.filter { it.workProjectId == project.id && it.id !in archived }
                                    .sortedBy { if (it.id in pinned) 0 else 1 }
                                if (!showArchived && project.id in projectPins && index == 0) {
                                    item { AuraSectionLabel(uiContext.getString(R.string.ui_pinned), palette, R.drawable.ic_nav_pin) }
                                }
                                if (!showArchived && project.id !in projectPins && index > 0 && visibleProjects[index - 1].id in projectPins) {
                                    item { AuraSectionLabel(uiContext.getString(R.string.ui_all_projects), palette, R.drawable.ic_nav_projects) }
                                }
                                item(key = "project:${project.id}") {
                                    AuraProjectRow(
                                        project = project,
                                        expanded = project.id in expanded,
                                        pinned = project.id in projectPins,
                                        archived = project.id in projectArchives,
                                        selected = project.id == currentProject,
                                        count = chats.size,
                                        palette = palette,
                                        onExpand = { expandedProjects = if (project.id in expanded) expanded - project.id else expanded + project.id },
                                        onNewChat = { onProjectChat(project) },
                                        creationEnabled = projectCreationEnabled,
                                        onAction = { onProjectAction(project, it) },
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = expressiveEffectsSpec(),
                                            placementSpec = expressiveSpatialSpec(),
                                            fadeOutSpec = expressiveEffectsSpec(),
                                        ),
                                    )
                                }
                                if (project.id in expanded) {
                                    items(chats, key = { "project-chat:${it.id}" }) { ChatRow(it, indented = true) }
                                    if (chats.isEmpty()) item(key = "empty:${project.id}") {
                                        Text(
                                            uiContext.getString(R.string.ui_no_chats_yet),
                                            Modifier.padding(start = 52.dp, top = 4.dp, bottom = 10.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textMuted,
                                        )
                                    }
                                }
                            }
                            if (visibleProjects.isEmpty()) item {
                                Column(
                                    Modifier.fillMaxWidth().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AuraEmptyState(
                                        iconRes = R.drawable.ic_nav_projects,
                                        message = if (showArchived) uiContext.getString(R.string.ui_no_archived_projects)
                                        else uiContext.getString(R.string.wp_projects_empty),
                                        palette = palette,
                                    )
                                    if (!showArchived) {
                                        Shabaz.aura.ai.ui.common.FilledTonalButton(onClick = onCreateProject) {
                                            Icon(painterResource(R.drawable.ic_nav_plus), null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(uiContext.getString(R.string.wp_create_project))
                                        }
                                    }
                                }
                            }
                        } else if (showSaved) {
                            item { AuraSectionLabel(uiContext.getString(R.string.sidebar_saved_answers), palette, R.drawable.ic_nav_bookmark) }
                            items(savedAnswers, key = { "saved:${it.messageId}" }) { answer ->
                                SavedAnswerListRow(
                                    answer,
                                    sessions.firstOrNull { it.id == answer.sessionId }?.title.orEmpty(),
                                    Modifier.animateItem(
                                        fadeInSpec = expressiveEffectsSpec(),
                                        placementSpec = expressiveSpatialSpec(),
                                        fadeOutSpec = expressiveEffectsSpec(),
                                    ),
                                ) { keyboard?.hide(); onOpenSavedAnswer(answer) }
                            }
                        } else if (showArchived) {
                            item { AuraSectionLabel(uiContext.getString(R.string.ui_archived_chats), palette, R.drawable.ic_nav_archive) }
                            items(grouped.archived, key = { "archive:${it.id}" }) { ChatRow(it, showProject = true) }
                            if (grouped.archived.isEmpty()) item {
                                AuraEmptyState(
                                    iconRes = R.drawable.ic_nav_archive,
                                    message = uiContext.getString(R.string.ui_no_archived_chats),
                                    palette = palette,
                                )
                            }
                        } else {
                            if (grouped.pinned.isNotEmpty()) {
                                item { AuraSectionLabel(uiContext.getString(R.string.ui_pinned), palette, R.drawable.ic_nav_pin) }
                                items(grouped.pinned, key = { "pinned:${it.id}" }) { ChatRow(it, showProject = true) }
                            }
                            val recent = sessions.filter { it.id !in pinned && it.id !in archived }
                            if (recent.isNotEmpty() && activeKind == ConversationKind.CHAT) {
                                item {
                                    AuraSectionLabel(
                                        uiContext.getString(R.string.ui_recent_conversations),
                                        palette,
                                        R.drawable.ic_nav_chat,
                                    )
                                }
                                items(recent, key = { "chat:${it.id}" }) { ChatRow(it, showProject = true) }
                            } else if (recent.isNotEmpty()) {
                                item {
                                    AuraSectionLabel(
                                        uiContext.getString(
                                            if (activeKind == ConversationKind.WORK) R.string.conversation_recent_work_sessions
                                            else R.string.conversation_recent_code_chats,
                                        ),
                                        palette,
                                        if (activeKind == ConversationKind.WORK) R.drawable.ic_nav_work else R.drawable.ic_nav_code,
                                    )
                                }
                                val byWorkspace = recent.groupBy { chat -> chat.projectId?.takeIf { id -> projects.any { it.id == id } } ?: "" }
                                for ((workspaceId, chats) in byWorkspace) {
                                    val workspace = projects.firstOrNull { it.id == workspaceId }
                                    val open = workspaceId !in collapsedWorkspaces
                                    item(key = "workspace:$workspaceId") {
                                        AuraWorkspaceHeaderRow(
                                            workspace = workspace,
                                            count = chats.size,
                                            open = open,
                                            holdsSelection = !open && chats.any { it.id == selectedSession },
                                            palette = palette,
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = expressiveEffectsSpec(),
                                                placementSpec = expressiveSpatialSpec(),
                                                fadeOutSpec = expressiveEffectsSpec(),
                                            ),
                                        ) {
                                            collapsedWorkspaces = if (open) collapsedWorkspaces + workspaceId else collapsedWorkspaces - workspaceId
                                        }
                                    }
                                    if (open) {
                                        items(chats, key = { "chat:${it.id}" }) {
                                            Box(
                                                Modifier.animateItem(
                                                    fadeInSpec = expressiveEffectsSpec(),
                                                    placementSpec = expressiveSpatialSpec(),
                                                    fadeOutSpec = expressiveEffectsSpec(),
                                                ),
                                            ) {
                                                ChatRow(it, indented = true)
                                            }
                                        }
                                    }
                                }
                            }
                            if (recent.isEmpty() && grouped.pinned.isEmpty()) item {
                                AuraEmptyState(
                                    iconRes = when (activeKind) {
                                        ConversationKind.CODE -> R.drawable.ic_nav_code
                                        ConversationKind.CHAT -> R.drawable.ic_nav_chat
                                        ConversationKind.WORK -> R.drawable.ic_nav_work
                                    },
                                    message = uiContext.getString(R.string.ui_your_conversations_will_appear_here),
                                    palette = palette,
                                )
                            }
                        }
                        if (short) item { FooterDock() }
                    }
                    if (!short) FooterDock()
                }
                SwipeDismissibleSnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (short) 8.dp else footerHeight + 8.dp),
                )
            }
        }
    }
}
