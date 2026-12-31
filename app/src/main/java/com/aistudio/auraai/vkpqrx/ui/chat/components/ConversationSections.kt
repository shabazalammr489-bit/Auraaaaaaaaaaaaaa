package Shabaz.aura.ai.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.ConversationConfig
import Shabaz.aura.ai.data.ConversationKind

@Composable
internal fun ConversationSectionSwitcher(
    config: ConversationConfig,
    enabled: Boolean,
    onSelect: (ConversationKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = ConversationKind.entries
    // Move the pill immediately on tap; navigation catches up a frame or two later.
    // If the switch is refused (e.g., a run is saving), the pill slides back to the real section.
    var shown by remember(config.kind) { mutableStateOf(config.kind) }
    val actual by rememberUpdatedState(config.kind)
    LaunchedEffect(shown) {
        if (shown != actual) { kotlinx.coroutines.delay(1500); shown = actual }
    }
    Shabaz.aura.ai.ui.SlidingSegmentedControl(
        options = kinds.map { kind ->
            Shabaz.aura.ai.ui.SegmentOption(
                label = stringResource(when (kind) {
                    ConversationKind.CODE -> R.string.conversation_code
                    ConversationKind.CHAT -> R.string.conversation_chat
                    ConversationKind.WORK -> R.string.conversation_work
                }),
                iconRes = when (kind) {
                    ConversationKind.CODE -> R.drawable.ic_nav_code
                    ConversationKind.CHAT -> R.drawable.ic_nav_chat
                    ConversationKind.WORK -> R.drawable.ic_nav_work
                },
            )
        },
        selectedIndex = kinds.indexOf(shown).coerceAtLeast(0),
        onSelect = { shown = kinds[it]; onSelect(kinds[it]) },
        enabled = enabled,
        height = 46.dp,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
internal fun ConversationModeLabel(config: ConversationConfig, workspaceName: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(
            painterResource(when (config.kind) {
                ConversationKind.CHAT -> R.drawable.ic_nav_chat
                ConversationKind.CODE -> R.drawable.ic_nav_code
                ConversationKind.WORK -> R.drawable.ic_nav_work
            }),
            null,
            Modifier.size(12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val section = stringResource(when (config.kind) {
            ConversationKind.CHAT -> R.string.conversation_chat
            ConversationKind.CODE -> R.string.conversation_code
            ConversationKind.WORK -> R.string.conversation_work
        })
        val detail = workspaceName?.takeIf { !config.isChat && it.isNotBlank() }
        Text(
            section + detail?.let { " · $it" }.orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
