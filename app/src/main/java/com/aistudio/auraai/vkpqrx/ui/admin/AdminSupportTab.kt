package Shabaz.aura.ai.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.HarnessApp
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.support.PermissionAuditLog
import Shabaz.aura.ai.data.support.SupportAudioPlayer
import Shabaz.aura.ai.data.support.SupportConversation
import Shabaz.aura.ai.data.support.SupportConversationStatus
import Shabaz.aura.ai.data.support.SupportDeliveryStatus
import Shabaz.aura.ai.data.support.SupportMessage
import Shabaz.aura.ai.data.support.SupportMessageType
import Shabaz.aura.ai.data.support.SupportPermissionKey
import Shabaz.aura.ai.data.support.SupportPermissions
import Shabaz.aura.ai.data.support.SupportStreamState
import Shabaz.aura.ai.ui.support.SupportAvatar
import Shabaz.aura.ai.ui.support.SupportChatComposer
import Shabaz.aura.ai.ui.support.SupportImageViewer
import Shabaz.aura.ai.ui.support.SupportMessageBubble
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class AdminSupportSubTab(val label: String) {
    CONVERSATIONS("Conversations"),
    PERMISSIONS("Permissions"),
}

private enum class AdminChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    OPEN("Open"),
    RESOLVED("Resolved"),
}

