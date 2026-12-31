package Shabaz.aura.ai.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import Shabaz.aura.ai.data.cloud.AuraTokenPolicy
import kotlinx.coroutines.delay

@Composable
internal fun tokenResetCountdownText(nextResetAt: Long): String {
    if (nextResetAt <= 0L) return "Waiting for Firebase wallet verification"
    val now by produceState(System.currentTimeMillis(), nextResetAt) {
        while (nextResetAt > 0L) {
            val current = System.currentTimeMillis()
            value = current
            val remaining = nextResetAt - current
            if (remaining <= 0L) break
            delay(minOf(1_000L, remaining))
        }
    }
    return if (nextResetAt > now) {
        "Resets in ${AuraTokenPolicy.formatCountdown(nextResetAt, now)}"
    } else {
        "Ready to reset"
    }
}
