package Shabaz.aura.ai.ui.admin.theme

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import Shabaz.aura.ai.data.ThemeMode
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.ui.chat.components.UserBubble
import Shabaz.aura.ai.ui.chat.components.rememberAuraChatPalette
import Shabaz.aura.ai.ui.rememberAuraDrawerPalette
import Shabaz.aura.ai.ui.theme.HarnessTheme
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.LocalGlobalThemeStyle

private enum class PreviewAppScreen(val label: String) {
    HOME("Home"),
    CHAT("AI Chat"),
    SIDEBAR("Sidebar"),
    SETTINGS("Settings & Profile"),
    COMPONENTS("Popups & UI"),
}

/**
 * Isolated full-app interactive live preview sandbox.
 *
 * Strictly isolates [previewTheme] inside its own child [HarnessTheme] with
 * `updateSystemBars = false`, guaranteeing the live Aura AI application never
 * mutates while browsing, switching screens, toggling light/dark, or testing controls.
 * Publishing happens only on explicit administrator confirmation via [onRequestApply].
 */
@Composable
internal fun FullAppThemePreviewDialog(
    previewTheme: GlobalThemeConfig,
    onExitPreview: () -> Unit,
    onRequestApply: (GlobalThemeConfig) -> Unit,
) {
    BackHandler(onBack = onExitPreview)
    var darkPreview by remember { mutableStateOf(false) }
    var mobileFrame by remember { mutableStateOf(true) }
    var currentScreen by remember { mutableStateOf(PreviewAppScreen.HOME) }
    var resetCounter by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = onExitPreview,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = Color(0xFF0E131B),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Admin Sandbox Control Chrome (outside previewed HarnessTheme)
                Surface(
                    color = Color(0xFF151D29),
                    border = BorderStroke(1.dp, Color(0xFF283548)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onExitPreview,
                                modifier = Modifier.testTag("exit_theme_preview_button"),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Exit Preview", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LIVE PREVIEW (ISOLATED)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF38BDF8),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = previewTheme.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { darkPreview = !darkPreview },
                                modifier = Modifier.testTag("preview_toggle_light_dark"),
                            ) {
                                Icon(
                                    imageVector = if (darkPreview) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Toggle Light/Dark Preview",
                                    tint = Color(0xFFFBBF24),
                                )
                            }
                            IconButton(
                                onClick = { mobileFrame = !mobileFrame },
                                modifier = Modifier.testTag("preview_toggle_mobile_frame"),
                            ) {
                                Icon(
                                    imageVector = if (mobileFrame) Icons.Rounded.TabletAndroid else Icons.Rounded.PhoneAndroid,
                                    contentDescription = "Toggle Mobile Frame",
                                    tint = Color.White,
                                )
                            }
                            IconButton(
                                onClick = {
                                    currentScreen = PreviewAppScreen.HOME
                                    darkPreview = false
                                    resetCounter++
                                },
                                modifier = Modifier.testTag("reset_theme_preview_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Reset Preview", tint = Color.White)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onExitPreview,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Exit Preview", color = Color.White)
                            }
                            Button(
                                onClick = { onRequestApply(previewTheme) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("preview_apply_theme_button"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Apply Theme")
                            }
                        }
                    }
                }

                // Simulated Mobile Frame / Fullscreen Viewport
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(if (mobileFrame) 12.dp else 0.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val frameModifier = if (mobileFrame) {
                        Modifier
                            .widthIn(max = 410.dp)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(28.dp))
                            .border(3.dp, Color(0xFF334155), RoundedCornerShape(28.dp))
                    } else {
                        Modifier.fillMaxSize()
                    }

                    // ISOLATED HARNESS THEME SCOPE - DOES NOT AFFECT LIVE APP
                    androidx.compose.runtime.key(resetCounter) {
                        Surface(modifier = frameModifier) {
                            HarnessTheme(
                                themeMode = if (darkPreview) ThemeMode.DARK else ThemeMode.LIGHT,
                                globalTheme = previewTheme.copy(version = maxOf(2, previewTheme.version)),
                                updateSystemBars = false,
                            ) {
                                PreviewInnerAppShell(
                                    themeName = previewTheme.name,
                                    screen = currentScreen,
                                    onSelectScreen = { currentScreen = it },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewInnerAppShell(
    themeName: String,
    screen: PreviewAppScreen,
    onSelectScreen: (PreviewAppScreen) -> Unit,
) {
    val style = LocalGlobalThemeStyle.current
    val tokens = LocalAuraThemeTokens.current
    val cardBorder = BorderStroke(style.cardBorderWidth.coerceAtLeast(0.8.dp), style.border)
    val cardShape = RoundedCornerShape(style.cornerRadius)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Surface(
                color = style.navigationBackground.copy(alpha = 0.94f),
                border = BorderStroke(0.5.dp, style.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onSelectScreen(PreviewAppScreen.SIDEBAR) }) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Open Sidebar Preview", tint = style.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aura AI",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = style.textPrimary,
                        )
                        Text(
                            text = "$themeName · ${screen.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onSelectScreen(PreviewAppScreen.COMPONENTS) }) {
                        Icon(Icons.Rounded.Notifications, contentDescription = "Popups Preview", tint = style.navigationSelected)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = style.navigationBackground.copy(alpha = 0.96f),
                contentColor = style.textPrimary,
            ) {
                val navItems = listOf(
                    PreviewAppScreen.HOME to Icons.Rounded.Home,
                    PreviewAppScreen.CHAT to Icons.AutoMirrored.Rounded.Chat,
                    PreviewAppScreen.SIDEBAR to Icons.Rounded.Menu,
                    PreviewAppScreen.SETTINGS to Icons.Rounded.Settings,
                    PreviewAppScreen.COMPONENTS to Icons.Rounded.AutoAwesome,
                )
                navItems.forEach { (dest, icon) ->
                    NavigationBarItem(
                        selected = screen == dest,
                        onClick = { onSelectScreen(dest) },
                        icon = { Icon(icon, contentDescription = dest.label) },
                        label = { Text(dest.label.substringBefore(' '), maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = style.navigationSelected,
                            selectedTextColor = style.navigationSelected,
                            indicatorColor = style.navigationSelected.copy(alpha = 0.16f),
                            unselectedIconColor = style.textSecondary,
                            unselectedTextColor = style.textSecondary,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (screen) {
                PreviewAppScreen.HOME -> PreviewHomeContent(cardShape, cardBorder, onGoChat = { onSelectScreen(PreviewAppScreen.CHAT) })
                PreviewAppScreen.CHAT -> PreviewChatContent(cardShape, cardBorder)
                PreviewAppScreen.SIDEBAR -> PreviewSidebarContent(cardShape, cardBorder, onClose = { onSelectScreen(PreviewAppScreen.CHAT) })
                PreviewAppScreen.SETTINGS -> PreviewSettingsProfileContent(cardShape, cardBorder)
                PreviewAppScreen.COMPONENTS -> PreviewPopupsComponentsContent(cardShape, cardBorder)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewHomeContent(
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
    onGoChat: () -> Unit,
) {
    val style = LocalGlobalThemeStyle.current
    var showLoadingDemo by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = cardShape,
            color = style.cardSurface,
            border = cardBorder,
            shadowElevation = style.cardElevation,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(style.gradientStart.copy(alpha = 0.5f), style.cardSurface),
                        ),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = style.decorativeLabel.ifBlank { "Welcome to Aura AI" },
                    style = MaterialTheme.typography.labelMedium,
                    color = style.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Intelligent Workspace Ready",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = style.textPrimary,
                )
                Text(
                    text = "Chat with Aura, upload code or images, or start a voice session using the active theme.",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onGoChat,
                        shape = cardShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = style.buttonBackground,
                            contentColor = style.buttonText,
                        ),
                    ) {
                        Text("Open AI Chat")
                    }
                    OutlinedButton(
                        onClick = { showLoadingDemo = !showLoadingDemo },
                        shape = cardShape,
                    ) {
                        Text(if (showLoadingDemo) "Hide Loader" else "Show Loader")
                    }
                }
            }
        }

        if (showLoadingDemo) {
            Surface(shape = cardShape, color = style.cardSurface, border = cardBorder) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = style.primary,
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            text = "Syncing context · Loading indicator preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.textPrimary,
                        )
                    }
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = style.accent,
                        trackColor = style.border.copy(alpha = 0.4f),
                    )
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Code Review", "Explain Crash", "Draft Email", "Summarize PDF").forEach { label ->
                AssistChip(onClick = onGoChat, label = { Text(label) })
            }
        }
    }
}

