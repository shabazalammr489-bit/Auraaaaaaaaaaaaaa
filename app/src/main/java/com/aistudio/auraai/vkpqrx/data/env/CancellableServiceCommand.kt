package Shabaz.aura.ai.data.env

import Shabaz.aura.ai.IHarnessService
import kotlinx.coroutines.*

/** Binder calls block their caller, so a separate child must deliver cancellation to the service. */
internal suspend fun IHarnessService.execCancellable(
    cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int,
): String = withContext(Dispatchers.IO) {
    val id = requireNotNull(registerCommand()) { "The privileged service could not register the command." }
    try {
        coroutineScope {
            val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() }
                finally {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { cancelCommand(id) }
                    }
                }
            }
            try {
                ensureActive()
                requireNotNull(execRegistered(id, cmd, env, dir, maxBytes, timeoutMs)) {
                    "The privileged service returned no command result."
                }
            } finally {
                withContext(NonCancellable) { cancellation.cancelAndJoin() }
            }
        }
    } finally {
        // Also release a reservation if cancellation wins before the watcher starts.
        withContext(NonCancellable + Dispatchers.IO) { runCatching { cancelCommand(id) } }
    }
}
