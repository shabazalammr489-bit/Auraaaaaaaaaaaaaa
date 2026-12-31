package Shabaz.aura.ai.data.diagnostics

import Shabaz.aura.ai.data.cloud.FirebaseContract
import Shabaz.aura.ai.data.cloud.AuraAdminCallables
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Realtime Database-backed diagnostic reporting, bug grouping, status audit history,
 * and admin-to-user support messaging repository.
 *
 * Uses existing Aura Firebase infrastructure without rebuilding databases.
 * Collections are read from their RTDB roots and sorted client-side.
 */
class AuraDiagnosticRepository {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Submits a diagnostic report idempotently using [report.reportId] as its
     * RTDB key, and updates the matching diagnostics/groups record.
     * Throws on failure so callers never claim receipt before server confirmation.
     */
    suspend fun submitReport(report: DiagnosticReport): DiagnosticReport {
        val confirmed = report.copy(deliveryStatus = DeliveryStatus.SUBMITTED.key)

        val payload = linkedMapOf<String, Any?>(
            "reportId" to confirmed.reportId,
            "signature" to confirmed.signature,
            "errorTitle" to confirmed.errorTitle,
            "severity" to confirmed.severity,
            "exceptionClass" to confirmed.exceptionClass,
            "originalMessage" to confirmed.originalMessage,
            "originalStackTrace" to confirmed.originalStackTrace.take(64_000),
            "causeChain" to confirmed.causeChain.take(8_000),
            "nativeBacktrace" to confirmed.nativeBacktrace.take(32_000),
            "nativeSignal" to confirmed.nativeSignal,
            "jniError" to confirmed.jniError,
            "missingLibrary" to confirmed.missingLibrary,
            "component" to confirmed.component,
            "module" to confirmed.module,
            "sourceFile" to confirmed.sourceFile,
            "className" to confirmed.className,
            "methodName" to confirmed.methodName,
            "lineNumber" to confirmed.lineNumber,
            "threadName" to confirmed.threadName,
            "userId" to confirmed.userId,
            "userName" to confirmed.userName,
            "userEmail" to confirmed.userEmail,
            "appVersion" to confirmed.appVersion,
            "buildNumber" to confirmed.buildNumber,
            "androidVersion" to confirmed.androidVersion,
            "manufacturer" to confirmed.manufacturer,
            "deviceModel" to confirmed.deviceModel,
            "architecture" to confirmed.architecture,
            "installationId" to confirmed.installationId,
            "appState" to confirmed.appState,
            "createdAt" to confirmed.createdAt,
            "firstSeen" to confirmed.firstSeen,
            "lastSeen" to confirmed.lastSeen,
            "occurrenceCount" to confirmed.occurrenceCount,
            "affectedUsers" to confirmed.affectedUsers.distinct().take(100),
            "status" to confirmed.status,
            "deliveryStatus" to DeliveryStatus.SUBMITTED.key,
            "internalContext" to confirmed.internalContext,
            "breadcrumbsJson" to json.encodeToString(confirmed.breadcrumbs.takeLast(40)),
            "statusHistoryJson" to json.encodeToString(confirmed.statusHistory),
            "fatal" to confirmed.fatal,
            "recoverable" to confirmed.recoverable,
            "serverReceivedAt" to System.currentTimeMillis(),
        )

        val response = AuraAdminCallables.call(
            FirebaseContract.Callables.SUBMIT_DIAGNOSTIC_REPORT,
            mapOf("report" to payload),
        )
        check(response["reportId"] == confirmed.reportId) {
            "The diagnostic service did not confirm report ${confirmed.reportId}."
        }
        return confirmed
    }

