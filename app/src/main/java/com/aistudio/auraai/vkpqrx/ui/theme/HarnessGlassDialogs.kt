package Shabaz.aura.ai.ui.theme

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Unified Aura AI dialog wrapper with hairline border, calm elevation, and glass compatibility. */
@Composable
internal fun HarnessGlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val glass = LocalHarnessGlass.current.mode != HarnessGlassMode.OFF
    val popupPalette = LocalAuraPopupPalette.current
    val shape = RoundedCornerShape(24.dp)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = shape,
        tonalElevation = 0.dp,
        modifier = if (glass) {
            Modifier.harnessGlassOverlay(shape)
        } else {
            Modifier.border(1.dp, popupPalette.border, shape)
        },
        containerColor = if (glass) Color.Transparent else popupPalette.surface,
        titleContentColor = popupPalette.textPrimary,
        textContentColor = popupPalette.textSecondary,
        iconContentColor = popupPalette.primaryBlue,
    )
}