@Composable
internal fun AdminSupportTab(
    scope: CoroutineScope,
    initialConversationId: String? = null,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as HarnessApp).container
    val tokens = LocalAuraThemeTokens.current

    var retryKey by remember { mutableIntStateOf(0) }
    val conversationsState by remember(container, retryKey) { container.support.observeAllConversationsState() }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val conversations = (conversationsState as? SupportStreamState.Ready)?.value.orEmpty()

    val permissionsState by remember(container, retryKey) { container.support.observePermissionsState() }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val permissions = (permissionsState as? SupportStreamState.Ready)?.value ?: SupportPermissions()

    val permissionLogsState by remember(container, retryKey) { container.support.observePermissionLogsState(50) }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val permissionLogs = (permissionLogsState as? SupportStreamState.Ready)?.value.orEmpty()

    var subTab by rememberSaveable { mutableStateOf(AdminSupportSubTab.CONVERSATIONS) }
    var activeConversationId by rememberSaveable { mutableStateOf(initialConversationId) }

    LaunchedEffect(Unit) {
        container.support.initializeDefaultSettingsIfMissing(ADMIN_EMAIL)
    }

    LaunchedEffect(initialConversationId) {
        if (!initialConversationId.isNullOrBlank()) {
            subTab = AdminSupportSubTab.CONVERSATIONS
            activeConversationId = initialConversationId
        }
    }

    val openId = activeConversationId
    if (openId != null) {
        BackHandler { activeConversationId = null }
        val activeConv = conversations.firstOrNull { it.id == openId }
        AdminSupportConversationDetail(
            conversationId = openId,
            conversation = activeConv,
            permissions = permissions,
            scope = scope,
            onBack = { activeConversationId = null },
            onOpenPermissions = {
                activeConversationId = null
                subTab = AdminSupportSubTab.PERMISSIONS
            },
            onFeedback = onFeedback,
        )
        return
    }

    val totalUnread = remember(conversations) { conversations.sumOf { it.unreadForAdmin } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background),
    ) {
        // Sub-tab switcher: Conversations vs Realtime Permissions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdminSupportSubTab.entries.forEach { tab ->
                val selected = subTab == tab
                val countLabel = if (tab == AdminSupportSubTab.CONVERSATIONS && totalUnread > 0) {
                    " (${totalUnread})"
                } else {
                    ""
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { subTab = tab }
                        .testTag("admin_support_subtab_${tab.name.lowercase()}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) tokens.accent else tokens.surface,
                    border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (tab == AdminSupportSubTab.CONVERSATIONS) {
                                Icons.AutoMirrored.Rounded.Chat
                            } else {
                                Icons.Rounded.Tune
                            },
                            contentDescription = null,
                            tint = if (selected) auraContrastOn(tokens.accent) else tokens.iconColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${tab.label}$countLabel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        when (subTab) {
            AdminSupportSubTab.CONVERSATIONS -> AdminConversationsListView(
                conversationsState = conversationsState,
                conversations = conversations,
                supportOnline = permissions.supportOnline,
                onRetry = { retryKey++ },
                onOpenConversation = { cid -> activeConversationId = cid },
            )
            AdminSupportSubTab.PERMISSIONS -> AdminPermissionsDashboardView(
                permissions = permissions,
                logs = permissionLogs,
                logsError = (permissionLogsState as? SupportStreamState.Error)?.message,
                scope = scope,
                onRetryLogs = { retryKey++ },
                onFeedback = onFeedback,
            )
        }
    }
}

@Composable
private fun AdminConversationsListView(
    conversationsState: SupportStreamState<List<SupportConversation>>,
    conversations: List<SupportConversation>,
    supportOnline: Boolean,
    onRetry: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AdminChatFilter.ALL) }

    val filtered = remember(conversations, query, filter) {
        val q = query.trim()
        conversations
            .filter { conv ->
                when (filter) {
                    AdminChatFilter.ALL -> true
                    AdminChatFilter.UNREAD -> conv.unreadForAdmin > 0
                    AdminChatFilter.OPEN -> conv.status != SupportConversationStatus.RESOLVED
                    AdminChatFilter.RESOLVED -> conv.status == SupportConversationStatus.RESOLVED
                }
            }
            .filter { conv ->
                q.isEmpty() ||
                    conv.userName.contains(q, ignoreCase = true) ||
                    conv.userEmail.contains(q, ignoreCase = true) ||
                    conv.userId.contains(q, ignoreCase = true) ||
                    conv.lastMessage.contains(q, ignoreCase = true)
            }
            .sortedByDescending { it.updatedAt }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header_summary") {
            val unreadTotal = conversations.sumOf { it.unreadForAdmin }
            val openCount = conversations.count { it.status != SupportConversationStatus.RESOLVED }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Support Inbox",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = "${conversations.size} threads · $openCount open · $unreadTotal unread",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                    }
                    AdminStatusPill(
                        text = if (supportOnline) "ONLINE" else "OFFLINE",
                        color = if (supportOnline) AdminPalette.Emerald else AdminPalette.Crimson,
                    )
                }
            }
        }

        item(key = "search_bar") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Search user name, email, UID, or message",
                        color = tokens.placeholder,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = tokens.iconColor,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = tokens.iconColor,
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = tokens.inputBackground,
                    focusedContainerColor = tokens.inputBackground,
                    unfocusedBorderColor = tokens.border,
                    focusedBorderColor = tokens.accent,
                    focusedTextColor = tokens.textPrimary,
                    unfocusedTextColor = tokens.textPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_support_search_input"),
            )
        }

        item(key = "filter_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AdminChatFilter.entries.forEach { option ->
                    val selected = filter == option
                    val badgeCount = when (option) {
                        AdminChatFilter.ALL -> conversations.size
                        AdminChatFilter.UNREAD -> conversations.count { it.unreadForAdmin > 0 }
                        AdminChatFilter.OPEN -> conversations.count { it.status != SupportConversationStatus.RESOLVED }
                        AdminChatFilter.RESOLVED -> conversations.count { it.status == SupportConversationStatus.RESOLVED }
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { filter = option }
                            .testTag("admin_support_filter_${option.name.lowercase()}"),
                        shape = RoundedCornerShape(50),
                        color = if (selected) tokens.accent else tokens.secondaryBackground,
                        border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                    ) {
                        Text(
                            text = "${option.label} ($badgeCount)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        when {
            conversationsState is SupportStreamState.Loading -> {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = tokens.accent)
                            Text(
                                text = "Loading support conversations…",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }
            }
            conversationsState is SupportStreamState.Error -> {
                item(key = "error") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = tokens.error.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = tokens.error,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "Could not load support inbox",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = conversationsState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                            Button(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
            }
            filtered.isEmpty() -> {
                item(key = "empty") {
                    AdminEmptyState(
                        icon = Icons.Rounded.SupportAgent,
                        title = if (conversations.isEmpty()) "No support conversations yet" else "No matching threads",
                        subtitle = if (conversations.isEmpty()) {
                            "When authenticated users message Aura Support, their conversations appear here in real time."
                        } else {
                            "Try clearing your search query or switching conversation filters."
                        },
                    )
                }
            }
            else -> {
                items(filtered, key = { it.id }) { conv ->
                    AdminConversationCard(
                        conversation = conv,
                        onClick = { onOpenConversation(conv.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminConversationCard(
    conversation: SupportConversation,
    onClick: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val hasUnread = conversation.unreadForAdmin > 0
    val statusColor = when (conversation.status) {
        SupportConversationStatus.OPEN -> AdminPalette.Indigo
        SupportConversationStatus.PENDING -> AdminPalette.Amber
        SupportConversationStatus.RESOLVED -> AdminPalette.Emerald
    }
    val displayName = conversation.userName.ifBlank {
        conversation.userEmail.substringBefore("@").ifBlank { "Aura User" }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("admin_support_thread_${conversation.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (hasUnread) tokens.accent.copy(alpha = 0.06f) else tokens.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasUnread) tokens.accent.copy(alpha = 0.45f) else tokens.border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SupportAvatar(
                photoUrl = conversation.userPhotoUrl,
                name = displayName,
                size = 44.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatShortTimestamp(conversation.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasUnread) tokens.accent else tokens.textTertiary,
                    )
                }

                Text(
                    text = buildString {
                        if (conversation.userEmail.isNotBlank()) {
                            append(conversation.userEmail)
                            append(" · ")
                        }
                        append(conversation.userId.take(10))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = messageTypeIcon(conversation.lastMessageType),
                        contentDescription = null,
                        tint = tokens.iconColor,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = conversation.lastMessage.ifBlank { "New support conversation" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (hasUnread) FontWeight.Medium else FontWeight.Normal,
                        color = if (hasUnread) tokens.textPrimary else tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AdminStatusPill(
                        text = conversation.status.label.uppercase(Locale.US),
                        color = statusColor,
                    )
                    if (hasUnread) {
                        Surface(
                            shape = CircleShape,
                            color = tokens.accent,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MarkChatUnread,
                                    contentDescription = "Unread messages",
                                    tint = auraContrastOn(tokens.accent),
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "${conversation.unreadForAdmin}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = auraContrastOn(tokens.accent),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSupportConversationDetail(
    conversationId: String,
    conversation: SupportConversation?,
    permissions: SupportPermissions,
    scope: CoroutineScope,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as HarnessApp).container
    val tokens = LocalAuraThemeTokens.current
    val currentUser by container.auth.currentUser.collectAsStateWithLifecycle()

    var detailRetryKey by remember(conversationId) { mutableIntStateOf(0) }
    val livePermissions by rememberUpdatedState(permissions)
    val liveConversation by remember(container, conversationId, detailRetryKey) {
        container.support.observeConversationState(conversationId)
    }.collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)

    val resolvedConv = (liveConversation as? SupportStreamState.Ready)?.value ?: conversation
    val messagesState by remember(container, conversationId, detailRetryKey) {
        container.support.observeMessagesState(conversationId)
    }.collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val messages = (messagesState as? SupportStreamState.Ready)?.value.orEmpty()

    val audioPlayer = remember { SupportAudioPlayer() }
    val activeAudioId by audioPlayer.activeMessageId.collectAsStateWithLifecycle()
    val audioPlaying by audioPlayer.isPlaying.collectAsStateWithLifecycle()
    val audioPositionMs by audioPlayer.positionMs.collectAsStateWithLifecycle()
    val audioDurationMs by audioPlayer.durationMs.collectAsStateWithLifecycle()
    val audioError by audioPlayer.error.collectAsStateWithLifecycle()

    DisposableEffect(conversationId) {
        container.activeSupportConversationId.value = conversationId
        onDispose {
            if (container.activeSupportConversationId.value == conversationId) {
                container.activeSupportConversationId.value = null
            }
            audioPlayer.release()
        }
    }

    LaunchedEffect(audioError) {
        val err = audioError ?: return@LaunchedEffect
        onFeedback(err)
    }

    LaunchedEffect(conversationId, messages) {
        val hasUnread = (resolvedConv?.unreadForAdmin ?: 0) > 0 ||
            messages.any { !it.isFromAdmin && it.deliveryStatus != SupportDeliveryStatus.READ }
        if (hasUnread) {
            container.support.markConversationRead(conversationId, readerRole = "admin", messages = messages)
        }
    }

    var draftText by rememberSaveable(conversationId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var statusBusy by remember { mutableStateOf(false) }
    var viewerImageId by remember { mutableStateOf<String?>(null) }

    val imageMessages = remember(messages) {
        messages.filter { it.type == SupportMessageType.IMAGE && it.attachment?.storagePath?.isNotBlank() == true }
    }

    val listState = rememberLazyListState()
    val nearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            layout.totalItemsCount <= 1 || lastVisible >= layout.totalItemsCount - 3
        }
    }
    var didInitialScroll by remember(conversationId) { mutableStateOf(false) }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && (!didInitialScroll || nearBottom)) {
            didInitialScroll = true
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val displayName = resolvedConv?.userName?.ifBlank { null }
        ?: resolvedConv?.userEmail?.substringBefore("@")?.ifBlank { null }
        ?: "User ${conversationId.take(8)}"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.secondaryBackground),
    ) {
        // Conversation Header
        Surface(
            color = tokens.surface,
            border = BorderStroke(0.dp, Color.Transparent),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_support_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to conversations",
                            tint = tokens.textPrimary,
                        )
                    }
                    SupportAvatar(
                        photoUrl = resolvedConv?.userPhotoUrl,
                        name = displayName,
                        size = 38.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = resolvedConv?.userEmail?.ifBlank { conversationId } ?: conversationId,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val currentStatus = resolvedConv?.status ?: SupportConversationStatus.OPEN
                    val nextStatus = if (currentStatus == SupportConversationStatus.RESOLVED) {
                        SupportConversationStatus.OPEN
                    } else {
                        SupportConversationStatus.RESOLVED
                    }
                    val pillColor = if (currentStatus == SupportConversationStatus.RESOLVED) {
                        AdminPalette.Emerald
                    } else {
                        AdminPalette.Indigo
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !statusBusy) {
                                statusBusy = true
                                scope.launch {
                                    container.support.setConversationStatus(conversationId, nextStatus)
                                        .onSuccess {
                                            onFeedback("Marked conversation as ${nextStatus.label}.")
                                        }
                                        .onFailure { err ->
                                            onFeedback(err.message ?: "Failed to update status.")
                                        }
                                    statusBusy = false
                                }
                            }
                            .testTag("admin_support_status_toggle"),
                        shape = RoundedCornerShape(50),
                        color = pillColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, pillColor.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (statusBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp,
                                    color = pillColor,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = pillColor,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = if (currentStatus == SupportConversationStatus.RESOLVED) "Reopen" else "Resolve",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = pillColor,
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(tokens.divider),
                )
            }
        }

        // Quick visibility strip showing user's current active permissions
        Surface(
            color = tokens.surface.copy(alpha = 0.92f),
            border = BorderStroke(0.dp, Color.Transparent),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPermissions)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val summary = buildList {
                    if (!permissions.supportOnline) add("User Offline")
                    if (permissions.text) add("Text")
                    if (permissions.voice) add("Voice")
                    if (permissions.images) add("Images")
                    if (permissions.files) add("Files")
                    if (permissions.zip) add("ZIP")
                }.joinToString(" · ").ifBlank { "All user inputs disabled" }
                Text(
                    text = "Admin unrestricted · User: $summary",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Permissions",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accent,
                )
            }
        }

        // Messages area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val detailError = (messagesState as? SupportStreamState.Error)?.message
            when {
                detailError != null && messages.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = tokens.error,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "Could not load conversation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = detailError,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                        Button(onClick = { detailRetryKey++ }) { Text("Retry") }
                    }
                }
                messagesState is SupportStreamState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = tokens.accent)
                    }
                }
                messages.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AdminEmptyState(
                            icon = Icons.AutoMirrored.Rounded.Chat,
                            title = "No messages yet",
                            subtitle = "Send a reply or attachment to start assisting $displayName.",
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            SupportMessageBubble(
                                message = msg,
                                viewerIsAdmin = true,
                                storageService = container.supportStorage,
                                audioPlayer = audioPlayer,
                                activeAudioMessageId = activeAudioId,
                                audioIsPlaying = audioPlaying,
                                audioPositionMs = audioPositionMs,
                                audioDurationMs = audioDurationMs,
                                canRetry = container.support.canRetryMessage(msg),
                                onImageClick = { clicked -> viewerImageId = clicked.id },
                                onCancelUpload = { cancelled ->
                                    container.support.cancelPendingUpload(conversationId, cancelled.id)
                                },
                                onRetryMessage = { failed ->
                                    val adminUser = currentUser ?: return@SupportMessageBubble
                                    scope.launch {
                                        container.support.retryFailedMessage(
                                            failed = failed,
                                            senderEmail = adminUser.email.orEmpty(),
                                            latestPermissionsProvider = { livePermissions },
                                            existingConversation = resolvedConv,
                                        ).onFailure { err ->
                                            onFeedback(err.message ?: "Retry failed.")
                                        }
                                    }
                                },
                                onDismissFailed = { failed ->
                                    container.support.dismissFailedMessage(conversationId, failed.id)
                                },
                                onFeedback = onFeedback,
                            )
                        }
                    }
                }
            }
        }

        // Unrestricted Admin Composer
        SupportChatComposer(
            isAdmin = true,
            permissions = permissions,
            draftText = draftText,
            onDraftTextChange = { draftText = it },
            sending = sending,
            onSendText = { textToSend ->
                val adminUser = currentUser ?: return@SupportChatComposer
                sending = true
                draftText = ""
                scope.launch {
                    val res = container.support.sendTextMessage(
                        conversationId = conversationId,
                        senderId = adminUser.userId,
                        senderRole = "admin",
                        senderName = adminUser.displayName?.ifBlank { null } ?: "Aura Support",
                        senderEmail = adminUser.email.orEmpty(),
                        senderPhotoUrl = adminUser.photoUrl,
                        rawText = textToSend,
                        permissions = livePermissions,
                        existingConversation = resolvedConv,
                    )
                    sending = false
                    res.onFailure { err ->
                        onFeedback(err.message ?: "Could not send reply.")
                    }
                }
            },
            onSendAttachment = { inspected, caption ->
                val adminUser = currentUser ?: return@SupportChatComposer
                scope.launch {
                    val res = container.support.sendAttachmentMessage(
                        conversationId = conversationId,
                        senderId = adminUser.userId,
                        senderRole = "admin",
                        senderName = adminUser.displayName?.ifBlank { null } ?: "Aura Support",
                        senderEmail = adminUser.email.orEmpty(),
                        senderPhotoUrl = adminUser.photoUrl,
                        inspected = inspected,
                        captionText = caption,
                        latestPermissionsProvider = { livePermissions },
                        existingConversation = resolvedConv,
                    )
                    res.onFailure { err ->
                        onFeedback(err.message ?: "Attachment upload failed.")
                    }
                }
            },
            onStatusMessage = onFeedback,
        )
    }

    viewerImageId?.let { activeId ->
        val startIndex = imageMessages.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        SupportImageViewer(
            images = imageMessages,
            initialIndex = startIndex,
            storageService = container.supportStorage,
            onFeedback = onFeedback,
            onClose = { viewerImageId = null },
        )
    }
}

