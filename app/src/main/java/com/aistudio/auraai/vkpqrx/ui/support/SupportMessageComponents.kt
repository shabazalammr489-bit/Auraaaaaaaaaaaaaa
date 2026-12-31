package Shabaz.aura.ai.ui.support

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.data.support.SupportAttachmentMeta
import Shabaz.aura.ai.data.support.SupportAudioPlayer
import Shabaz.aura.ai.data.support.SupportDeliveryStatus
import Shabaz.aura.ai.data.support.SupportMessage
import Shabaz.aura.ai.data.support.SupportMessageType
import Shabaz.aura.ai.data.support.SupportStorageService
import Shabaz.aura.ai.data.support.formatAudioDuration
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val avatarMemoryCache = ConcurrentHashMap<String, Bitmap>()

@Composable
internal fun SupportAvatar(
    photoUrl: String?,
    name: String,
    size: Dp = 36.dp,
    accent: Color? = null,
) {
    val tokens = LocalAuraThemeTokens.current
    val resolvedAccent = accent ?: tokens.accent
    val bitmap by produceState<Bitmap?>(initialValue = photoUrl?.let { avatarMemoryCache[it] }, photoUrl) {
        val url = photoUrl?.takeIf { it.startsWith("https://", ignoreCase = true) } ?: return@produceState
        avatarMemoryCache[url]?.let {
            value = it
            return@produceState
        }
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as? HttpURLConnection) ?: return@runCatching null
                conn.connectTimeout = 4_000
                conn.readTimeout = 4_000
                conn.instanceFollowRedirects = true
                conn.inputStream.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
        if (fetched != null) {
            avatarMemoryCache[url] = fetched
            value = fetched
        }
    }

    val initials = remember(name) {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.isEmpty() -> "U"
            parts.size == 1 -> parts.first().take(2).uppercase(Locale.US)
            else -> "${parts.first().first()}${parts.last().first()}".uppercase(Locale.US)
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "$name avatar",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        Surface(
            modifier = Modifier.size(size),
            shape = CircleShape,
            color = resolvedAccent.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, resolvedAccent.copy(alpha = 0.35f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = resolvedAccent,
                )
            }
        }
    }
}

