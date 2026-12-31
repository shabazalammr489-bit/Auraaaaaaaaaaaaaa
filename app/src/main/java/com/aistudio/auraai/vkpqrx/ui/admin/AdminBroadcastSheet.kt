package Shabaz.aura.ai.ui.admin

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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.ui.AuraBroadcastPopupCard
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

private data class BroadcastPreset(
    val chipLabel: String,
    val title: String,
    val body: String,
    val level: String,
)

private val broadcastPresets = listOf(
    BroadcastPreset(
        chipLabel = "Maintenance",
        title = "Scheduled Maintenance",
        body = "We are performing brief system maintenance to improve speed and reliability. AI services will return shortly.",
        level = "warning",
    ),
    BroadcastPreset(
        chipLabel = "New Update",
        title = "New Aura AI Update Live",
        body = "A new version with faster responses and improved controls is now available. Restart the app for the latest experience.",
        level = "info",
    ),
    BroadcastPreset(
        chipLabel = "Restored",
        title = "All Systems Operational",
        body = "Service interruption has been resolved. Thank you for your patience—Aura AI is back at full speed.",
        level = "success",
    ),
    BroadcastPreset(
        chipLabel = "Critical Alert",
        title = "Important Service Notice",
        body = "We detected an issue affecting AI routing and are actively deploying a fix right now.",
        level = "critical",
    ),
)

