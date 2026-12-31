package Shabaz.aura.ai.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R

/** Unified Aura AI modal bottom sheet with clean drag handle, crisp surface, and glass compatibility. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HarnessGlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    dragHandle: (@Composable () -> Unit)? = {
        val popupPalette = LocalAuraPopupPalette.current
        Box(
            modifier = Modifier
                .padding(top = 12.dp, bottom = 8.dp)
                .width(38.dp)
                .height(4.dp)
                .background(popupPalette.border, CircleShape),
        )
    },
    containerColor: Color = LocalAuraPopupPalette.current.surface,
    contentColor: Color = LocalAuraPopupPalette.current.textPrimary,
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
        shape = shape,
        dragHandle = if (glass) null else dragHandle,
        containerColor = if (glass) Color.Transparent else containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        scrimColor = LocalAuraPopupPalette.current.scrim,
        properties = properties,
    ) {
        if (glass) {
            val panelBackdrop = rememberLayerBackdrop()
            Column(Modifier.fillMaxWidth().harnessGlassOverlay(shape, exportedBackdrop = panelBackdrop)) {
                CompositionLocalProvider(LocalHarnessGlassBackdrop provides panelBackdrop) {
                    dragHandle?.let { handle ->
                        val close = stringResource(R.string.settings_action_close)
                        Box(
                            Modifier.align(Alignment.CenterHorizontally)
                                .semantics { contentDescription = close }
                                .clickable(role = Role.Button, onClick = onDismissRequest),
                        ) { handle() }
                    }
                    content()
                }
            }
        } else {
            content()
        }
    }
}
