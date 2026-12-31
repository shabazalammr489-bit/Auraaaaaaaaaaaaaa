package Shabaz.aura.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import Shabaz.aura.ai.data.diagnostics.DeliveryStatus
import Shabaz.aura.ai.data.diagnostics.UserErrorEvent
import Shabaz.aura.ai.ui.common.AuraUserErrorPopup

/**
 * Friendly post-crash notice displayed on next launch after an unexpected exit.
 * Never displays raw Java/Kotlin exceptions or stack traces to normal users.
 */
@Composable
internal fun CrashReportDialog(
    reportId: String,
    deliveryStatus: DeliveryStatus,
    onCloseAura: () -> Unit,
    onDismiss: () -> Unit,
) {
    val event = remember(reportId, deliveryStatus) {
        UserErrorEvent(
            reportId = reportId,
            title = "Something went wrong",
            message = "Aura closed unexpectedly during your last session. We're sorry for the interruption. Our team has been notified and is working to improve your experience.",
            deliveryStatus = deliveryStatus,
            canRetry = false,
            fatal = false,
        )
    }
    AuraUserErrorPopup(
        event = event,
        onCloseAura = onCloseAura,
        onDismiss = onDismiss,
    )
}