@Composable
internal fun BroadcastPopupComposerDialog(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("info") }
    var published by remember { mutableStateOf(true) }
    var dismissible by remember { mutableStateOf(true) }
    var ctaLabel by remember { mutableStateOf("") }
    var ctaUrl by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!sending) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(24.dp),
            color = LocalAuraThemeTokens.current.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Broadcast Popup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Instant real-time popup for all active users",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { if (!sending) onDismiss() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close composer")
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(LocalAuraThemeTokens.current.divider),
                )

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Quick templates
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Quick Templates",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            broadcastPresets.forEach { preset ->
                                val c = levelColor(preset.level)
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            title = preset.title
                                            body = preset.body
                                            level = preset.level
                                            error = null
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = c.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, c.copy(alpha = 0.35f)),
                                ) {
                                    Text(
                                        text = preset.chipLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Severity selector
                    SeveritySelectorRow(selected = level, onSelect = { level = it })

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; error = null },
                        label = { Text("Headline") },
                        placeholder = { Text("e.g., Scheduled Maintenance") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("broadcast_title_input"),
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it; error = null },
                        label = { Text("Message body") },
                        placeholder = { Text("Clear details shown inside the popup…") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("broadcast_body_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = ctaLabel,
                            onValueChange = { ctaLabel = it },
                            label = { Text("Button label") },
                            placeholder = { Text("Optional") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = ctaUrl,
                            onValueChange = { ctaUrl = it; error = null },
                            label = { Text("Action URL") },
                            placeholder = { Text("https://…") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                        )
                    }

                    // Delivery switches
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, LocalAuraThemeTokens.current.border),
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Publish immediately", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("Pushes live via Firebase Realtime DB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = published, onCheckedChange = { published = it })
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .padding(vertical = 0.dp)
                                    .background(LocalAuraThemeTokens.current.divider),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Allow dismiss", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("Users can tap outside or close", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = dismissible, onCheckedChange = { dismissible = it })
                            }
                        }
                    }

                    // Live 1:1 preview
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Preview,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Live User Preview",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AuraBroadcastPopupCard(
                            title = title,
                            body = body,
                            level = level,
                            ctaLabel = if (ctaUrl.isNotBlank()) ctaLabel.ifBlank { "Open Link" } else "",
                            ctaUrl = ctaUrl,
                            dismissible = dismissible,
                            primaryLabel = if (dismissible) "Got it" else "Acknowledge",
                            isPreview = true,
                        )
                    }

                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Footer actions
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(LocalAuraThemeTokens.current.divider),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !sending,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Cancel")
                    }
                    val btnColor = levelColor(level)
                    val btnOnColor = auraContrastOn(btnColor)
                    Button(
                        enabled = !sending,
                        onClick = {
                            val trimmedTitle = title.trim()
                            val trimmedBody = body.trim()
                            val trimmedUrl = ctaUrl.trim()
                            if (trimmedTitle.isEmpty()) {
                                error = "Enter a broadcast headline."
                                return@Button
                            }
                            if (trimmedBody.isEmpty()) {
                                error = "Enter a broadcast message."
                                return@Button
                            }
                            if (trimmedUrl.isNotEmpty() &&
                                !trimmedUrl.startsWith("https://", ignoreCase = true) &&
                                !trimmedUrl.startsWith("http://", ignoreCase = true)
                            ) {
                                error = "Action URL must start with https:// or http://"
                                return@Button
                            }
                            sending = true
                            error = null
                            scope.launch {
                                runCatching {
                                    cloud.saveAnnouncement(
                                        id = null,
                                        title = trimmedTitle,
                                        body = trimmedBody,
                                        level = level,
                                        published = published,
                                        adminEmail = ADMIN_EMAIL,
                                        isPopup = true,
                                        ctaLabel = ctaLabel.trim(),
                                        ctaUrl = trimmedUrl,
                                        dismissible = dismissible,
                                    )
                                }.onSuccess {
                                    onSent(if (published) "Broadcast popup sent live." else "Broadcast saved as draft.")
                                    onDismiss()
                                }.onFailure {
                                    error = it.message ?: "Failed to publish broadcast popup."
                                }
                                sending = false
                            }
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("broadcast_publish_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = btnColor, contentColor = btnOnColor),
                    ) {
                        if (sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = btnOnColor,
                            )
                        } else {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (published) "Send Live" else "Save Draft", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeveritySelectorRow(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val options = listOf(
        Triple("info", "Info", Icons.Rounded.Info),
        Triple("success", "Success", Icons.Rounded.CheckCircle),
        Triple("warning", "Warning", Icons.Rounded.Warning),
        Triple("critical", "Critical", Icons.Rounded.GppBad),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (key, label, icon) ->
            val isSelected = selected.equals(key, ignoreCase = true)
            val color = levelColor(key)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(key) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) color.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) color else LocalAuraThemeTokens.current.border,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnnouncementsTab(
    cloud: AuraCloudRepository,
    scope: CoroutineScope,
    onOpenComposer: () -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<AuraCloudRepository.Announcement>>(emptyList()) }
    var last by remember { mutableStateOf(0L) }
    var previewing by remember { mutableStateOf<AuraCloudRepository.Announcement?>(null) }
    var deleting by remember { mutableStateOf<AuraCloudRepository.Announcement?>(null) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching {
                items = cloud.announcements()
                last = System.currentTimeMillis()
            }.onFailure { error = it.message ?: "Failed to load broadcasts" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(cloud) {
        cloud.announcementsFlow()
            .catch {
                error = it.message ?: "Live broadcast updates failed"
                loading = false
            }
            .collect { liveItems ->
                items = liveItems
                last = System.currentTimeMillis()
                loading = false
                error = null
            }
    }

    val liveCount = items.count { it.published }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AdminSyncBar(loading, error, last, ::load) }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Broadcast Center", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = "$liveCount active live popup${if (liveCount == 1) "" else "s"} · ${items.size} total",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = onOpenComposer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Compose")
                    }
                }
            }
        }
        if (items.isEmpty() && !loading) {
            item {
                AdminEmptyState(
                    icon = Icons.Rounded.Campaign,
                    title = "No broadcasts yet",
                    subtitle = "Tap Compose to launch a real-time popup announcement to all users.",
                )
            }
        }
        items(items, key = { it.id }) { a ->
            val accent = levelColor(a.level)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (a.published) accent.copy(alpha = 0.4f) else LocalAuraThemeTokens.current.border,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AdminStatusPill(
                            text = a.level.uppercase(),
                            color = accent,
                        )
                        AdminStatusPill(
                            text = if (a.published) "LIVE" else "DRAFT",
                            color = if (a.published) AdminPalette.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = fmtDate(a.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = a.title.ifBlank { "(Untitled)" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = a.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { previewing = a },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        cloud.saveAnnouncement(
                                            id = a.id,
                                            title = a.title,
                                            body = a.body,
                                            level = a.level,
                                            published = !a.published,
                                            adminEmail = ADMIN_EMAIL,
                                            isPopup = a.isPopup,
                                            ctaLabel = a.ctaLabel,
                                            ctaUrl = a.ctaUrl,
                                            dismissible = a.dismissible,
                                        )
                                    }.onFailure { error = it.message ?: "Could not update broadcast." }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (a.published) Icons.Rounded.PublicOff else Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (a.published) "Pause" else "Go Live", maxLines = 1)
                        }
                        IconButton(onClick = { deleting = a }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete broadcast",
                                tint = AdminPalette.Crimson,
                            )
                        }
                    }
                }
            }
        }
    }

    previewing?.let { a ->
        Dialog(onDismissRequest = { previewing = null }) {
            AuraBroadcastPopupCard(
                title = a.title,
                body = a.body,
                level = a.level,
                ctaLabel = if (a.ctaUrl.isNotBlank()) a.ctaLabel.ifBlank { "Open Link" } else "",
                ctaUrl = a.ctaUrl,
                dismissible = a.dismissible,
                primaryLabel = "Close Preview",
                isPreview = true,
                onDismiss = { previewing = null },
                onActionClick = { previewing = null },
            )
        }
    }

    deleting?.let { a ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete broadcast?") },
            text = { Text("\"${a.title}\" will be removed from Firebase Realtime Database.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            runCatching { cloud.deleteAnnouncement(a.id, ADMIN_EMAIL) }
                                .onFailure { error = it.message ?: "Could not delete broadcast." }
                            deleting = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AdminPalette.Crimson, contentColor = auraContrastOn(AdminPalette.Crimson)),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
