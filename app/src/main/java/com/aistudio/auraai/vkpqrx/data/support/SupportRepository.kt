package Shabaz.aura.ai.data.support

import android.util.Log
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.MutableData
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Production Firebase Realtime Database + Firebase Storage repository for Aura's
 * Support Chat system:
 *  - Realtime permission controls (`/support/settings/permissions`, `/support/settings/availability`)
 *  - Permission audit logs (`/support/permissionLogs/{logId}`)
 *  - User conversations (`/support/conversations/{conversationId}`)
 *  - Idempotent, server-ordered messages (`/support/messages/{conversationId}/{messageId}`)
 *  - Local pending/uploading/failed/retry state without message duplication on reconnect
 */
class SupportRepository(
    private val storageService: SupportStorageService,
) {
    companion object {
        private const val TAG = "AuraSupportRepo"
        private const val PATH_SETTINGS = "support/settings"
        private const val PATH_PERMISSIONS = "support/settings/permissions"
        private const val PATH_AVAILABILITY = "support/settings/availability"
        private const val PATH_PERMISSION_LOGS = "support/permissionLogs"
        private const val PATH_CONVERSATIONS = "support/conversations"
        private const val PATH_MESSAGES = "support/messages"
    }

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Keyed by conversationId -> list of local pending/uploading/failed messages
    private val localPending = MutableStateFlow<Map<String, List<SupportMessage>>>(emptyMap())
    private val pendingInspectedAttachments =
        ConcurrentHashMap<String, SupportAttachmentClassifier.InspectedAttachment>()
    private val cancelledMessageIds = ConcurrentHashMap.newKeySet<String>()

    fun observePermissions(): Flow<SupportPermissions> =
        AuraRealtimeDatabase.observeSnapshot(PATH_SETTINGS)
            .map { snapshot -> SupportCodec.parsePermissions(snapshot) }

    fun observePermissionsState(): Flow<SupportStreamState<SupportPermissions>> =
        observePermissions()
            .map<SupportPermissions, SupportStreamState<SupportPermissions>> { SupportStreamState.Ready(it) }
            .onStart { emit(SupportStreamState.Loading) }
            .catch { err -> emit(SupportStreamState.Error(err.message ?: "Unable to load support permissions.")) }

    fun observeConnection(): Flow<Boolean> = AuraRealtimeDatabase.observeConnected()

    suspend fun initializeDefaultSettingsIfMissing(adminEmail: String) {
        if (adminEmail != ADMIN_EMAIL) return
        runCatching {
            val snap = AuraRealtimeDatabase.read(PATH_PERMISSIONS)
            if (snap == null) {
                val now = System.currentTimeMillis()
                AuraRealtimeDatabase.updateMultiPath(
                    mapOf(
                        "$PATH_PERMISSIONS/text" to true,
                        "$PATH_PERMISSIONS/voice" to false,
                        "$PATH_PERMISSIONS/files" to false,
                        "$PATH_PERMISSIONS/images" to false,
                        "$PATH_PERMISSIONS/zip" to false,
                        "$PATH_PERMISSIONS/updatedAt" to ServerValue.TIMESTAMP,
                        "$PATH_PERMISSIONS/updatedBy" to adminEmail,
                        "$PATH_AVAILABILITY/online" to true,
                        "$PATH_AVAILABILITY/updatedAt" to ServerValue.TIMESTAMP,
                        "$PATH_AVAILABILITY/updatedBy" to adminEmail,
                        "$PATH_AVAILABILITY/clientClockHint" to now,
                    ),
                )
            }
        }.onFailure {
            Log.w(TAG, "Could not seed default support settings", it)
        }
    }

    /**
     * Updates an individual permission toggle (or support availability) using an RTDB
     * transaction to prevent stale overwrites, and appends a real audit entry to
     * `/support/permissionLogs`.
     */
    suspend fun updatePermission(
        adminId: String,
        key: SupportPermissionKey,
        expectedOldValue: Boolean,
        newValue: Boolean,
    ): Result<SupportPermissions> = runCatching {
        require(adminId.isNotBlank()) { "Authenticated admin required." }
        val targetPath = if (key == SupportPermissionKey.AVAILABILITY) {
            "$PATH_AVAILABILITY/online"
        } else {
            "$PATH_PERMISSIONS/${key.rtdbField}"
        }
        val parentPath = if (key == SupportPermissionKey.AVAILABILITY) {
            PATH_AVAILABILITY
        } else {
            PATH_PERMISSIONS
        }

        // Atomic RTDB transaction on the individual flag to detect concurrent admin edits
        val ref = AuraRealtimeDatabase.reference(targetPath)
        suspendCancellableCoroutine { cont ->
            ref.runTransaction(object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    val serverOld = currentData.getValue(Boolean::class.java) ?: key.defaultValue
                    if (serverOld != expectedOldValue && currentData.value != null) {
                        return Transaction.abort()
                    }
                    currentData.value = newValue
                    return Transaction.success(currentData)
                }

                override fun onComplete(
                    error: DatabaseError?,
                    committed: Boolean,
                    currentData: DataSnapshot?,
                ) {
                    when {
                        error != null -> if (cont.isActive) cont.resumeWithException(error.toException())
                        !committed -> if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException("Permission was changed concurrently. Please retry."),
                            )
                        }
                        else -> if (cont.isActive) cont.resume(Unit)
                    }
                }
            })
        }

        val logId = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        AuraRealtimeDatabase.updateMultiPath(
            mapOf(
                "$parentPath/updatedAt" to ServerValue.TIMESTAMP,
                "$parentPath/updatedBy" to adminId,
                "$PATH_PERMISSION_LOGS/$logId" to mapOf(
                    "adminId" to adminId,
                    "permission" to key.rtdbField,
                    "oldValue" to expectedOldValue,
                    "newValue" to newValue,
                    "timestamp" to ServerValue.TIMESTAMP,
                ),
            ),
        )

        val refreshed = AuraRealtimeDatabase.reference(PATH_SETTINGS)
        val snap = suspendCancellableCoroutine<DataSnapshot> { cont ->
            refreshed.get()
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }
        SupportCodec.parsePermissions(snap)
    }

    fun observePermissionLogs(limit: Int = 50): Flow<List<PermissionAuditLog>> =
        AuraRealtimeDatabase.observeSnapshot(PATH_PERMISSION_LOGS)
            .map { snapshot -> SupportCodec.parsePermissionLogs(snapshot, limit) }

    fun observePermissionLogsState(limit: Int = 50): Flow<SupportStreamState<List<PermissionAuditLog>>> =
        observePermissionLogs(limit)
            .map<List<PermissionAuditLog>, SupportStreamState<List<PermissionAuditLog>>> { SupportStreamState.Ready(it) }
            .onStart { emit(SupportStreamState.Loading) }
            .catch { err -> emit(SupportStreamState.Error(err.message ?: "Unable to load audit logs.")) }

    fun observeConversation(conversationId: String): Flow<SupportConversation?> =
        AuraRealtimeDatabase.observeSnapshot("$PATH_CONVERSATIONS/$conversationId")
            .map { snap -> SupportCodec.parseConversation(conversationId, snap) }

    fun observeConversationState(conversationId: String): Flow<SupportStreamState<SupportConversation?>> =
        observeConversation(conversationId)
            .map<SupportConversation?, SupportStreamState<SupportConversation?>> { SupportStreamState.Ready(it) }
            .onStart { emit(SupportStreamState.Loading) }
            .catch { err -> emit(SupportStreamState.Error(err.message ?: "Unable to load conversation.")) }

    fun observeAllConversations(): Flow<List<SupportConversation>> =
        AuraRealtimeDatabase.observeSnapshot(PATH_CONVERSATIONS)
            .map { snap -> SupportCodec.parseConversations(snap) }

    fun observeAllConversationsState(): Flow<SupportStreamState<List<SupportConversation>>> =
        observeAllConversations()
            .map<List<SupportConversation>, SupportStreamState<List<SupportConversation>>> { SupportStreamState.Ready(it) }
            .onStart { emit(SupportStreamState.Loading) }
            .catch { err -> emit(SupportStreamState.Error(err.message ?: "Unable to load conversations.")) }

    fun observeUnreadCountForUser(uid: String): Flow<Int> =
        if (uid.isBlank()) MutableStateFlow(0)
        else observeConversation(uid).map { it?.unreadForUser ?: 0 }.catch { emit(0) }

    fun observeTotalUnreadCountForAdmin(): Flow<Int> =
        observeAllConversations().map { list -> list.sumOf { it.unreadForAdmin } }.catch { emit(0) }

    fun observeMessages(conversationId: String): Flow<List<SupportMessage>> {
        val remoteFlow = AuraRealtimeDatabase.observeSnapshot("$PATH_MESSAGES/$conversationId")
            .map { snap -> SupportCodec.parseMessages(conversationId, snap) }
        return combine(remoteFlow, localPending) { remote, pendingMap ->
            SupportCodec.mergeMessages(remote, pendingMap[conversationId].orEmpty())
        }
    }

    fun observeMessagesState(conversationId: String): Flow<SupportStreamState<List<SupportMessage>>> {
        val remoteFlow = AuraRealtimeDatabase.observeSnapshot("$PATH_MESSAGES/$conversationId")
            .map { snap -> SupportCodec.parseMessages(conversationId, snap) }
        return combine(remoteFlow, localPending) { remote, pendingMap ->
            SupportCodec.mergeMessages(remote, pendingMap[conversationId].orEmpty())
        }
            .map<List<SupportMessage>, SupportStreamState<List<SupportMessage>>> { SupportStreamState.Ready(it) }
            .onStart { emit(SupportStreamState.Loading) }
            .catch { err -> emit(SupportStreamState.Error(err.message ?: "Unable to load support messages.")) }
    }

    suspend fun sendTextMessage(
        conversationId: String,
        senderId: String,
        senderRole: String,
        senderName: String,
        senderEmail: String,
        senderPhotoUrl: String?,
        rawText: String,
        permissions: SupportPermissions,
        existingConversation: SupportConversation?,
        existingMessageId: String? = null,
    ): Result<SupportMessage> = runCatching {
        require(senderId.isNotBlank()) { "Sign in to send support messages." }
        val cleanText = rawText.trim()
        require(cleanText.isNotEmpty()) { "Message cannot be empty." }
        require(cleanText.length <= SupportAttachmentClassifier.MAX_TEXT_CHARS) {
            "Message exceeds ${SupportAttachmentClassifier.MAX_TEXT_CHARS} characters."
        }
        if (!senderRole.equals("admin", ignoreCase = true)) {
            require(permissions.isUserAllowedToSend(SupportMessageType.TEXT)) {
                if (!permissions.supportOnline) "Support is currently offline."
                else "Text messaging is currently disabled by support."
            }
        }

        val messageId = existingMessageId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val pendingMsg = SupportMessage(
            id = messageId,
            conversationId = conversationId,
            senderId = senderId,
            senderRole = senderRole,
            senderName = senderName,
            senderPhotoUrl = senderPhotoUrl,
            type = SupportMessageType.TEXT,
            text = cleanText,
            createdAt = now,
            deliveryStatus = SupportDeliveryStatus.SENDING,
        )
        upsertLocalMessage(pendingMsg)

        try {
            commitMessageToRtdb(
                message = pendingMsg,
                senderEmail = senderEmail,
                existingConversation = existingConversation,
            )
            removeLocalMessage(conversationId, messageId)
            pendingMsg.copy(deliveryStatus = SupportDeliveryStatus.SENT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val friendly = mapRtdbWriteError(e, permissions, SupportMessageType.TEXT)
            upsertLocalMessage(
                pendingMsg.copy(
                    deliveryStatus = SupportDeliveryStatus.FAILED,
                    errorMessage = friendly,
                ),
            )
            error(friendly)
        }
    }

    suspend fun sendAttachmentMessage(
        conversationId: String,
        senderId: String,
        senderRole: String,
        senderName: String,
        senderEmail: String,
        senderPhotoUrl: String?,
        inspected: SupportAttachmentClassifier.InspectedAttachment,
        captionText: String,
        latestPermissionsProvider: () -> SupportPermissions,
        existingConversation: SupportConversation?,
        existingMessageId: String? = null,
        localUriString: String? = null,
    ): Result<SupportMessage> = runCatching {
        require(senderId.isNotBlank()) { "Sign in to send attachments." }
        val isAdmin = senderRole.equals("admin", ignoreCase = true)
        val initialPermissions = latestPermissionsProvider()
        if (!isAdmin) {
            require(initialPermissions.isUserAllowedToSend(inspected.type)) {
                disabledPermissionReason(initialPermissions, inspected.type)
            }
        }

        val messageId = existingMessageId ?: UUID.randomUUID().toString()
        cancelledMessageIds.remove(messageId)
        pendingInspectedAttachments[messageId] = inspected
        val now = System.currentTimeMillis()
        val initialMeta = SupportAttachmentMeta(
            storagePath = "",
            fileName = inspected.fileName,
            mimeType = inspected.mimeType,
            extension = inspected.extension,
            sizeBytes = inspected.sizeBytes,
            durationMs = inspected.durationMs,
            width = inspected.width,
            height = inspected.height,
            sha256 = inspected.sha256,
        )
        val uploadingMsg = SupportMessage(
            id = messageId,
            conversationId = conversationId,
            senderId = senderId,
            senderRole = senderRole,
            senderName = senderName,
            senderPhotoUrl = senderPhotoUrl,
            type = inspected.type,
            text = captionText.trim().take(SupportAttachmentClassifier.MAX_TEXT_CHARS),
            attachment = initialMeta,
            createdAt = now,
            deliveryStatus = SupportDeliveryStatus.UPLOADING,
            localUriString = localUriString,
            uploadProgress = 0.02f,
        )
        upsertLocalMessage(uploadingMsg)

        try {
            val uploadedMeta = storageService.uploadAttachment(
                conversationId = conversationId,
                messageId = messageId,
                inspected = inspected,
                onProgress = { progress ->
                    val currentPerms = latestPermissionsProvider()
                    if (!isAdmin && !currentPerms.isUserAllowedToSend(inspected.type)) {
                        cancelledMessageIds.add(messageId)
                        storageService.cancelUpload(messageId)
                    } else {
                        updateLocalProgress(conversationId, messageId, progress)
                    }
                },
            )

            // Re-verify live permissions before committing the message metadata
            val postUploadPerms = latestPermissionsProvider()
            if (cancelledMessageIds.contains(messageId) || (!isAdmin && !postUploadPerms.isUserAllowedToSend(inspected.type))) {
                storageService.deleteStorageObject(uploadedMeta.storagePath)
                pendingInspectedAttachments.remove(messageId)
                removeLocalMessage(conversationId, messageId)
                error(disabledPermissionReason(postUploadPerms, inspected.type))
            }

            val finalMsg = uploadingMsg.copy(
                attachment = uploadedMeta,
                deliveryStatus = SupportDeliveryStatus.SENDING,
                uploadProgress = 1f,
            )
            upsertLocalMessage(finalMsg)

            commitMessageToRtdb(
                message = finalMsg,
                senderEmail = senderEmail,
                existingConversation = existingConversation,
            )
            pendingInspectedAttachments.remove(messageId)
            removeLocalMessage(conversationId, messageId)
            finalMsg.copy(deliveryStatus = SupportDeliveryStatus.SENT)
        } catch (e: CancellationException) {
            storageService.cancelUpload(messageId)
            val perms = latestPermissionsProvider()
            if (cancelledMessageIds.remove(messageId)) {
                pendingInspectedAttachments.remove(messageId)
                removeLocalMessage(conversationId, messageId)
                error(disabledPermissionReason(perms, inspected.type))
            } else {
                pendingInspectedAttachments.remove(messageId)
                removeLocalMessage(conversationId, messageId)
                throw e
            }
        } catch (e: Throwable) {
            val perms = latestPermissionsProvider()
            val friendly = mapRtdbWriteError(e, perms, inspected.type)
            upsertLocalMessage(
                uploadingMsg.copy(
                    deliveryStatus = SupportDeliveryStatus.FAILED,
                    errorMessage = friendly,
                ),
            )
            error(friendly)
        }
    }

    fun cancelPendingUpload(conversationId: String, messageId: String) {
        cancelledMessageIds.add(messageId)
        pendingInspectedAttachments.remove(messageId)
        storageService.cancelUpload(messageId)
        removeLocalMessage(conversationId, messageId)
    }

    fun dismissFailedMessage(conversationId: String, messageId: String) {
        pendingInspectedAttachments.remove(messageId)
        removeLocalMessage(conversationId, messageId)
    }

    fun canRetryMessage(message: SupportMessage): Boolean =
        message.type == SupportMessageType.TEXT || pendingInspectedAttachments.containsKey(message.id)

    suspend fun retryFailedMessage(
        failed: SupportMessage,
        senderEmail: String,
        latestPermissionsProvider: () -> SupportPermissions,
        existingConversation: SupportConversation?,
    ): Result<SupportMessage> {
        if (failed.type == SupportMessageType.TEXT) {
            return retryFailedTextMessage(
                failed = failed,
                senderEmail = senderEmail,
                permissions = latestPermissionsProvider(),
                existingConversation = existingConversation,
            )
        }
        val inspected = pendingInspectedAttachments[failed.id]
            ?: return Result.failure(IllegalStateException("Original attachment data expired. Please select the file again."))
        return sendAttachmentMessage(
            conversationId = failed.conversationId,
            senderId = failed.senderId,
            senderRole = failed.senderRole,
            senderName = failed.senderName,
            senderEmail = senderEmail,
            senderPhotoUrl = failed.senderPhotoUrl,
            inspected = inspected,
            captionText = failed.text,
            latestPermissionsProvider = latestPermissionsProvider,
            existingConversation = existingConversation,
            existingMessageId = failed.id,
            localUriString = failed.localUriString,
        )
    }

    suspend fun retryFailedTextMessage(
        failed: SupportMessage,
        senderEmail: String,
        permissions: SupportPermissions,
        existingConversation: SupportConversation?,
    ): Result<SupportMessage> = sendTextMessage(
        conversationId = failed.conversationId,
        senderId = failed.senderId,
        senderRole = failed.senderRole,
        senderName = failed.senderName,
        senderEmail = senderEmail,
        senderPhotoUrl = failed.senderPhotoUrl,
        rawText = failed.text,
        permissions = permissions,
        existingConversation = existingConversation,
        existingMessageId = failed.id,
    )

    suspend fun markConversationRead(
        conversationId: String,
        readerRole: String,
        messages: List<SupportMessage>,
    ) {
        val isAdminReader = readerRole.equals("admin", ignoreCase = true)
        val updates = mutableMapOf<String, Any?>()
        if (isAdminReader) {
            updates["$PATH_CONVERSATIONS/$conversationId/unreadForAdmin"] = 0
        } else {
            updates["$PATH_CONVERSATIONS/$conversationId/unreadForUser"] = 0
        }
        messages.forEach { msg ->
            val fromOtherSide = if (isAdminReader) !msg.isFromAdmin else msg.isFromAdmin
            if (fromOtherSide && msg.deliveryStatus != SupportDeliveryStatus.READ && msg.deliveryStatus != SupportDeliveryStatus.FAILED) {
                updates["$PATH_MESSAGES/$conversationId/${msg.id}/deliveryStatus"] = SupportDeliveryStatus.READ.rtdbValue
            }
        }
        if (updates.isNotEmpty()) {
            runCatching { AuraRealtimeDatabase.updateMultiPath(updates) }
                .onFailure { Log.w(TAG, "markConversationRead failed for $conversationId", it) }
        }
    }

    suspend fun setConversationStatus(
        conversationId: String,
        status: SupportConversationStatus,
    ): Result<Unit> = runCatching {
        AuraRealtimeDatabase.write(
            "$PATH_CONVERSATIONS/$conversationId",
            mapOf("status" to status.rtdbValue),
        )
    }

    private suspend fun commitMessageToRtdb(
        message: SupportMessage,
        senderEmail: String,
        existingConversation: SupportConversation?,
    ) {
        val cid = message.conversationId
        val isAdminSender = message.isFromAdmin
        val msgPayload = buildMap<String, Any?> {
            put("senderId", message.senderId)
            put("senderRole", message.senderRole)
            put("senderName", message.senderName)
            message.senderPhotoUrl?.takeIf { it.isNotBlank() }?.let { put("senderPhotoUrl", it) }
            put("type", message.type.rtdbValue)
            if (message.text.isNotBlank()) put("text", message.text)
            message.attachment?.let { att ->
                put(
                    "attachment",
                    mapOf(
                        "storagePath" to att.storagePath,
                        "fileName" to att.fileName,
                        "mimeType" to att.mimeType,
                        "extension" to att.extension,
                        "sizeBytes" to att.sizeBytes,
                        "durationMs" to att.durationMs,
                        "width" to att.width,
                        "height" to att.height,
                        "sha256" to att.sha256,
                    ),
                )
            }
            put("createdAt", ServerValue.TIMESTAMP)
            put("deliveryStatus", SupportDeliveryStatus.SENT.rtdbValue)
        }

        val convBase = "$PATH_CONVERSATIONS/$cid"
        val updates = mutableMapOf<String, Any?>(
            "$PATH_MESSAGES/$cid/${message.id}" to msgPayload,
            "$convBase/userId" to cid,
            "$convBase/updatedAt" to ServerValue.TIMESTAMP,
            "$convBase/lastMessage" to message.previewSummary().take(500),
            "$convBase/lastMessageType" to message.type.rtdbValue,
        )
        if (existingConversation == null) {
            updates["$convBase/createdAt"] = ServerValue.TIMESTAMP
            updates["$convBase/status"] = SupportConversationStatus.OPEN.rtdbValue
        }
        if (!isAdminSender) {
            updates["$convBase/userName"] = message.senderName.ifBlank { existingConversation?.userName.orEmpty() }
            updates["$convBase/userEmail"] = senderEmail.ifBlank { existingConversation?.userEmail.orEmpty() }
            val photo = message.senderPhotoUrl ?: existingConversation?.userPhotoUrl
            if (!photo.isNullOrBlank()) updates["$convBase/userPhotoUrl"] = photo
            updates["$convBase/unreadForAdmin"] = (existingConversation?.unreadForAdmin ?: 0) + 1
            updates["$convBase/unreadForUser"] = 0
        } else {
            updates["$convBase/unreadForUser"] = (existingConversation?.unreadForUser ?: 0) + 1
            updates["$convBase/unreadForAdmin"] = 0
        }

        AuraRealtimeDatabase.updateMultiPath(updates)
    }

    private fun upsertLocalMessage(msg: SupportMessage) {
        localPending.update { map ->
            val current = map[msg.conversationId].orEmpty().filterNot { it.id == msg.id }
            map + (msg.conversationId to (current + msg))
        }
    }

    private fun updateLocalProgress(conversationId: String, messageId: String, progress: Float) {
        localPending.update { map ->
            val list = map[conversationId] ?: return@update map
            val updated = list.map { item ->
                if (item.id == messageId) item.copy(uploadProgress = progress) else item
            }
            map + (conversationId to updated)
        }
    }

    private fun removeLocalMessage(conversationId: String, messageId: String) {
        localPending.update { map ->
            val remaining = map[conversationId].orEmpty().filterNot { it.id == messageId }
            if (remaining.isEmpty()) map - conversationId else map + (conversationId to remaining)
        }
    }

    private fun disabledPermissionReason(permissions: SupportPermissions, type: SupportMessageType): String =
        if (!permissions.supportOnline) {
            "Support is currently offline."
        } else {
            "${type.label} messages are currently disabled by support."
        }

    private fun mapRtdbWriteError(
        error: Throwable,
        permissions: SupportPermissions,
        type: SupportMessageType,
    ): String {
        val raw = error.message.orEmpty()
        return when {
            raw.contains("Permission denied", ignoreCase = true) ->
                disabledPermissionReason(permissions, type)
            raw.isNotBlank() -> raw
            else -> "Could not send message. Tap retry to try again."
        }
    }
}