    fun observeReports(limit: Int = 250): Flow<List<DiagnosticReport>> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.DIAGNOSTIC_REPORTS).map { reports ->
            reports.orEmpty().mapNotNull { (id, value) -> value.asStringMap()?.toDiagnosticReport(id) }
                .sortedByDescending { it.lastSeen }.take(limit)
        }

    suspend fun getReports(limit: Int = 250): List<DiagnosticReport> =
        AuraRealtimeDatabase.read(FirebaseContract.Paths.DIAGNOSTIC_REPORTS).orEmpty()
            .mapNotNull { (id, value) -> value.asStringMap()?.toDiagnosticReport(id) }
            .sortedByDescending { it.lastSeen }.take(limit)

    fun observeBugGroups(limit: Int = 200): Flow<List<BugGroup>> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.DIAGNOSTIC_GROUPS).map { groups ->
            groups.orEmpty().mapNotNull { (id, value) -> value.asStringMap()?.toBugGroup(id) }
                .sortedByDescending { it.lastSeen }.take(limit)
        }

    suspend fun updateReportStatus(
        report: DiagnosticReport,
        newStatus: BugStatus,
        adminEmail: String,
        note: String,
    ): DiagnosticReport {
        val now = System.currentTimeMillis()
        val entry = DiagnosticStatusChange(
            adminEmail = adminEmail,
            previousStatus = report.status,
            newStatus = newStatus.key,
            timestampMs = now,
            note = note.trim(),
        )
        val updatedHistory = report.statusHistory + entry
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_UPDATE_DIAGNOSTIC_STATUS,
            mapOf(
                "reportId" to report.reportId,
                "signature" to report.signature,
                "status" to newStatus.key,
                "statusHistoryJson" to json.encodeToString(updatedHistory),
                "note" to note.trim().ifBlank { "${report.statusEnum.label} -> ${newStatus.label}" },
                "adminEmail" to adminEmail,
            ),
        )
        return report.copy(status = newStatus.key, statusHistory = updatedHistory)
    }

    suspend fun saveAiDiagnosis(
        reportId: String,
        result: AiInvestigationResult,
    ) {
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_SAVE_DIAGNOSTIC_DIAGNOSIS,
            mapOf("reportId" to reportId, "aiDiagnosisJson" to json.encodeToString(result)),
        )
    }

    suspend fun sendSupportMessage(
        report: DiagnosticReport,
        title: String,
        message: String,
        channel: String, // "in_app" | "push" | "both"
        adminEmail: String,
    ): SupportMessageRecord {
        val now = System.currentTimeMillis()
        val msgId = "sup_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val record = SupportMessageRecord(
            id = msgId,
            userId = report.userId,
            reportId = report.reportId,
            title = title.trim(),
            message = message.trim(),
            channel = channel,
            createdAt = now,
            deliveryStatus = "delivered",
            readStatus = "unread",
            sentBy = adminEmail,
        )
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_SEND_DIAGNOSTIC_SUPPORT_MESSAGE,
            mapOf(
                "messageId" to msgId,
                "userId" to record.userId,
                "reportId" to record.reportId,
                "title" to record.title,
                "message" to record.message,
                "channel" to record.channel,
                "adminEmail" to adminEmail,
            ),
        )
        return record
    }

    suspend fun supportMessagesForReport(reportId: String): List<SupportMessageRecord> =
        AuraRealtimeDatabase.read(FirebaseContract.Paths.DIAGNOSTIC_SUPPORT_MESSAGES).orEmpty()
            .mapNotNull { (id, value) -> value.asStringMap()?.takeIf { it.stringValue("reportId") == reportId }?.let { doc ->
                SupportMessageRecord(
                    id = doc.stringValue("id") ?: id,
                    userId = doc.stringValue("userId").orEmpty(),
                    reportId = doc.stringValue("reportId").orEmpty(),
                    title = doc.stringValue("title").orEmpty(),
                    message = doc.stringValue("message").orEmpty(),
                    channel = doc.stringValue("channel") ?: "both",
                    createdAt = doc.longValue("createdAt") ?: 0L,
                    deliveryStatus = doc.stringValue("deliveryStatus") ?: "sent",
                    readStatus = doc.stringValue("readStatus") ?: "unread",
                    sentBy = doc.stringValue("sentBy").orEmpty(),
                )
            } }
            .sortedByDescending { it.createdAt }

    private fun Map<String, Any?>.toDiagnosticReport(id: String): DiagnosticReport? {
        val reportId = stringValue("reportId") ?: id
        val exceptionClass = stringValue("exceptionClass") ?: return null
        val breadcrumbs = stringValue("breadcrumbsJson")?.let { raw ->
            runCatching { json.decodeFromString<List<DiagnosticBreadcrumb>>(raw) }.getOrNull()
        }.orEmpty()
        val history = stringValue("statusHistoryJson")?.let { raw ->
            runCatching { json.decodeFromString<List<DiagnosticStatusChange>>(raw) }.getOrNull()
        }.orEmpty()
        val ai = stringValue("aiDiagnosisJson")?.let { raw ->
            runCatching { json.decodeFromString<AiInvestigationResult>(raw) }.getOrNull()
        }
        val contextMap = (this["internalContext"] as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> (k as? String)?.let { it to (v?.toString().orEmpty()) } }
            ?.toMap()
            .orEmpty()
        val affected = (this["affectedUsers"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val createdAt = longValue("createdAt") ?: longValue("serverReceivedAt") ?: 0L
        return DiagnosticReport(
            reportId = reportId,
            signature = stringValue("signature").orEmpty(),
            errorTitle = stringValue("errorTitle") ?: exceptionClass,
            severity = stringValue("severity") ?: ErrorSeverity.MEDIUM.key,
            exceptionClass = exceptionClass,
            originalMessage = stringValue("originalMessage").orEmpty(),
            originalStackTrace = stringValue("originalStackTrace").orEmpty(),
            causeChain = stringValue("causeChain").orEmpty(),
            nativeBacktrace = stringValue("nativeBacktrace").orEmpty(),
            nativeSignal = stringValue("nativeSignal").orEmpty(),
            jniError = stringValue("jniError").orEmpty(),
            missingLibrary = stringValue("missingLibrary").orEmpty(),
            component = stringValue("component") ?: "App",
            module = stringValue("module") ?: "app",
            sourceFile = stringValue("sourceFile").orEmpty(),
            className = stringValue("className").orEmpty(),
            methodName = stringValue("methodName").orEmpty(),
            lineNumber = (longValue("lineNumber") ?: -1L).toInt(),
            threadName = stringValue("threadName").orEmpty(),
            userId = stringValue("userId").orEmpty(),
            userName = stringValue("userName").orEmpty(),
            userEmail = stringValue("userEmail").orEmpty(),
            appVersion = stringValue("appVersion").orEmpty(),
            buildNumber = (longValue("buildNumber") ?: 0L).toInt(),
            androidVersion = stringValue("androidVersion").orEmpty(),
            manufacturer = stringValue("manufacturer").orEmpty(),
            deviceModel = stringValue("deviceModel").orEmpty(),
            architecture = stringValue("architecture").orEmpty(),
            installationId = stringValue("installationId").orEmpty(),
            appState = stringValue("appState") ?: "foreground",
            createdAt = createdAt,
            firstSeen = longValue("firstSeen") ?: createdAt,
            lastSeen = longValue("lastSeen") ?: createdAt,
            occurrenceCount = longValue("occurrenceCount") ?: 1L,
            affectedUsers = affected,
            status = stringValue("status") ?: BugStatus.NEW.key,
            deliveryStatus = stringValue("deliveryStatus") ?: DeliveryStatus.SUBMITTED.key,
            internalContext = contextMap,
            breadcrumbs = breadcrumbs,
            statusHistory = history,
            aiDiagnosis = ai,
            fatal = booleanValue("fatal") ?: false,
            recoverable = booleanValue("recoverable") ?: true,
        )
    }

    private fun Map<String, Any?>.toBugGroup(id: String): BugGroup? {
        val groupId = stringValue("groupId") ?: id
        val sig = stringValue("signature") ?: groupId
        return BugGroup(
            groupId = groupId,
            signature = sig,
            errorTitle = stringValue("errorTitle").orEmpty(),
            exceptionClass = stringValue("exceptionClass").orEmpty(),
            missingLibrary = stringValue("missingLibrary").orEmpty(),
            severity = stringValue("severity") ?: ErrorSeverity.MEDIUM.key,
            occurrenceCount = longValue("occurrenceCount") ?: 1L,
            affectedUsers = (this["affectedUsers"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            firstSeen = longValue("firstSeen") ?: 0L,
            lastSeen = longValue("lastSeen") ?: 0L,
            status = stringValue("status") ?: BugStatus.NEW.key,
            latestReportId = stringValue("latestReportId").orEmpty(),
        )
    }

    private fun Any?.asStringMap(): Map<String, Any?>? {
        val map = this as? Map<*, *> ?: return null
        return map.entries.mapNotNull { (key, value) ->
            (key as? String)?.let { it to value }
        }.toMap()
    }

    private fun Map<String, Any?>.stringValue(key: String): String? = this[key] as? String
    private fun Map<String, Any?>.longValue(key: String): Long? = (this[key] as? Number)?.toLong()
    private fun Map<String, Any?>.booleanValue(key: String): Boolean? = this[key] as? Boolean
}