@Composable
internal fun SupportMessageBubble(
    message: SupportMessage,
    viewerIsAdmin: Boolean,
    storageService: SupportStorageService,
    audioPlayer: SupportAudioPlayer,
    activeAudioMessageId: String?,
    audioIsPlaying: Boolean,
    audioPositionMs: Long,
    audioDurationMs: Long,
    onImageClick: (SupportMessage) -> Unit,
    onCancelUpload: (SupportMessage) -> Unit,
    onRetryMessage: (SupportMessage) -> Unit,
    onDismissFailed: (SupportMessage) -> Unit,
    onFeedback: (String) -> Unit,
    canRetry: Boolean = message.type == SupportMessageType.TEXT,
) {
    val tokens = LocalAuraThemeTokens.current
    val isOutgoing = if (viewerIsAdmin) message.isFromAdmin else !message.isFromAdmin
    val align = if (isOutgoing) Alignment.End else Alignment.Start

    val bubbleColor = when {
        message.deliveryStatus == SupportDeliveryStatus.FAILED ->
            tokens.error.copy(alpha = if (tokens.isDark) 0.18f else 0.08f)
        isOutgoing ->
            if (tokens.isDark) Color(0xFF1A2D46) else Color(0xFFEAF2FF)
        else -> tokens.surface
    }
    val bubbleBorderColor = when {
        message.deliveryStatus == SupportDeliveryStatus.FAILED -> tokens.error.copy(alpha = 0.55f)
        isOutgoing -> tokens.accent.copy(alpha = if (tokens.isDark) 0.45f else 0.28f)
        else -> tokens.border
    }

    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isOutgoing) 18.dp else 4.dp,
        bottomEnd = if (isOutgoing) 4.dp else 18.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = align,
    ) {
        val senderCaption = when {
            message.isFromAdmin && !viewerIsAdmin -> "Aura Support"
            !message.isFromAdmin && viewerIsAdmin -> message.senderName.ifBlank { "User" }
            isOutgoing -> "You"
            else -> message.senderName.ifBlank { "Support" }
        }
        Text(
            text = senderCaption,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (message.isFromAdmin) tokens.accent else tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )

        Surface(
            modifier = Modifier
                .widthIn(min = 84.dp, max = 316.dp)
                .testTag("support_message_${message.id}"),
            shape = bubbleShape,
            color = bubbleColor,
            border = BorderStroke(1.dp, bubbleBorderColor),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (message.type) {
                    SupportMessageType.TEXT -> {
                        SupportMarkdownMessage(text = message.text)
                    }
                    SupportMessageType.IMAGE -> {
                        SupportImageBubbleBody(
                            message = message,
                            storageService = storageService,
                            onImageClick = { onImageClick(message) },
                        )
                        if (message.text.isNotBlank()) {
                            SupportMarkdownMessage(text = message.text)
                        }
                    }
                    SupportMessageType.VOICE -> {
                        SupportVoiceBubbleBody(
                            message = message,
                            storageService = storageService,
                            audioPlayer = audioPlayer,
                            isActive = activeAudioMessageId == message.id,
                            isPlaying = activeAudioMessageId == message.id && audioIsPlaying,
                            positionMs = if (activeAudioMessageId == message.id) audioPositionMs else 0L,
                            durationMs = if (activeAudioMessageId == message.id && audioDurationMs > 0L) {
                                audioDurationMs
                            } else {
                                message.attachment?.durationMs ?: 0L
                            },
                            onFeedback = onFeedback,
                        )
                    }
                    SupportMessageType.PDF,
                    SupportMessageType.WORD,
                    SupportMessageType.SPREADSHEET,
                    SupportMessageType.ZIP,
                    SupportMessageType.FILE -> {
                        SupportFileBubbleBody(
                            message = message,
                            storageService = storageService,
                            onFeedback = onFeedback,
                        )
                        if (message.text.isNotBlank()) {
                            SupportMarkdownMessage(text = message.text)
                        }
                    }
                }

                // Uploading progress & cancel
                if (message.deliveryStatus == SupportDeliveryStatus.UPLOADING) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { message.uploadProgress.coerceIn(0.02f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                            color = tokens.accent,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Uploading ${(message.uploadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            TextButton(
                                onClick = { onCancelUpload(message) },
                                modifier = Modifier.testTag("support_cancel_upload_${message.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = "Cancel upload",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        }
                    }
                }

                // Failed state & Retry
                if (message.deliveryStatus == SupportDeliveryStatus.FAILED) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = tokens.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = message.errorMessage ?: "Message failed to send.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.error,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            TextButton(onClick = { onDismissFailed(message) }) {
                                Text("Dismiss", color = tokens.textSecondary)
                            }
                            if (canRetry) {
                                TextButton(
                                    onClick = { onRetryMessage(message) },
                                    modifier = Modifier.testTag("support_retry_${message.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Retry", color = tokens.accent)
                                }
                            }
                        }
                    }
                }

                // Timestamp + Delivery/Read badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatSupportMsgTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textTertiary,
                    )
                    if (isOutgoing) {
                        Spacer(Modifier.width(6.dp))
                        val (statusIcon, statusTint, statusDesc) = when (message.deliveryStatus) {
                            SupportDeliveryStatus.SENDING, SupportDeliveryStatus.UPLOADING ->
                                Triple(Icons.Rounded.Schedule, tokens.textTertiary, "Sending")
                            SupportDeliveryStatus.SENT ->
                                Triple(Icons.Rounded.Check, tokens.textSecondary, "Sent")
                            SupportDeliveryStatus.DELIVERED ->
                                Triple(Icons.Rounded.DoneAll, tokens.textSecondary, "Delivered")
                            SupportDeliveryStatus.READ ->
                                Triple(Icons.Rounded.DoneAll, tokens.accent, "Read")
                            SupportDeliveryStatus.FAILED ->
                                Triple(Icons.Rounded.ErrorOutline, tokens.error, "Failed")
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = statusDesc,
                            tint = statusTint,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportImageBubbleBody(
    message: SupportMessage,
    storageService: SupportStorageService,
    onImageClick: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val meta = message.attachment
    val aspect = remember(meta?.width, meta?.height) {
        val w = meta?.width ?: 0
        val h = meta?.height ?: 0
        if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.6f, 2.2f) else 1.33f
    }

    val bitmapState by produceState<Pair<Bitmap?, String?>>(
        initialValue = null to null,
        message.id,
        meta?.storagePath,
    ) {
        value = withContext(Dispatchers.IO) {
            if (meta == null) return@withContext null to "Image unavailable"
            val cached = storageService.hasCachedFile(meta, message.id)
            if (cached != null) {
                val bmp = BitmapFactory.decodeFile(cached.absolutePath)
                if (bmp != null) return@withContext bmp to null
            }
            if (meta.storagePath.isBlank()) return@withContext null to null
            runCatching {
                val file = storageService.downloadAttachment(message.id, meta)
                val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: error("Invalid image data")
                bmp to null
            }.getOrElse { err ->
                null to (err.message ?: "Could not load image")
            }
        }
    }

    val bitmap = bitmapState.first
    val error = bitmapState.second

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 270.dp)
            .heightIn(min = 120.dp, max = 290.dp)
            .aspectRatio(aspect, matchHeightConstraintsFirst = false)
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.secondaryBackground)
            .clickable(enabled = meta?.storagePath?.isNotBlank() == true || bitmap != null, onClick = onImageClick)
            .testTag("support_image_thumb_${message.id}"),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = meta?.fileName ?: "Support image attachment",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            error != null -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = tokens.error)
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                    )
                }
            }
            else -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = tokens.accent)
            }
        }
    }
}

