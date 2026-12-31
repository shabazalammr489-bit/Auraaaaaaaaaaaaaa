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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import Shabaz.aura.ai.data.theme.BuiltInThemesCatalog
import Shabaz.aura.ai.data.theme.GlobalThemeArtworkStyle
import Shabaz.aura.ai.data.theme.GlobalThemeCardStyle
import Shabaz.aura.ai.data.theme.GlobalThemeCategory
import Shabaz.aura.ai.data.theme.GlobalThemeColorSet
import Shabaz.aura.ai.data.theme.GlobalThemeConfig
import Shabaz.aura.ai.data.theme.ThemeResolutionEngine
import Shabaz.aura.ai.ui.settings.HsvColorPicker
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CustomizerColorRole(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    ACCENT("Accent"),
    BACKGROUND("Background"),
    SECONDARY_BG("Secondary Bg"),
    SURFACE("Surface"),
    CARD_SURFACE("Card"),
    TEXT_PRIMARY("Text Primary"),
    TEXT_SECONDARY("Text Secondary"),
    BUTTON_BG("Button Bg"),
    BUTTON_TEXT("Button Text"),
    BORDER("Border"),
    USER_BUBBLE("User Bubble"),
    USER_BUBBLE_BORDER("Bubble Border"),
    ASSISTANT_SURFACE("Assistant Surface"),
    NAV_BG("Navigation Bg"),
    NAV_SELECTED("Nav Selected"),
    INPUT_BG("Input Bg"),
    INPUT_TEXT("Input Text"),
    GRADIENT_START("Gradient Start"),
    GRADIENT_END("Gradient End"),
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeCustomizerDialog(
    initialTheme: GlobalThemeConfig,
    onPreview: (GlobalThemeConfig) -> Unit,
    onSave: (GlobalThemeConfig, Boolean) -> Unit,
    onApply: (GlobalThemeConfig) -> Unit,
    onResetToBuiltIn: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var draft by remember(initialTheme.id, initialTheme.version) { mutableStateOf(initialTheme) }
    var editingDarkMode by remember { mutableStateOf(false) }
    var selectedRole by remember { mutableStateOf(CustomizerColorRole.PRIMARY) }
    var customizerTab by remember { mutableIntStateOf(0) } // 0 = Colors, 1 = Styling & Artwork, 2 = Metadata & Dates
    var pickFestivalStart by remember { mutableStateOf(false) }
    var pickFestivalEnd by remember { mutableStateOf(false) }

    val activeColorSet = if (editingDarkMode) draft.darkColors else draft.lightColors
    val currentHex = getColorForRole(activeColorSet, selectedRole)
    val currentArgb = ThemeResolutionEngine.parseArgbOrNull(currentHex) ?: 0xFF2563EBL
    var hexInput by remember(selectedRole, editingDarkMode, currentHex) {
        mutableStateOf(currentHex.removePrefix("#"))
    }

    fun updateRoleColor(newHex: String) {
        val updatedSet = setColorForRole(activeColorSet, selectedRole, newHex)
        draft = if (editingDarkMode) {
            draft.copy(darkColors = updatedSet)
        } else {
            draft.copy(lightColors = updatedSet)
        }
    }

    val validationErrors = remember(draft) { ThemeResolutionEngine.validateThemeConfig(draft) }
    val contrastTextBg = remember(activeColorSet) {
        ThemeResolutionEngine.contrastRatioHex(activeColorSet.textPrimaryHex, activeColorSet.backgroundHex)
    }
    val tokens = LocalAuraThemeTokens.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true),
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            containerColor = tokens.background,
            topBar = {
                Surface(color = tokens.surface, tonalElevation = 2.dp) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close Customizer")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Customize Theme",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "${draft.name} · v${draft.version}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { onPreview(draft) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("customizer_live_preview_button"),
                            ) {
                                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Preview")
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("Colors", "Style & Art", "Info & Dates").forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = customizerTab == idx,
                                    onClick = { customizerTab = idx },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Surface(color = tokens.surface, border = BorderStroke(1.dp, tokens.border)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (validationErrors.isNotEmpty()) {
                            Text(
                                text = validationErrors.first(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onSave(draft, true) },
                                enabled = validationErrors.isEmpty(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_as_custom_theme_button"),
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save New", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onSave(draft, false) },
                                enabled = validationErrors.isEmpty(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_theme_customization_button"),
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save", maxLines = 1)
                            }
                            Button(
                                onClick = { onApply(draft) },
                                enabled = validationErrors.isEmpty(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("customizer_apply_theme_button"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Publish", maxLines = 1)
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Always visible live miniature thumbnail
                ThemeMiniThumbnail(theme = draft, darkPreview = editingDarkMode)

                when (customizerTab) {
                    0 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = !editingDarkMode,
                                onClick = { editingDarkMode = false },
                                leadingIcon = { Icon(Icons.Rounded.LightMode, null, Modifier.size(16.dp)) },
                                label = { Text("Light Mode Colors") },
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = editingDarkMode,
                                onClick = { editingDarkMode = true },
                                leadingIcon = { Icon(Icons.Rounded.DarkMode, null, Modifier.size(16.dp)) },
                                label = { Text("Dark Mode Colors") },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (contrastTextBg != null) {
                            val ok = contrastTextBg >= 4.5
                            Text(
                                text = "Text/Bg Contrast: ${String.format(Locale.US, "%.2f", contrastTextBg)}:1 ${if (ok) "(WCAG AA Pass)" else "(Recommended >= 4.5:1)"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ok) Color(0xFF15803D) else Color(0xFFD97706),
                            )
                        }

                        Text("Select Color Element", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CustomizerColorRole.entries.forEach { role ->
                                val hex = getColorForRole(activeColorSet, role)
                                val dotColor = ThemeResolutionEngine.parseArgbOrNull(hex)?.let { Color(it.toInt()) } ?: tokens.accent
                                FilterChip(
                                    selected = selectedRole == role,
                                    onClick = { selectedRole = role },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                                .border(1.dp, tokens.border, CircleShape),
                                        )
                                    },
                                    label = { Text(role.label, maxLines = 1) },
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Editing: ${selectedRole.label} (${if (editingDarkMode) "Dark" else "Light"})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                HsvColorPicker(
                                    color = currentArgb,
                                    onColor = { newArgb ->
                                        val formatted = ThemeResolutionEngine.formatHex(newArgb)
                                        hexInput = formatted.removePrefix("#")
                                        updateRoleColor(formatted)
                                    },
                                )
                                OutlinedTextField(
                                    value = hexInput,
                                    onValueChange = { raw ->
                                        val trimmed = raw.trim().removePrefix("#").take(8)
                                        hexInput = trimmed
                                        ThemeResolutionEngine.parseArgbOrNull(trimmed)?.let { parsed ->
                                            updateRoleColor(ThemeResolutionEngine.formatHex(parsed, includeAlpha = trimmed.length == 8))
                                        }
                                    },
                                    label = { Text("HEX Color (#RRGGBB)") },
                                    prefix = { Text("#") },
                                    isError = ThemeResolutionEngine.parseArgbOrNull(hexInput) == null,
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("customizer_hex_input"),
                                )
                            }
                        }
                    }

                    1 -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Card & Shape Geometry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                Text("Corner Radius: ${draft.styling.cornerRadiusDp.toInt()} dp", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = draft.styling.cornerRadiusDp,
                                    onValueChange = { v -> draft = draft.copy(styling = draft.styling.copy(cornerRadiusDp = v)) },
                                    valueRange = 4f..32f,
                                )

                                Text("Card Elevation: ${String.format(Locale.US, "%.1f", draft.styling.cardElevationDp)} dp", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = draft.styling.cardElevationDp,
                                    onValueChange = { v -> draft = draft.copy(styling = draft.styling.copy(cardElevationDp = v)) },
                                    valueRange = 0f..16f,
                                )

                                Text("Border Width: ${String.format(Locale.US, "%.1f", draft.styling.cardBorderWidthDp)} dp", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = draft.styling.cardBorderWidthDp,
                                    onValueChange = { v -> draft = draft.copy(styling = draft.styling.copy(cardBorderWidthDp = v)) },
                                    valueRange = 0f..4f,
                                )

                                Text("Card Appearance Style", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    GlobalThemeCardStyle.entries.forEach { cardStyle ->
                                        FilterChip(
                                            selected = draft.styling.cardStyle == cardStyle,
                                            onClick = { draft = draft.copy(styling = draft.styling.copy(cardStyle = cardStyle)) },
                                            label = { Text(cardStyle.name) },
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        draft = draft.copy(styling = draft.styling.copy(gradientEnabled = !draft.styling.gradientEnabled))
                                    },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Atmospheric Background Gradient", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Switch(
                                        checked = draft.styling.gradientEnabled,
                                        onCheckedChange = { on -> draft = draft.copy(styling = draft.styling.copy(gradientEnabled = on)) },
                                    )
                                }

                                Text("Decorative Intensity: ${(draft.styling.decorativeIntensity * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = draft.styling.decorativeIntensity,
                                    onValueChange = { v -> draft = draft.copy(styling = draft.styling.copy(decorativeIntensity = v)) },
                                    valueRange = 0f..1f,
                                )

                                Text("Background Artwork & Motif", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    GlobalThemeArtworkStyle.entries.forEach { art ->
                                        FilterChip(
                                            selected = draft.styling.artworkStyle == art,
                                            onClick = { draft = draft.copy(styling = draft.styling.copy(artworkStyle = art)) },
                                            label = { Text(art.name.replace('_', ' ')) },
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = draft.styling.decorativeLabel,
                                    onValueChange = { v -> draft = draft.copy(styling = draft.styling.copy(decorativeLabel = v.take(36))) },
                                    label = { Text("Theme Decorative Motif Label") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    2 -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = tokens.surfaceElevated,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { draft = draft.copy(name = it.take(48)) },
                                    label = { Text("Theme Name (Rename anytime)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = draft.description,
                                    onValueChange = { draft = draft.copy(description = it.take(180)) },
                                    label = { Text("Description") },
                                    maxLines = 3,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                if (draft.category == GlobalThemeCategory.FESTIVAL) {
                                    val fmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }
                                    Text("Configurable Festival Dates", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { pickFestivalStart = true },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(draft.festivalStartEpochMs?.let { "Start: ${fmt.format(Date(it))}" } ?: "Set Start Date")
                                        }
                                        OutlinedButton(
                                            onClick = { pickFestivalEnd = true },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(draft.festivalEndEpochMs?.let { "End: ${fmt.format(Date(it))}" } ?: "Set End Date")
                                        }
                                    }
                                    if (draft.festivalStartEpochMs != null || draft.festivalEndEpochMs != null) {
                                        TextButton(onClick = {
                                            draft = draft.copy(festivalStartEpochMs = null, festivalEndEpochMs = null)
                                        }) {
                                            Text("Clear Custom Dates")
                                        }
                                    }
                                }

                                if (BuiltInThemesCatalog.findBuiltInById(draft.id) != null) {
                                    OutlinedButton(
                                        onClick = {
                                            BuiltInThemesCatalog.findBuiltInById(draft.id)?.let { reset ->
                                                draft = reset.copy(version = draft.version)
                                            }
                                            onResetToBuiltIn(draft.id)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reset to Built-in Factory Preset")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickFestivalStart) {
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.festivalStartEpochMs ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { pickFestivalStart = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { start ->
                        val end = draft.festivalEndEpochMs?.takeIf { it > start } ?: (start + 86_400_000L * 2)
                        draft = draft.copy(festivalStartEpochMs = start, festivalEndEpochMs = end)
                    }
                    pickFestivalStart = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickFestivalStart = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }

    if (pickFestivalEnd) {
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.festivalEndEpochMs ?: (System.currentTimeMillis() + 86_400_000L))
        DatePickerDialog(
            onDismissRequest = { pickFestivalEnd = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { end ->
                        draft = draft.copy(festivalEndEpochMs = end + 86_400_000L - 1000L)
                    }
                    pickFestivalEnd = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickFestivalEnd = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}

private fun getColorForRole(colors: GlobalThemeColorSet, role: CustomizerColorRole): String = when (role) {
    CustomizerColorRole.PRIMARY -> colors.primaryHex
    CustomizerColorRole.SECONDARY -> colors.secondaryHex
    CustomizerColorRole.ACCENT -> colors.accentHex
    CustomizerColorRole.BACKGROUND -> colors.backgroundHex
    CustomizerColorRole.SECONDARY_BG -> colors.secondaryBackgroundHex
    CustomizerColorRole.SURFACE -> colors.surfaceHex
    CustomizerColorRole.CARD_SURFACE -> colors.cardSurfaceHex
    CustomizerColorRole.TEXT_PRIMARY -> colors.textPrimaryHex
    CustomizerColorRole.TEXT_SECONDARY -> colors.textSecondaryHex
    CustomizerColorRole.BUTTON_BG -> colors.buttonBackgroundHex
    CustomizerColorRole.BUTTON_TEXT -> colors.buttonTextHex
    CustomizerColorRole.BORDER -> colors.borderHex
    CustomizerColorRole.USER_BUBBLE -> colors.userBubbleHex
    CustomizerColorRole.USER_BUBBLE_BORDER -> colors.userBubbleBorderHex
    CustomizerColorRole.ASSISTANT_SURFACE -> colors.assistantSurfaceHex
    CustomizerColorRole.NAV_BG -> colors.navigationBackgroundHex
    CustomizerColorRole.NAV_SELECTED -> colors.navigationSelectedHex
    CustomizerColorRole.INPUT_BG -> colors.inputBackgroundHex
    CustomizerColorRole.INPUT_TEXT -> colors.inputTextHex
    CustomizerColorRole.GRADIENT_START -> colors.gradientStartHex
    CustomizerColorRole.GRADIENT_END -> colors.gradientEndHex
}

private fun setColorForRole(colors: GlobalThemeColorSet, role: CustomizerColorRole, hex: String): GlobalThemeColorSet = when (role) {
    CustomizerColorRole.PRIMARY -> colors.copy(primaryHex = hex)
    CustomizerColorRole.SECONDARY -> colors.copy(secondaryHex = hex)
    CustomizerColorRole.ACCENT -> colors.copy(accentHex = hex)
    CustomizerColorRole.BACKGROUND -> colors.copy(backgroundHex = hex)
    CustomizerColorRole.SECONDARY_BG -> colors.copy(secondaryBackgroundHex = hex)
    CustomizerColorRole.SURFACE -> colors.copy(surfaceHex = hex)
    CustomizerColorRole.CARD_SURFACE -> colors.copy(cardSurfaceHex = hex)
    CustomizerColorRole.TEXT_PRIMARY -> colors.copy(textPrimaryHex = hex)
    CustomizerColorRole.TEXT_SECONDARY -> colors.copy(textSecondaryHex = hex)
    CustomizerColorRole.BUTTON_BG -> colors.copy(buttonBackgroundHex = hex)
    CustomizerColorRole.BUTTON_TEXT -> colors.copy(buttonTextHex = hex)
    CustomizerColorRole.BORDER -> colors.copy(borderHex = hex)
    CustomizerColorRole.USER_BUBBLE -> colors.copy(userBubbleHex = hex)
    CustomizerColorRole.USER_BUBBLE_BORDER -> colors.copy(userBubbleBorderHex = hex)
    CustomizerColorRole.ASSISTANT_SURFACE -> colors.copy(assistantSurfaceHex = hex)
    CustomizerColorRole.NAV_BG -> colors.copy(navigationBackgroundHex = hex)
    CustomizerColorRole.NAV_SELECTED -> colors.copy(navigationSelectedHex = hex)
    CustomizerColorRole.INPUT_BG -> colors.copy(inputBackgroundHex = hex)
    CustomizerColorRole.INPUT_TEXT -> colors.copy(inputTextHex = hex)
    CustomizerColorRole.GRADIENT_START -> colors.copy(gradientStartHex = hex)
    CustomizerColorRole.GRADIENT_END -> colors.copy(gradientEndHex = hex)
}
