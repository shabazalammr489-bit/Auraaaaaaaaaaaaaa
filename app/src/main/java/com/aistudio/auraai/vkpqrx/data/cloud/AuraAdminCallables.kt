package Shabaz.aura.ai.data.cloud

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

internal object AuraAdminCallables {
    private val functions by lazy { FirebaseFunctions.getInstance(FirebaseContract.FUNCTIONS_REGION) }

    suspend fun call(name: String, data: Map<String, Any?>): Map<*, *> {
        require(name in FirebaseContract.Callables.ALL) { "Callable $name is not in the Firebase contract." }
        val result = functions.getHttpsCallable(name).call(data).await().getData()
        return result as? Map<*, *>
            ?: error("Callable $name returned an invalid response.")
    }
}