@Composable
private fun PreviewChatContent(
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
) {
    val style = LocalGlobalThemeStyle.current
    val chatPalette = rememberAuraChatPalette()
    var messageInput by remember { mutableStateOf("") }
    var extraMessages by remember { mutableStateOf(listOf<String>()) }
    var showImageTray by remember { mutableStateOf(false) }
    var showFileTray by remember { mutableStateOf(false) }
    var showVoiceTray by remember { mutableStateOf(false) }
    var attachedLabel by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Real Aura UserBubble component!
            UserBubble(text = "Can you summarize the UI updates and prepare deployment checklist?")

            // Assistant response block
            Surface(
                shape = cardShape,
                color = chatPalette.surface,
                border = cardBorder,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Aura Assistant",
                        style = MaterialTheme.typography.labelMedium,
                        color = chatPalette.primaryBlue,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "All theme tokens, contrast rules, chat bubbles, navigation chrome, and decorative layers are synchronized cleanly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = chatPalette.textPrimary,
                    )
                }
            }

            extraMessages.forEach { msg ->
                UserBubble(text = msg)
            }
        }

        // Interactive Upload / Voice Trays inside Preview
        if (showImageTray) {
            Surface(color = style.cardSurface, border = cardBorder) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Image Upload Interface", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = style.textPrimary)
                        TextButton(onClick = { showImageTray = false }) { Text("Done") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("banner.png", "mockup.jpg", "palette.webp").forEach { img ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = style.primary.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, style.primary),
                                modifier = Modifier.weight(1f).clickable {
                                    attachedLabel = "Image: $img"
                                    showImageTray = false
                                },
                            ) {
                                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, tint = style.primary)
                                    Text(img, style = MaterialTheme.typography.labelSmall, color = style.textPrimary, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFileTray) {
            Surface(color = style.cardSurface, border = cardBorder) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("File Upload Interface", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = style.textPrimary)
                        TextButton(onClick = { showFileTray = false }) { Text("Done") }
                    }
                    listOf("theme_spec.pdf · 1.4 MB", "AppTheme.kt · 18 KB").forEach { file ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = style.secondaryBackground,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth().clickable {
                                attachedLabel = "File: ${file.substringBefore(' ')}"
                                showFileTray = false
                            },
                        ) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = style.secondary)
                                Text(file, style = MaterialTheme.typography.bodySmall, color = style.textPrimary)
                            }
                        }
                    }
                }
            }
        }

        if (showVoiceTray) {
            Surface(color = style.cardSurface, border = BorderStroke(1.dp, style.primary)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Voice Assistant Listening...", style = MaterialTheme.typography.labelLarge, color = style.primary, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(14, 26, 36, 22, 32, 18, 28).forEach { h ->
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .height(h.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(style.primary),
                            )
                        }
                    }
                    FilledTonalButton(onClick = {
                        attachedLabel = "Voice note recorded (0:04)"
                        showVoiceTray = false
                    }) {
                        Text("Attach Voice Input")
                    }
                }
            }
        }

        // Chat Input Area
        Surface(
            color = style.surface,
            border = BorderStroke(1.dp, style.border),
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                attachedLabel?.let { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = style.primary.copy(alpha = 0.12f),
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tag, style = MaterialTheme.typography.labelSmall, color = style.primary)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove attachment",
                                tint = style.primary,
                                modifier = Modifier.size(14.dp).clickable { attachedLabel = null },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(onClick = {
                        showImageTray = !showImageTray
                        showFileTray = false
                        showVoiceTray = false
                    }) {
                        Icon(Icons.Rounded.Image, contentDescription = "Preview Image Upload", tint = style.primary)
                    }
                    IconButton(onClick = {
                        showFileTray = !showFileTray
                        showImageTray = false
                        showVoiceTray = false
                    }) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = "Preview File Upload", tint = style.secondary)
                    }
                    IconButton(onClick = {
                        showVoiceTray = !showVoiceTray
                        showImageTray = false
                        showFileTray = false
                    }) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Preview Voice Assistant", tint = style.accent)
                    }
                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = { messageInput = it },
                        placeholder = { Text("Ask Aura...", maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = {
                        val toSend = messageInput.trim().ifBlank { attachedLabel ?: "Preview test prompt" }
                        extraMessages = extraMessages + toSend
                        messageInput = ""
                        attachedLabel = null
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = style.buttonBackground)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSidebarContent(
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
    onClose: () -> Unit,
) {
    val drawerPalette = rememberAuraDrawerPalette()
    Surface(
        color = drawerPalette.background,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Sidebar & Menus", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = drawerPalette.textPrimary)
                TextButton(onClick = onClose) { Text("Back to Chat") }
            }
            Surface(
                shape = cardShape,
                color = drawerPalette.selectedSurface,
                border = BorderStroke(1.dp, drawerPalette.selectedBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Active Chat · Release Notes & Theme Engine",
                    color = drawerPalette.primaryBlue,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(12.dp),
                )
            }
            listOf("Android Architecture Q&A", "Firebase Security Audit", "Image Prompt Workshop").forEach { item ->
                Surface(
                    shape = cardShape,
                    color = drawerPalette.card,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = item,
                        color = drawerPalette.textPrimary,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewSettingsProfileContent(
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
) {
    val style = LocalGlobalThemeStyle.current
    var sampleSwitch by remember { mutableStateOf(true) }
    var sampleSlider by remember { mutableStateOf(0.65f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = cardShape, color = style.cardSurface, border = cardBorder) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(style.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = style.buttonText)
                }
                Column {
                    Text("Aura Member", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = style.textPrimary)
                    Text("Super Admin Preview · Pro Workspace", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                }
            }
        }

        Surface(shape = cardShape, color = style.cardSurface, border = cardBorder) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Settings Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = style.textPrimary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Streaming Responses", color = style.textPrimary)
                    Switch(checked = sampleSwitch, onCheckedChange = { sampleSwitch = it })
                }
                HorizontalDivider(color = style.border.copy(alpha = 0.5f))
                Text("Voice Speed: ${(sampleSlider * 2f)}x", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                Slider(value = sampleSlider, onValueChange = { sampleSlider = it })
            }
        }
    }
}

@Composable
private fun PreviewPopupsComponentsContent(
    cardShape: RoundedCornerShape,
    cardBorder: BorderStroke,
) {
    val style = LocalGlobalThemeStyle.current
    val popupPalette = LocalAuraPopupPalette.current
    var showSampleDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = cardShape, color = style.cardSurface, border = cardBorder) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Dialogues, Popups & Buttons", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = style.textPrimary)
                Text("Test how modal dialogs, cards, toast banners, and primary buttons render under this theme.", style = MaterialTheme.typography.bodySmall, color = style.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showSampleDialog = true },
                        shape = cardShape,
                        colors = ButtonDefaults.buttonColors(containerColor = style.buttonBackground, contentColor = style.buttonText),
                    ) {
                        Text("Open Popup")
                    }
                    OutlinedButton(onClick = {}, shape = cardShape) {
                        Text("Secondary Action")
                    }
                }
            }
        }

        Surface(
            shape = cardShape,
            color = popupPalette.surface,
            border = BorderStroke(1.dp, popupPalette.primaryBlue),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = popupPalette.primaryBlue)
                Column {
                    Text("Styled Popup Banner", fontWeight = FontWeight.Bold, color = popupPalette.textPrimary)
                    Text("Matching border, surface, and icon accent.", style = MaterialTheme.typography.bodySmall, color = popupPalette.textSecondary)
                }
            }
        }
    }

    if (showSampleDialog) {
        AlertDialog(
            onDismissRequest = { showSampleDialog = false },
            containerColor = popupPalette.surface,
            titleContentColor = popupPalette.textPrimary,
            textContentColor = popupPalette.textSecondary,
            title = { Text("Sample Aura Dialog") },
            text = { Text("All dialogs and confirmation sheets automatically inherit this theme's surface, text, corner radius, and action colors.") },
            confirmButton = {
                Button(onClick = { showSampleDialog = false }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showSampleDialog = false }) { Text("Dismiss") }
            },
        )
    }
}
