package Shabaz.aura.ai.data.cloud

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Shared Realtime Database access for feature data.
 */
internal object AuraRealtimeDatabase {
    private val database by lazy { FirebaseDatabase.getInstance(FirebaseContract.DATABASE_URL) }

    fun reference(path: String): DatabaseReference = database.getReference(path)

    fun observe(path: String): Flow<Map<String, Any?>?> = callbackFlow {
        val ref = reference(path)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.value.asStringMap())
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeConnected(): Flow<Boolean> = callbackFlow {
        val ref = reference(".info/connected")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.getValue(Boolean::class.java) == true)
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(false)
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    suspend fun read(path: String): Map<String, Any?>? =
        reference(path).get().await().value.asStringMap()

    suspend fun write(path: String, values: Map<String, Any?>) {
        reference(path).updateChildren(values).await()
    }

    suspend fun replace(path: String, values: Map<String, Any?>) {
        reference(path).setValue(values).await()
    }

    suspend fun delete(path: String) {
        reference(path).removeValue().await()
    }

    suspend fun updateMultiPath(updates: Map<String, Any?>) {
        database.reference.updateChildren(updates).await()
    }

    fun observeSnapshot(path: String): Flow<DataSnapshot> = callbackFlow {
        val ref = reference(path)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun Any?.asStringMap(): Map<String, Any?>? {
        val map = this as? Map<*, *> ?: return null
        return map.entries.mapNotNull { (key, value) ->
            (key as? String)?.let { it to value }
        }.toMap()
    }
}