@Composable
private fun AdminPermissionsDashboardView(
    permissions: SupportPermissions,
    logs: List<PermissionAuditLog>,
    logsError: String?,
    scope: CoroutineScope,
    onRetryLogs: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as HarnessApp).container
    val tokens = LocalAuraThemeTokens.current
    val currentUser by container.auth.currentUser.collectAsStateWithLifecycle()

    var busyKeys by remember { mutableStateOf(setOf<SupportPermissionKey>()) }
    var lastSavedLabel by remember { mutableStateOf<String?>(null) }

    fun togglePermission(key: SupportPermissionKey, targetValue: Boolean) {
        if (key in busyKeys) return
        val expectedOld = permissions.isEnabled(key)
        val adminId = currentUser?.email?.ifBlank { currentUser?.userId } ?: ADMIN_EMAIL
        busyKeys = busyKeys + key
        scope.launch {
            val result = container.support.updatePermission(
                adminId = adminId,
                key = key,
                expectedOldValue = expectedOld,
                newValue = targetValue,
            )
            busyKeys = busyKeys - key
            result.onSuccess {
                lastSavedLabel = "${key.label}: ${if (targetValue) "Enabled" else "Disabled"}"
                onFeedback("Saved ${key.label} (${if (targetValue) "ON" else "OFF"})")
            }.onFailure { err ->
                onFeedback(err.message ?: "Failed to update ${key.label}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "perm_header") {
            AdminSectionHeader(
                title = "Realtime Support Permissions",
                subtitle = "Controls apply immediately to all user Support chats without blocking admin replies.",
                trailing = {
                    if (lastSavedLabel != null) {
                        AdminStatusPill("SAVED", AdminPalette.Emerald)
                    }
                },
            )
        }

        item(key = "master_availability") {
            AdminToggleCard(
                title = SupportPermissionKey.AVAILABILITY.label,
                subtitle = SupportPermissionKey.AVAILABILITY.description,
                icon = Icons.Rounded.PowerSettingsNew,
                accent = if (permissions.supportOnline) AdminPalette.Emerald else AdminPalette.Crimson,
                checked = permissions.supportOnline,
                busy = SupportPermissionKey.AVAILABILITY in busyKeys,
                onCheckedChange = { newVal -> togglePermission(SupportPermissionKey.AVAILABILITY, newVal) },
            )
        }

        item(key = "user_controls_header") {
            AdminSectionHeader(
                title = "User Message & Attachment Types",
                subtitle = "Independent from master online toggle. Defaults: Text ON, attachments OFF.",
            )
        }

        items(SupportPermissionKey.userToggles, key = { it.name }) { key ->
            val accent = when (key) {
                SupportPermissionKey.TEXT -> AdminPalette.Indigo
                SupportPermissionKey.VOICE -> AdminPalette.Violet
                SupportPermissionKey.FILES -> AdminPalette.Cyan
                SupportPermissionKey.IMAGES -> AdminPalette.Emerald
                SupportPermissionKey.ZIP -> AdminPalette.Amber
                SupportPermissionKey.AVAILABILITY -> AdminPalette.Emerald
            }
            val icon = when (key) {
                SupportPermissionKey.TEXT -> Icons.AutoMirrored.Rounded.Chat
                SupportPermissionKey.VOICE -> Icons.Rounded.Mic
                SupportPermissionKey.FILES -> Icons.Rounded.AttachFile
                SupportPermissionKey.IMAGES -> Icons.Rounded.Image
                SupportPermissionKey.ZIP -> Icons.Rounded.FolderZip
                SupportPermissionKey.AVAILABILITY -> Icons.Rounded.PowerSettingsNew
            }
            AdminToggleCard(
                title = key.label,
                subtitle = key.description,
                icon = icon,
                accent = accent,
                checked = permissions.isEnabled(key),
                busy = key in busyKeys,
                onCheckedChange = { newVal -> togglePermission(key, newVal) },
            )
        }

        item(key = "audit_header") {
            AdminSectionHeader(
                title = "Permission Change Audit Log",
                subtitle = "Recorded in /support/permissionLogs for every admin change.",
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }

        if (logsError != null && logs.isEmpty()) {
            item(key = "audit_error") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.error.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = logsError,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = onRetryLogs) { Text("Retry") }
                    }
                }
            }
        } else if (logs.isEmpty()) {
            item(key = "audit_empty") {
                AdminEmptyState(
                    icon = Icons.Rounded.History,
                    title = "No permission changes logged",
                    subtitle = "Toggle any permission above to create an audit log entry.",
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.surface,
                    border = BorderStroke(1.dp, tokens.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val permTitle = SupportPermissionKey.fromField(log.permission)?.label ?: log.permission
                            Text(
                                text = permTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "${log.adminId} · ${fmtDate(log.timestamp)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        AdminStatusPill(
                            text = "${if (log.oldValue) "ON" else "OFF"} -> ${if (log.newValue) "ON" else "OFF"}",
                            color = if (log.newValue) AdminPalette.Emerald else AdminPalette.Amber,
                        )
                    }
                }
            }
        }
    }
}

private fun messageTypeIcon(type: SupportMessageType): ImageVector = when (type) {
    SupportMessageType.TEXT -> Icons.AutoMirrored.Rounded.Chat
    SupportMessageType.VOICE -> Icons.Rounded.Mic
    SupportMessageType.IMAGE -> Icons.Rounded.Image
    SupportMessageType.PDF -> Icons.Rounded.PictureAsPdf
    SupportMessageType.WORD -> Icons.Rounded.Description
    SupportMessageType.SPREADSHEET -> Icons.Rounded.TableChart
    SupportMessageType.ZIP -> Icons.Rounded.FolderZip
    SupportMessageType.FILE -> Icons.Rounded.AttachFile
}

private fun formatShortTimestamp(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
}
