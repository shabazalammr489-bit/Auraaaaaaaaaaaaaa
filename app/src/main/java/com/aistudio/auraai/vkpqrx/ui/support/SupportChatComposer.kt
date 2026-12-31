package Shabaz.aura.ai.ui.support

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.support.SupportAttachmentClassifier
import Shabaz.aura.ai.data.support.SupportAudioRecorder
import Shabaz.aura.ai.data.support.SupportMessageType
import Shabaz.aura.ai.data.support.SupportPermissions
import Shabaz.aura.ai.data.support.formatAudioDuration
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared Support Chat composer for both User and Admin screens.
 * For regular users, every input & attachment type reacts live to [permissions].
 * For admins ([isAdmin] == true), all message and attachment types remain enabled.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SupportChatComposer(
    isAdmin: Boolean,
    permissions: SupportPermissions,
    draftText: String,
    onDraftTextChange: (String) -> Unit,
    sending: Boolean,
    onSendText: (String) -> Unit,
    onSendAttachment: (SupportAttachmentClassifier.InspectedAttachment, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tokens = LocalAuraThemeTokens.current
    val scope = rememberCoroutineScope()

    val allowText = isAdmin || (permissions.supportOnline && permissions.text)
    val allowVoice = isAdmin || (permissions.supportOnline && permissions.voice)
    val allowImages = isAdmin || (permissions.supportOnline && permissions.images)
    val allowFiles = isAdmin || (permissions.supportOnline && permissions.files)
    val allowZip = isAdmin || (permissions.supportOnline && permissions.zip)

    val recorder = remember(context) { SupportAudioRecorder(context) }
    val isRecording by recorder.isRecording.collectAsStateWithLifecycle()
    val recordingElapsedMs by recorder.elapsedMs.collectAsStateWithLifecycle()
    val recorderError by recorder.error.collectAsStateWithLifecycle()

    var showMicPermissionDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancel()
        }
    }

    // Cancel active recording immediately if admin disables voice/support mid-recording
    LaunchedEffect(allowVoice, isRecording) {
        if (!allowVoice && isRecording) {
            recorder.cancel()
            onStatusMessage(
                if (!permissions.supportOnline) {
                    "Support went offline. Voice recording cancelled."
                } else {
                    "Voice messaging was disabled by support. Recording cancelled."
                },
            )
        }
    }

    LaunchedEffect(recorderError) {
        val msg = recorderError ?: return@LaunchedEffect
        onStatusMessage(msg)
        recorder.clearError()
    }

    fun finishAndSendRecording() {
        recorder.stop()
            .onSuccess { recorded ->
                scope.launch {
                    val inspected = withContext(Dispatchers.IO) {
                        SupportAttachmentClassifier.inspectLocalFile(
                            file = recorded.file,
                            declaredMimeType = "audio/mp4",
                            durationMs = recorded.durationMs,
                        )
                    }
                    inspected.onSuccess { att ->
                        recorded.file.delete()
                        if (!isAdmin && (!permissions.supportOnline || !permissions.voice)) {
                            onStatusMessage("Voice messaging is disabled.")
                        } else {
                            onSendAttachment(att, "")
                        }
                    }.onFailure { err ->
                        recorded.file.delete()
                        onStatusMessage(err.message ?: "Recorded audio is invalid.")
                    }
                }
            }
            .onFailure { err ->
                onStatusMessage(err.message ?: "Recording failed.")
            }
    }

    fun startVoiceRecordingWithCheck() {
        if (!allowVoice) {
            onStatusMessage(
                if (!permissions.supportOnline) "Support is currently offline."
                else "Voice messages are disabled by support.",
            )
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            recorder.start { finishAndSendRecording() }
                .onFailure { onStatusMessage(it.message ?: "Unable to access microphone.") }
        } else {
            showMicPermissionDialog = true
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            recorder.start { finishAndSendRecording() }
                .onFailure { onStatusMessage(it.message ?: "Unable to start recording.") }
        } else {
            showMicPermissionDialog = true
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!isAdmin && (!permissions.supportOnline || !permissions.images)) {
            onStatusMessage("Images are disabled by support.")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val inspected = withContext(Dispatchers.IO) {
                SupportAttachmentClassifier.inspectContentUri(context, uri)
            }
            inspected.onSuccess { att ->
                if (att.type != SupportMessageType.IMAGE) {
                    onStatusMessage("Selected item is not a valid image file.")
                } else {
                    val caption = if (allowText) draftText.trim() else ""
                    if (caption.isNotEmpty()) onDraftTextChange("")
                    onSendAttachment(att, caption)
                }
            }.onFailure { err ->
                onStatusMessage(err.message ?: "Could not attach image.")
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val inspected = withContext(Dispatchers.IO) {
                SupportAttachmentClassifier.inspectContentUri(context, uri)
            }
            inspected.onSuccess { att ->
                val allowed = when {
                    isAdmin -> true
                    att.type == SupportMessageType.ZIP -> allowZip
                    att.type == SupportMessageType.IMAGE -> allowImages
                    att.type == SupportMessageType.VOICE -> allowVoice
                    else -> allowFiles
                }
                if (!allowed) {
                    onStatusMessage("${att.type.label} uploads are currently disabled by support.")
                    return@onSuccess
                }
                val caption = if (allowText) draftText.trim() else ""
                if (caption.isNotEmpty()) onDraftTextChange("")
                onSendAttachment(att, caption)
            }.onFailure { err ->
                onStatusMessage(err.message ?: "Unsupported or invalid file.")
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!isAdmin && !allowZip) {
            onStatusMessage("ZIP uploads are currently disabled by support.")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val inspected = withContext(Dispatchers.IO) {
                SupportAttachmentClassifier.inspectContentUri(context, uri)
            }
            inspected.onSuccess { att ->
                if (att.type != SupportMessageType.ZIP) {
                    onStatusMessage("Please pick a valid .zip archive (classified as ${att.type.label}).")
                    return@onSuccess
                }
                val caption = if (allowText) draftText.trim() else ""
                if (caption.isNotEmpty()) onDraftTextChange("")
                onSendAttachment(att, caption)
            }.onFailure { err ->
                onStatusMessage(err.message ?: "Could not attach ZIP archive.")
            }
        }
    }

    if (showMicPermissionDialog) {
        val permGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        AlertDialog(
            onDismissRequest = { showMicPermissionDialog = false },
            title = { Text("Microphone Permission") },
            text = {
                Text(
                    if (permGranted) {
                        "Microphone access is ready."
                    } else {
                        "Aura needs microphone access only while you record a voice message for support."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicPermissionDialog = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                ) {
                    Text("Allow Mic")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showMicPermissionDialog = false
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    },
                                )
                            }
                        },
                    ) {
                        Text("Settings")
                    }
                    TextButton(onClick = { showMicPermissionDialog = false }) {
                        Text("Cancel")
                    }
                }
            },
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaceElevated,
        border = BorderStroke(1.dp, tokens.divider),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isAdmin && !permissions.supportOnline) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.warning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = tokens.warning,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.support_offline_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )
                    }
                }
            } else if (!isAdmin && !permissions.text) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.accent.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.support_text_disabled_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )
                    }
                }
            }

            // Attachment chips row — only show permitted tools (and show disabled indicators clearly for admin or when any attachment is enabled)
            val showAttachmentRow = allowImages || allowFiles || allowZip || allowVoice
            if (showAttachmentRow && !isRecording) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (allowImages) {
                        ComposerToolChip(
                            label = "Image",
                            icon = Icons.Rounded.Image,
                            tag = "support_attach_image",
                            onClick = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        )
                    }
                    if (allowFiles) {
                        ComposerToolChip(
                            label = "Document",
                            icon = Icons.Rounded.AttachFile,
                            tag = "support_attach_file",
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.ms-excel",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "text/csv",
                                        "text/plain",
                                        "application/json",
                                        "*/*",
                                    ),
                                )
                            },
                        )
                    }
                    if (allowZip) {
                        ComposerToolChip(
                            label = "ZIP",
                            icon = Icons.Rounded.FolderZip,
                            tag = "support_attach_zip",
                            onClick = {
                                zipPicker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "multipart/x-zip",
                                        "*/*",
                                    ),
                                )
                            },
                        )
                    }
                    if (allowVoice) {
                        ComposerToolChip(
                            label = "Voice",
                            icon = Icons.Rounded.Mic,
                            tag = "support_attach_voice",
                            onClick = ::startVoiceRecordingWithCheck,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isRecording) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = tokens.error.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(tokens.error),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Recording voice… ${formatAudioDuration(recordingElapsedMs)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "Tap Send when finished or Trash to cancel.",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                        IconButton(
                            onClick = { recorder.cancel() },
                            modifier = Modifier.testTag("support_voice_cancel"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Cancel voice recording",
                                tint = tokens.error,
                            )
                        }
                        Surface(
                            onClick = ::finishAndSendRecording,
                            shape = CircleShape,
                            color = tokens.accent,
                            modifier = Modifier.size(48.dp).testTag("support_voice_send"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop and send voice message",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            if (!isRecording && allowText) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { next ->
                            if (next.length <= SupportAttachmentClassifier.MAX_TEXT_CHARS) {
                                onDraftTextChange(next)
                            }
                        },
                        placeholder = {
                            Text(
                                text = if (isAdmin) {
                                    "Reply to user (Markdown supported)…"
                                } else {
                                    stringResource(R.string.support_composer_placeholder)
                                },
                                color = tokens.placeholder,
                            )
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = tokens.inputBackground,
                            focusedContainerColor = tokens.inputBackground,
                            unfocusedBorderColor = tokens.border,
                            focusedBorderColor = tokens.accent,
                            focusedTextColor = tokens.textPrimary,
                            unfocusedTextColor = tokens.textPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("support_message_input"),
                    )
                    val canSend = draftText.isNotBlank() && !sending
                    Surface(
                        onClick = {
                            if (canSend) onSendText(draftText)
                        },
                        enabled = canSend,
                        shape = CircleShape,
                        color = if (canSend) tokens.accent else tokens.border,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("support_send_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send support message",
                                tint = if (canSend) Color.White else tokens.textTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerToolChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    FilterChip(
        selected = false,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tokens.textPrimary,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tokens.accent,
                modifier = Modifier.size(16.dp),
            )
        },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = tokens.inputBackground,
            labelColor = tokens.textPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = false,
            borderColor = tokens.border,
        ),
        modifier = Modifier.testTag(tag),
    )
}
