package Shabaz.aura.ai.ui.support

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.AppContainer
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.support.SupportAudioPlayer
import Shabaz.aura.ai.data.support.SupportConversationStatus
import Shabaz.aura.ai.data.support.SupportMessage
import Shabaz.aura.ai.data.support.SupportMessageType
import Shabaz.aura.ai.data.support.SupportPermissions
import Shabaz.aura.ai.data.support.SupportStreamState
import Shabaz.aura.ai.ui.common.SwipeDismissibleSnackbarHost
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import kotlinx.coroutines.launch

/**
 * Fullscreen User Support ChatView backed by Firebase Realtime Database + Storage.
 * Reuses Aura Light & Dark theme tokens and enforces realtime permission rules.
 */
@Composable
fun SupportChatScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentUser by container.auth.currentUser.collectAsStateWithLifecycle()

    val uid = currentUser?.userId.orEmpty()
    if (uid.isBlank()) {
        Surface(modifier = Modifier.fillMaxSize(), color = tokens.background) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SupportAgent,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = "Sign in to chat with Support",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                    )
                    Button(onClick = onBack) { Text("Back") }
                }
            }
        }
        return
    }

    var retryKey by remember { mutableIntStateOf(0) }
    val permissionsState by remember(container, retryKey) { container.support.observePermissionsState() }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val permissions = (permissionsState as? SupportStreamState.Ready)?.value ?: SupportPermissions()
    val livePermissions by rememberUpdatedState(permissions)

    val rtdbConnected by remember(container) { container.support.observeConnection() }
        .collectAsStateWithLifecycle(initialValue = true)
    val conversationState by remember(container, uid, retryKey) { container.support.observeConversationState(uid) }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val conversation = (conversationState as? SupportStreamState.Ready)?.value
    val messagesState by remember(container, uid, retryKey) { container.support.observeMessagesState(uid) }
        .collectAsStateWithLifecycle(initialValue = SupportStreamState.Loading)
    val messages = (messagesState as? SupportStreamState.Ready)?.value.orEmpty()

    val audioPlayer = remember { SupportAudioPlayer() }
    val activeAudioId by audioPlayer.activeMessageId.collectAsStateWithLifecycle()
    val audioPlaying by audioPlayer.isPlaying.collectAsStateWithLifecycle()
    val audioPositionMs by audioPlayer.positionMs.collectAsStateWithLifecycle()
    val audioDurationMs by audioPlayer.durationMs.collectAsStateWithLifecycle()
    val audioError by audioPlayer.error.collectAsStateWithLifecycle()

    DisposableEffect(uid) {
        container.activeSupportConversationId.value = uid
        onDispose {
            if (container.activeSupportConversationId.value == uid) {
                container.activeSupportConversationId.value = null
            }
            audioPlayer.release()
        }
    }

    LaunchedEffect(audioError) {
        val err = audioError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
    }

    // Mark incoming admin messages as read whenever viewing chat
    LaunchedEffect(uid, messages) {
        val hasUnread = (conversation?.unreadForUser ?: 0) > 0 ||
            messages.any { it.isFromAdmin && it.deliveryStatus != Shabaz.aura.ai.data.support.SupportDeliveryStatus.READ }
        if (hasUnread) {
            container.support.markConversationRead(uid, readerRole = "user", messages = messages)
        }
    }

    var draftText by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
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
    var didInitialScroll by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && (!didInitialScroll || nearBottom)) {
            didInitialScroll = true
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = tokens.background,
        snackbarHost = { SwipeDismissibleSnackbarHost(snackbarHostState) },
        topBar = {
            SupportChatHeader(
                supportOnline = permissions.supportOnline,
                rtdbConnected = rtdbConnected,
                status = conversation?.status,
                onBack = onBack,
            )
        },
        bottomBar = {
            SupportChatComposer(
                isAdmin = false,
                permissions = permissions,
                draftText = draftText,
                onDraftTextChange = { draftText = it },
                sending = sending,
                onSendText = { textToSend ->
                    val user = currentUser ?: return@SupportChatComposer
                    sending = true
                    draftText = ""
                    scope.launch {
                        val res = container.support.sendTextMessage(
                            conversationId = uid,
                            senderId = user.userId,
                            senderRole = "user",
                            senderName = user.displayName.orEmpty(),
                            senderEmail = user.email.orEmpty(),
                            senderPhotoUrl = user.photoUrl,
                            rawText = textToSend,
                            permissions = permissions,
                            existingConversation = conversation,
                        )
                        sending = false
                        res.onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "Could not send message.")
                        }
                    }
                },
                onSendAttachment = { inspected, caption ->
                    val user = currentUser ?: return@SupportChatComposer
                    scope.launch {
                        val res = container.support.sendAttachmentMessage(
                            conversationId = uid,
                            senderId = user.userId,
                            senderRole = "user",
                            senderName = user.displayName.orEmpty(),
                            senderEmail = user.email.orEmpty(),
                            senderPhotoUrl = user.photoUrl,
                            inspected = inspected,
                            captionText = caption,
                            latestPermissionsProvider = { livePermissions },
                            existingConversation = conversation,
                        )
                        res.onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "Attachment upload failed.")
                        }
                    }
                },
                onStatusMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.secondaryBackground)
                .padding(padding),
        ) {
            val streamError = (messagesState as? SupportStreamState.Error)?.message
                ?: (permissionsState as? SupportStreamState.Error)?.message
                ?: (conversationState as? SupportStreamState.Error)?.message
            when {
                streamError != null && messages.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = tokens.error,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "Could not load support chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = streamError,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Button(
                            onClick = { retryKey++ },
                            modifier = Modifier.testTag("support_stream_retry"),
                        ) {
                            Text("Retry")
                        }
                    }
                }
                messagesState is SupportStreamState.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = tokens.accent)
                        Text(
                            text = "Connecting to Aura Support…",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
                messages.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(tokens.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HeadsetMic,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.support_chat_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = "Send a message below to connect directly with our support team. Replies update here in real time.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                                viewerIsAdmin = false,
                                storageService = container.supportStorage,
                                audioPlayer = audioPlayer,
                                activeAudioMessageId = activeAudioId,
                                audioIsPlaying = audioPlaying,
                                audioPositionMs = audioPositionMs,
                                audioDurationMs = audioDurationMs,
                                canRetry = container.support.canRetryMessage(msg),
                                onImageClick = { clicked -> viewerImageId = clicked.id },
                                onCancelUpload = { cancelled ->
                                    container.support.cancelPendingUpload(uid, cancelled.id)
                                },
                                onRetryMessage = { failed ->
                                    val user = currentUser ?: return@SupportMessageBubble
                                    scope.launch {
                                        container.support.retryFailedMessage(
                                            failed = failed,
                                            senderEmail = user.email.orEmpty(),
                                            latestPermissionsProvider = { livePermissions },
                                            existingConversation = conversation,
                                        ).onFailure { err ->
                                            snackbarHostState.showSnackbar(err.message ?: "Retry failed.")
                                        }
                                    }
                                },
                                onDismissFailed = { failed ->
                                    container.support.dismissFailedMessage(uid, failed.id)
                                },
                                onFeedback = { fb ->
                                    scope.launch { snackbarHostState.showSnackbar(fb) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    viewerImageId?.let { activeId ->
        val startIndex = imageMessages.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        SupportImageViewer(
            images = imageMessages,
            initialIndex = startIndex,
            storageService = container.supportStorage,
            onFeedback = { fb -> scope.launch { snackbarHostState.showSnackbar(fb) } },
            onClose = { viewerImageId = null },
        )
    }
}

@Composable
private fun SupportChatHeader(
    supportOnline: Boolean,
    rtdbConnected: Boolean,
    status: SupportConversationStatus?,
    onBack: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val statusDotColor = when {
        !rtdbConnected -> tokens.warning
        supportOnline -> tokens.success
        else -> tokens.error
    }
    val statusLabel = when {
        !rtdbConnected -> stringResource(R.string.support_status_connecting)
        supportOnline -> stringResource(R.string.support_status_online)
        else -> stringResource(R.string.support_status_offline)
    }

    Surface(
        color = tokens.surface,
        border = BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
    ) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("support_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = tokens.textPrimary,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(tokens.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SupportAgent,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.support_chat_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Text(
                            text = "${stringResource(R.string.support_chat_subtitle)} · $statusLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (status != null) {
                    val pillColor = if (status == SupportConversationStatus.RESOLVED) tokens.success else tokens.accent
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, pillColor.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = status.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = pillColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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
}
