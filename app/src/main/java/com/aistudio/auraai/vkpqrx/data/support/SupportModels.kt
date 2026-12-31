package Shabaz.aura.ai.data.support

import androidx.compose.runtime.Immutable

enum class SupportPermissionKey(
    val rtdbField: String,
    val label: String,
    val description: String,
    val defaultValue: Boolean,
) {
    TEXT(
        rtdbField = "text",
        label = "Text Messages",
        description = "Allow users to compose and send Markdown text messages to support.",
        defaultValue = true,
    ),
    VOICE(
        rtdbField = "voice",
        label = "Voice Messages",
        description = "Allow users to record and send voice audio messages.",
        defaultValue = false,
    ),
    FILES(
        rtdbField = "files",
        label = "Files & Documents",
        description = "Allow users to attach PDFs, Word documents, Excel spreadsheets, and permitted files.",
        defaultValue = false,
    ),
    IMAGES(
        rtdbField = "images",
        label = "Images",
        description = "Allow users to pick and send photos or screenshots.",
        defaultValue = false,
    ),
    ZIP(
        rtdbField = "zip",
        label = "ZIP Archives",
        description = "Allow users to upload compressed .zip archives.",
        defaultValue = false,
    ),
    AVAILABILITY(
        rtdbField = "online",
        label = "Support Availability",
        description = "Master online status for user support messaging. Does not overwrite individual toggles.",
        defaultValue = true,
    );

    companion object {
        val userToggles: List<SupportPermissionKey> = listOf(TEXT, VOICE, FILES, IMAGES, ZIP)
        fun fromField(field: String): SupportPermissionKey? =
            entries.firstOrNull { it.rtdbField.equals(field, ignoreCase = true) }
    }
}

@Immutable
data class SupportPermissions(
    val text: Boolean = true,
    val voice: Boolean = false,
    val files: Boolean = false,
    val images: Boolean = false,
    val zip: Boolean = false,
    val supportOnline: Boolean = true,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val loadedFromServer: Boolean = false,
) {
    fun isEnabled(key: SupportPermissionKey): Boolean = when (key) {
        SupportPermissionKey.TEXT -> text
        SupportPermissionKey.VOICE -> voice
        SupportPermissionKey.FILES -> files
        SupportPermissionKey.IMAGES -> images
        SupportPermissionKey.ZIP -> zip
        SupportPermissionKey.AVAILABILITY -> supportOnline
    }

    fun isUserAllowedToSend(type: SupportMessageType): Boolean {
        if (!supportOnline) return false
        return when (type) {
            SupportMessageType.TEXT -> text
            SupportMessageType.VOICE -> voice
            SupportMessageType.IMAGE -> images
            SupportMessageType.ZIP -> zip
            SupportMessageType.PDF,
            SupportMessageType.WORD,
            SupportMessageType.SPREADSHEET,
            SupportMessageType.FILE -> files
        }
    }

    fun withToggle(key: SupportPermissionKey, value: Boolean): SupportPermissions = when (key) {
        SupportPermissionKey.TEXT -> copy(text = value)
        SupportPermissionKey.VOICE -> copy(voice = value)
        SupportPermissionKey.FILES -> copy(files = value)
        SupportPermissionKey.IMAGES -> copy(images = value)
        SupportPermissionKey.ZIP -> copy(zip = value)
        SupportPermissionKey.AVAILABILITY -> copy(supportOnline = value)
    }

    fun enabledAttachmentCount(): Int =
        listOf(voice, files, images, zip).count { it }
}

enum class SupportMessageType(
    val rtdbValue: String,
    val label: String,
) {
    TEXT("text", "Text"),
    VOICE("voice", "Voice message"),
    IMAGE("image", "Image"),
    PDF("pdf", "PDF document"),
    WORD("word", "Word document"),
    SPREADSHEET("spreadsheet", "Spreadsheet"),
    ZIP("zip", "ZIP archive"),
    FILE("file", "File attachment");

    val isAttachment: Boolean get() = this != TEXT

    fun requiredPermission(): SupportPermissionKey = when (this) {
        TEXT -> SupportPermissionKey.TEXT
        VOICE -> SupportPermissionKey.VOICE
        IMAGE -> SupportPermissionKey.IMAGES
        ZIP -> SupportPermissionKey.ZIP
        PDF, WORD, SPREADSHEET, FILE -> SupportPermissionKey.FILES
    }

    companion object {
        fun fromRtdb(raw: String?): SupportMessageType =
            entries.firstOrNull { it.rtdbValue.equals(raw, ignoreCase = true) } ?: FILE
    }
}

enum class SupportDeliveryStatus(val rtdbValue: String, val label: String) {
    SENDING("sending", "Sending"),
    UPLOADING("uploading", "Uploading"),
    SENT("sent", "Sent"),
    DELIVERED("delivered", "Delivered"),
    READ("read", "Read"),
    FAILED("failed", "Failed");

    companion object {
        fun fromRtdb(raw: String?): SupportDeliveryStatus =
            entries.firstOrNull { it.rtdbValue.equals(raw, ignoreCase = true) } ?: SENT
    }
}

enum class SupportConversationStatus(val rtdbValue: String, val label: String) {
    OPEN("open", "Open"),
    PENDING("pending", "Pending"),
    RESOLVED("resolved", "Resolved");

    companion object {
        fun fromRtdb(raw: String?): SupportConversationStatus =
            entries.firstOrNull { it.rtdbValue.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

@Immutable
data class SupportAttachmentMeta(
    val storagePath: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val extension: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val sha256: String = "",
)

@Immutable
data class SupportMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderRole: String,
    val senderName: String = "",
    val senderPhotoUrl: String? = null,
    val type: SupportMessageType = SupportMessageType.TEXT,
    val text: String = "",
    val attachment: SupportAttachmentMeta? = null,
    val createdAt: Long = 0L,
    val deliveryStatus: SupportDeliveryStatus = SupportDeliveryStatus.SENT,
    val localUriString: String? = null,
    val uploadProgress: Float = 0f,
    val errorMessage: String? = null,
) {
    val isFromAdmin: Boolean get() = senderRole.equals("admin", ignoreCase = true)

    fun previewSummary(): String = when (type) {
        SupportMessageType.TEXT -> text.trim().ifBlank { "Message" }.take(120)
        SupportMessageType.VOICE -> "Voice message"
        SupportMessageType.IMAGE -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "Image: $it" } ?: "Image"
        SupportMessageType.PDF -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "PDF: $it" } ?: "PDF document"
        SupportMessageType.WORD -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "Word: $it" } ?: "Word document"
        SupportMessageType.SPREADSHEET -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "Sheet: $it" } ?: "Spreadsheet"
        SupportMessageType.ZIP -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "ZIP: $it" } ?: "ZIP archive"
        SupportMessageType.FILE -> attachment?.fileName?.takeIf { it.isNotBlank() }?.let { "File: $it" } ?: "Attachment"
    }
}

@Immutable
data class SupportConversation(
    val id: String,
    val userId: String,
    val userName: String = "",
    val userEmail: String = "",
    val userPhotoUrl: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lastMessage: String = "",
    val lastMessageType: SupportMessageType = SupportMessageType.TEXT,
    val unreadForAdmin: Int = 0,
    val unreadForUser: Int = 0,
    val status: SupportConversationStatus = SupportConversationStatus.OPEN,
)

@Immutable
data class PermissionAuditLog(
    val id: String,
    val adminId: String,
    val permission: String,
    val oldValue: Boolean,
    val newValue: Boolean,
    val timestamp: Long,
)
