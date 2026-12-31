package Shabaz.aura.ai.data.diagnostics

import kotlinx.serialization.Serializable

@Serializable
enum class ErrorSeverity(val key: String, val label: String) {
    CRITICAL("critical", "Critical"),
    HIGH("high", "High"),
    MEDIUM("medium", "Medium"),
    LOW("low", "Low");

    companion object {
        fun fromKey(value: String?): ErrorSeverity =
            entries.firstOrNull { it.key.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: MEDIUM
    }
}

@Serializable
enum class BugStatus(val key: String, val label: String) {
    NEW("new", "New"),
    INVESTIGATING("investigating", "Investigating"),
    WAITING_FOR_USER("waiting_for_user", "Waiting for User"),
    FIX_IN_PROGRESS("fix_in_progress", "Fix in Progress"),
    FIXED("fixed", "Fixed"),
    RESOLVED("resolved", "Resolved"),
    DUPLICATE("duplicate", "Duplicate"),
    INVALID_REPORT("invalid_report", "Invalid Report");

    companion object {
        fun fromKey(value: String?): BugStatus =
            entries.firstOrNull { it.key.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: NEW
    }
}

@Serializable
enum class DeliveryStatus(val key: String, val label: String) {
    PENDING("pending", "Pending"),
    SUBMITTED("submitted", "Submitted"),
    QUEUED_OFFLINE("queued_offline", "Queued Offline"),
    FAILED("failed", "Failed");

    companion object {
        fun fromKey(value: String?): DeliveryStatus =
            entries.firstOrNull { it.key.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: PENDING
    }
}

@Serializable
data class DiagnosticBreadcrumb(
    val timestampMs: Long,
    val component: String,
    val event: String,
    val detail: String = "",
)

@Serializable
data class DiagnosticStatusChange(
    val adminEmail: String,
    val previousStatus: String,
    val newStatus: String,
    val timestampMs: Long,
    val note: String = "",
)

@Serializable
data class AiInvestigationResult(
    val exactCause: String = "",
    val likelyLocation: String = "",
    val sourceFile: String = "",
    val methodName: String = "",
    val dependencyRelated: String = "",
    val nativeCompatIssue: String = "",
    val initializationIssue: String = "",
    val suggestedChanges: String = "",
    val recommendedTests: String = "",
    val potentialRegressions: String = "",
    val rawSummary: String = "",
    val analyzedAtMs: Long = 0L,
    val analyzedBy: String = "",
)

@Serializable
data class DiagnosticReport(
    val reportId: String,
    val signature: String,
    val errorTitle: String,
    val severity: String = ErrorSeverity.MEDIUM.key,
    val exceptionClass: String,
    val originalMessage: String,
    val originalStackTrace: String,
    val causeChain: String = "",
    val nativeBacktrace: String = "",
    val nativeSignal: String = "",
    val jniError: String = "",
    val missingLibrary: String = "",
    val component: String = "App",
    val module: String = "app",
    val sourceFile: String = "",
    val className: String = "",
    val methodName: String = "",
    val lineNumber: Int = -1,
    val threadName: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val appVersion: String = "",
    val buildNumber: Int = 0,
    val androidVersion: String = "",
    val manufacturer: String = "",
    val deviceModel: String = "",
    val architecture: String = "",
    val installationId: String = "",
    val appState: String = "foreground",
    val createdAt: Long = System.currentTimeMillis(),
    val firstSeen: Long = createdAt,
    val lastSeen: Long = createdAt,
    val occurrenceCount: Long = 1L,
    val affectedUsers: List<String> = emptyList(),
    val status: String = BugStatus.NEW.key,
    val deliveryStatus: String = DeliveryStatus.PENDING.key,
    val internalContext: Map<String, String> = emptyMap(),
    val breadcrumbs: List<DiagnosticBreadcrumb> = emptyList(),
    val statusHistory: List<DiagnosticStatusChange> = emptyList(),
    val aiDiagnosis: AiInvestigationResult? = null,
    val fatal: Boolean = false,
    val recoverable: Boolean = true,
) {
    val severityEnum: ErrorSeverity get() = ErrorSeverity.fromKey(severity)
    val statusEnum: BugStatus get() = BugStatus.fromKey(status)
    val deliveryEnum: DeliveryStatus get() = DeliveryStatus.fromKey(deliveryStatus)
}

@Serializable
data class BugGroup(
    val groupId: String,
    val signature: String,
    val errorTitle: String,
    val exceptionClass: String,
    val missingLibrary: String = "",
    val severity: String = ErrorSeverity.MEDIUM.key,
    val occurrenceCount: Long = 1L,
    val affectedUsers: List<String> = emptyList(),
    val firstSeen: Long = 0L,
    val lastSeen: Long = 0L,
    val status: String = BugStatus.NEW.key,
    val latestReportId: String = "",
)

@Serializable
data class SupportMessageRecord(
    val id: String,
    val userId: String,
    val reportId: String,
    val title: String,
    val message: String,
    val channel: String = "both", // in_app | push | both
    val createdAt: Long = System.currentTimeMillis(),
    val deliveryStatus: String = "sent",
    val readStatus: String = "unread",
    val sentBy: String = "",
)

/**
 * Clean, strictly non-technical payload shown to normal users.
 * Never carries stack traces, raw exception classes, file paths, or internal names.
 */
data class UserErrorEvent(
    val reportId: String,
    val title: String,
    val message: String,
    val deliveryStatus: DeliveryStatus,
    val canRetry: Boolean,
    val fatal: Boolean,
    val onRetry: (() -> Unit)? = null,
)