sealed interface SupportStreamState<out T> {
    data object Loading : SupportStreamState<Nothing>
    data class Ready<T>(val value: T) : SupportStreamState<T>
    data class Error(val message: String) : SupportStreamState<Nothing>
}

/**
 * Pure snapshot codecs & message merge logic kept separate for deterministic unit testing.
 */
object SupportCodec {
    fun parsePermissions(snapshot: DataSnapshot?): SupportPermissions {
        if (snapshot == null || !snapshot.exists()) {
            return SupportPermissions(
                text = true,
                voice = false,
                files = false,
                images = false,
                zip = false,
                supportOnline = true,
                loadedFromServer = true,
            )
        }
        val perms = snapshot.child("permissions")
        val avail = snapshot.child("availability")
        val online = avail.child("online").getValue(Boolean::class.java)
            ?: (avail.value as? Boolean)
            ?: true
        val updatedAt = (perms.child("updatedAt").value as? Number)?.toLong()
            ?: (avail.child("updatedAt").value as? Number)?.toLong()
            ?: 0L
        val updatedBy = perms.child("updatedBy").getValue(String::class.java)
            ?: avail.child("updatedBy").getValue(String::class.java)
            ?: ""
        return SupportPermissions(
            text = perms.child("text").getValue(Boolean::class.java) ?: true,
            voice = perms.child("voice").getValue(Boolean::class.java) ?: false,
            files = perms.child("files").getValue(Boolean::class.java) ?: false,
            images = perms.child("images").getValue(Boolean::class.java) ?: false,
            zip = perms.child("zip").getValue(Boolean::class.java) ?: false,
            supportOnline = online,
            updatedAt = updatedAt,
            updatedBy = updatedBy,
            loadedFromServer = true,
        )
    }