@Composable
private fun SupportVoiceBubbleBody(
    message: SupportMessage,
    storageService: SupportStorageService,
    audioPlayer: SupportAudioPlayer,
    isActive: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onFeedback: (String) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val meta = message.attachment
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            onClick = {
                if (meta == null) return@Surface
                val cached = storageService.hasCachedFile(meta, message.id)
                if (cached != null) {
                    audioPlayer.togglePlay(message.id, cached)
                } else if (!downloading && meta.storagePath.isNotBlank()) {
                    downloading = true
                    scope.launch {
                        val res = runCatching {
                            withContext(Dispatchers.IO) {
                                storageService.downloadAttachment(message.id, meta)
                            }
                        }
                        downloading = false
                        res.onSuccess { file ->
                            audioPlayer.togglePlay(message.id, file)
                        }.onFailure {
                            onFeedback(it.message ?: "Could not download voice message.")
                        }
                    }
                }
            },
            shape = CircleShape,
            color = tokens.accent,
            modifier = Modifier.size(48.dp).testTag("support_voice_play_${message.id}"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    downloading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                    isPlaying -> Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = "Pause voice message",
                        tint = Color.White,
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play voice message",
                        tint = Color.White,
                    )
                }
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Voice message",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                )
            }
            LinearProgressIndicator(
                progress = { if (isActive) progress else 0f },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = tokens.accent,
                trackColor = tokens.border,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isActive) {
                        "${formatAudioDuration(positionMs)} / ${formatAudioDuration(durationMs)}"
                    } else {
                        formatAudioDuration(durationMs)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                )
                if (meta != null && meta.sizeBytes > 0L) {
                    Text(
                        text = formatSupportBytes(meta.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textTertiary,
                    )
                }
            }
        }

        IconButton(
            enabled = !downloading && meta?.storagePath?.isNotBlank() == true,
            onClick = {
                val safeMeta = meta ?: return@IconButton
                downloading = true
                scope.launch {
                    val msg = withContext(Dispatchers.IO) {
                        runCatching {
                            val file = storageService.downloadAttachment(message.id, safeMeta)
                            storageService.saveFileToDownloads(file, safeMeta.mimeType).getOrThrow()
                        }.getOrElse { it.message ?: "Download failed." }
                    }
                    downloading = false
                    onFeedback(msg)
                }
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = "Download voice message",
                tint = tokens.iconColor,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SupportFileBubbleBody(
    message: SupportMessage,
    storageService: SupportStorageService,
    onFeedback: (String) -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val meta = message.attachment
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    val (badgeIcon, badgeColor, badgeLabel) = attachmentVisualSpec(message.type, tokens.accent, tokens.error, tokens.success, tokens.warning)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tokens.secondaryBackground,
        border = BorderStroke(1.dp, tokens.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(badgeColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = badgeLabel,
                        tint = badgeColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = meta?.fileName?.ifBlank { badgeLabel } ?: badgeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val extText = meta?.extension?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: badgeLabel
                    val sizeText = meta?.sizeBytes?.takeIf { it > 0L }?.let(::formatSupportBytes).orEmpty()
                    Text(
                        text = listOf(extText, sizeText).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                    )
                }
            }

            if (downloading) {
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = badgeColor,
                )
            }

            if (meta != null && meta.storagePath.isNotBlank() && message.deliveryStatus != SupportDeliveryStatus.UPLOADING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !downloading,
                        onClick = {
                            downloading = true
                            downloadProgress = 0.05f
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val file = storageService.downloadAttachment(message.id, meta) { p ->
                                            downloadProgress = p
                                        }
                                        storageService.saveFileToDownloads(file, meta.mimeType).getOrThrow()
                                    }
                                }
                                downloading = false
                                onFeedback(res.getOrElse { it.message ?: "Download failed." })
                            }
                        },
                        modifier = Modifier.testTag("support_file_save_${message.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                    TextButton(
                        enabled = !downloading,
                        onClick = {
                            downloading = true
                            downloadProgress = 0.05f
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val file = storageService.downloadAttachment(message.id, meta) { p ->
                                            downloadProgress = p
                                        }
                                        storageService.openFileWithSystemViewer(file, meta.mimeType).getOrThrow()
                                    }
                                }
                                downloading = false
                                res.onFailure {
                                    onFeedback(it.message ?: "No installed app can open ${meta.extension.uppercase(Locale.US)} files.")
                                }
                            }
                        },
                        modifier = Modifier.testTag("support_file_open_${message.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Open")
                    }
                }
            }
        }
    }
}

private fun attachmentVisualSpec(
    type: SupportMessageType,
    accent: Color,
    error: Color,
    success: Color,
    warning: Color,
): Triple<ImageVector, Color, String> = when (type) {
    SupportMessageType.PDF -> Triple(Icons.Rounded.PictureAsPdf, error, "PDF")
    SupportMessageType.WORD -> Triple(Icons.Rounded.Description, accent, "Word")
    SupportMessageType.SPREADSHEET -> Triple(Icons.Rounded.TableChart, success, "Spreadsheet")
    SupportMessageType.ZIP -> Triple(Icons.Rounded.FolderZip, warning, "ZIP Archive")
    else -> Triple(Icons.Rounded.AttachFile, accent, "File")
}

internal fun formatSupportBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

internal fun formatSupportMsgTime(epochMs: Long): String {
    if (epochMs <= 0L) return "Now"
    val now = System.currentTimeMillis()
    val oneDayMs = 24 * 60 * 60 * 1000L
    val pattern = if (now - epochMs > oneDayMs) "MMM d, HH:mm" else "HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
}