    fun parseConversation(conversationId: String, snapshot: DataSnapshot): SupportConversation? {
        if (!snapshot.exists()) return null
        val userId = snapshot.child("userId").getValue(String::class.java).orEmpty().ifBlank { conversationId }
        return SupportConversation(
            id = conversationId,
            userId = userId,
            userName = snapshot.child("userName").getValue(String::class.java).orEmpty(),
            userEmail = snapshot.child("userEmail").getValue(String::class.java).orEmpty(),
            userPhotoUrl = snapshot.child("userPhotoUrl").getValue(String::class.java)?.takeIf { it.isNotBlank() },
            createdAt = (snapshot.child("createdAt").value as? Number)?.toLong() ?: 0L,
            updatedAt = (snapshot.child("updatedAt").value as? Number)?.toLong() ?: 0L,
            lastMessage = snapshot.child("lastMessage").getValue(String::class.java).orEmpty(),
            lastMessageType = SupportMessageType.fromRtdb(snapshot.child("lastMessageType").getValue(String::class.java)),
            unreadForAdmin = (snapshot.child("unreadForAdmin").value as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            unreadForUser = (snapshot.child("unreadForUser").value as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            status = SupportConversationStatus.fromRtdb(snapshot.child("status").getValue(String::class.java)),
        )
    }

    fun parseConversations(snapshot: DataSnapshot): List<SupportConversation> {
        if (!snapshot.exists()) return emptyList()
        return snapshot.children.mapNotNull { child ->
            val key = child.key ?: return@mapNotNull null
            parseConversation(key, child)
        }.sortedByDescending { it.updatedAt }
    }

    fun parseMessages(conversationId: String, snapshot: DataSnapshot): List<SupportMessage> {
        if (!snapshot.exists()) return emptyList()
        return snapshot.children.mapNotNull { child ->
            val msgId = child.key ?: return@mapNotNull null
            val senderId = child.child("senderId").getValue(String::class.java) ?: return@mapNotNull null
            val senderRole = child.child("senderRole").getValue(String::class.java) ?: "user"
            val attSnap = child.child("attachment")
            val attachment = if (attSnap.exists()) {
                SupportAttachmentMeta(
                    storagePath = attSnap.child("storagePath").getValue(String::class.java).orEmpty(),
                    fileName = attSnap.child("fileName").getValue(String::class.java).orEmpty(),
                    mimeType = attSnap.child("mimeType").getValue(String::class.java).orEmpty(),
                    extension = attSnap.child("extension").getValue(String::class.java).orEmpty(),
                    sizeBytes = (attSnap.child("sizeBytes").value as? Number)?.toLong() ?: 0L,
                    durationMs = (attSnap.child("durationMs").value as? Number)?.toLong() ?: 0L,
                    width = (attSnap.child("width").value as? Number)?.toInt() ?: 0,
                    height = (attSnap.child("height").value as? Number)?.toInt() ?: 0,
                    sha256 = attSnap.child("sha256").getValue(String::class.java).orEmpty(),
                )
            } else {
                null
            }
            SupportMessage(
                id = msgId,
                conversationId = conversationId,
                senderId = senderId,
                senderRole = senderRole,
                senderName = child.child("senderName").getValue(String::class.java).orEmpty(),
                senderPhotoUrl = child.child("senderPhotoUrl").getValue(String::class.java)?.takeIf { it.isNotBlank() },
                type = SupportMessageType.fromRtdb(child.child("type").getValue(String::class.java)),
                text = child.child("text").getValue(String::class.java).orEmpty(),
                attachment = attachment,
                createdAt = (child.child("createdAt").value as? Number)?.toLong() ?: 0L,
                deliveryStatus = SupportDeliveryStatus.fromRtdb(child.child("deliveryStatus").getValue(String::class.java)),
            )
        }.sortedWith(compareBy<SupportMessage> { it.createdAt }.thenBy { it.id })
    }

    fun parsePermissionLogs(snapshot: DataSnapshot, limit: Int): List<PermissionAuditLog> {
        if (!snapshot.exists()) return emptyList()
        return snapshot.children.mapNotNull { child ->
            val id = child.key ?: return@mapNotNull null
            PermissionAuditLog(
                id = id,
                adminId = child.child("adminId").getValue(String::class.java).orEmpty(),
                permission = child.child("permission").getValue(String::class.java).orEmpty(),
                oldValue = child.child("oldValue").getValue(Boolean::class.java) ?: false,
                newValue = child.child("newValue").getValue(Boolean::class.java) ?: false,
                timestamp = (child.child("timestamp").value as? Number)?.toLong() ?: 0L,
            )
        }.sortedByDescending { it.timestamp }.take(limit)
    }

    /**
     * Merges confirmed remote messages with local optimistic/failed messages,
     * guaranteeing deduplication by message ID on reconnect.
     */
    fun mergeMessages(
        remote: List<SupportMessage>,
        local: List<SupportMessage>,
    ): List<SupportMessage> {
        if (local.isEmpty()) return remote.sortedWith(compareBy<SupportMessage> { it.createdAt }.thenBy { it.id })
        val byId = LinkedHashMap<String, SupportMessage>(remote.size + local.size)
        for (m in local) {
            byId[m.id] = m
        }
        // Remote confirmed state always wins over stale local optimistic items
        for (m in remote) {
            byId[m.id] = m
        }
        return byId.values.sortedWith(compareBy<SupportMessage> { it.createdAt }.thenBy { it.id })
    }
}
