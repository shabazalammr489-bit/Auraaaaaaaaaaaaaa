package Shabaz.aura.ai.data.diagnostics

import java.security.MessageDigest
import java.util.UUID

/**
 * Sanitizes ONLY secrets and credentials from diagnostic payloads while
 * preserving full technical details (exception class names, package names,
 * filesystem paths, shared library names, and stack frames) for admins.
 */
object AuraErrorSanitizer {

    private val BEARER_PATTERN = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val HEADER_SECRET = Regex(
        """(?i)(authorization|x-api-key|x-auth-token|cookie|set-cookie|proxy-authorization)(\s*:\s*)[^\r\n,;]+"""
    )
    private val KEY_VALUE_SECRET = Regex(
        """(?i)("?(?:api[_-]?key|access[_-]?token|refresh[_-]?token|id[_-]?token|auth[_-]?token|session[_-]?token|session[_-]?secret|client[_-]?secret|private[_-]?key|password|passwd|pwd|secret|token|credential|firebase[_-]?token)"?\s*[:=]\s*"?)([^\s"',;}\]]+)"""
    )
    private val URL_QUERY_SECRET = Regex(
        """(?i)([?&](?:key|api_key|apikey|token|access_token|refresh_token|id_token|secret|password|auth|signature|sig)=)([^&\s#]+)"""
    )
    private val KNOWN_KEY_PREFIXES = Regex(
        """\b(?:sk-[A-Za-z0-9_-]{16,}|gsk_[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|xox[baprs]-[A-Za-z0-9-]{10,}|eyJ[A-Za-z0-9_-]{12,}\.[A-Za-z0-9_-]{12,}\.[A-Za-z0-9_-]{12,})"""
    )
    private val PEM_PRIVATE_KEY = Regex(
        """-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----"""
    )

    private val SENSITIVE_MAP_KEY = Regex(
        """(?i)(api[_-]?key|password|passwd|pwd|secret|token|authorization|cookie|credential|private[_-]?key|auth)"""
    )

    private val MISSING_LIBRARY_PATTERN = Regex(
        """(?:library\s+"([^"]+\.so)"|couldn't find\s+"([^"]+\.so)"|lib([A-Za-z0-9_.-]+)\.so)""",
        RegexOption.IGNORE_CASE,
    )

    fun redact(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        return raw
            .replace(PEM_PRIVATE_KEY, "[REDACTED_PRIVATE_KEY]")
            .replace(BEARER_PATTERN) { "${it.groupValues[1]} [REDACTED]" }
            .replace(HEADER_SECRET) { "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]" }
            .replace(URL_QUERY_SECRET) { "${it.groupValues[1]}[REDACTED]" }
            .replace(KEY_VALUE_SECRET) { "${it.groupValues[1]}[REDACTED]" }
            .replace(KNOWN_KEY_PREFIXES, "[REDACTED_SECRET]")
    }

    fun redactMap(values: Map<String, String>): Map<String, String> =
        values.mapValues { (k, v) ->
            if (SENSITIVE_MAP_KEY.containsMatchIn(k)) "[REDACTED]" else redact(v)
        }

    fun extractMissingLibrary(message: String, stackTrace: String): String {
        val combined = "$message\n$stackTrace"
        val match = MISSING_LIBRARY_PATTERN.find(combined) ?: return ""
        val raw = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty()
        return when {
            raw.isBlank() -> ""
            raw.endsWith(".so", ignoreCase = true) -> raw
            else -> "lib$raw.so"
        }
    }

    fun buildCauseChain(error: Throwable): String {
        val parts = mutableListOf<String>()
        var current: Throwable? = error
        var depth = 0
        val seen = mutableSetOf<Throwable>()
        while (current != null && depth < 12 && seen.add(current)) {
            val prefix = if (depth == 0) "Root" else "Caused by ($depth)"
            val msg = redact(current.message).ifBlank { "(no message)" }
            parts += "$prefix: ${current::class.java.name}: $msg"
            current = current.cause
            depth++
        }
        return parts.joinToString("\n")
    }

    fun primaryFrame(error: Throwable): StackTraceElement? {
        val frames = error.stackTrace
        // Prefer the first frame inside Aura's package so admins see the exact app call site.
        return frames.firstOrNull { it.className.startsWith("Shabaz.aura.ai") }
            ?: frames.firstOrNull()
    }

    fun inferTitle(exceptionClass: String, message: String, missingLibrary: String, component: String): String {
        val simple = exceptionClass.substringAfterLast('.').ifBlank { "Error" }
        return when {
            missingLibrary.isNotBlank() -> "Missing native library: $missingLibrary"
            exceptionClass.contains("OutOfMemoryError") -> "Out of memory in $component"
            exceptionClass.contains("UnsatisfiedLinkError") -> "Native link failure in $component"
            message.isNotBlank() -> "$simple: ${redact(message).take(72)}"
            else -> "$simple in $component"
        }
    }

    fun generateReportId(): String {
        val hex = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        return "AURA-$hex"
    }

    fun computeSignature(
        exceptionClass: String,
        sourceFile: String,
        methodName: String,
        missingLibrary: String,
    ): String {
        val key = listOf(
            exceptionClass.trim(),
            missingLibrary.trim().lowercase(),
            sourceFile.trim(),
            methodName.trim(),
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return "grp_" + digest.take(10).joinToString("") { "%02x".format(it) }
    }

    fun buildDownloadableReport(report: DiagnosticReport): String = buildString {
        appendLine("========================================")
        appendLine("AURA AI DIAGNOSTIC REPORT")
        appendLine("========================================")
        appendLine("Report ID       : ${report.reportId}")
        appendLine("Group Signature : ${report.signature}")
        appendLine("Severity        : ${report.severityEnum.label}")
        appendLine("Status          : ${report.statusEnum.label}")
        appendLine("Delivery        : ${report.deliveryEnum.label}")
        appendLine("Fatal           : ${report.fatal}")
        appendLine("Occurrences     : ${report.occurrenceCount}")
        appendLine("Affected Users  : ${report.affectedUsers.size}")
        appendLine("Timestamp (ms)  : ${report.createdAt}")
        appendLine()
        appendLine("--- USER ---")
        appendLine("Name            : ${report.userName.ifBlank { "Anonymous" }}")
        appendLine("Email           : ${report.userEmail.ifBlank { "N/A" }}")
        appendLine("UID             : ${report.userId.ifBlank { "anonymous" }}")
        appendLine()
        appendLine("--- LOCATION ---")
        appendLine("Component       : ${report.component}")
        appendLine("Module          : ${report.module}")
        appendLine("Class           : ${report.className}")
        appendLine("Method          : ${report.methodName}")
        appendLine("Source File     : ${report.sourceFile}")
        appendLine("Line            : ${if (report.lineNumber >= 0) report.lineNumber else "unknown"}")
        appendLine("Thread          : ${report.threadName}")
        appendLine()
        appendLine("--- ORIGINAL ERROR ---")
        appendLine("Exception Class : ${report.exceptionClass}")
        appendLine("Message         : ${report.originalMessage}")
        if (report.missingLibrary.isNotBlank()) appendLine("Missing Library : ${report.missingLibrary}")
        if (report.jniError.isNotBlank()) appendLine("JNI Error       : ${report.jniError}")
        if (report.nativeSignal.isNotBlank()) appendLine("Native Signal   : ${report.nativeSignal}")
        appendLine()
        if (report.causeChain.isNotBlank()) {
            appendLine("--- CAUSE CHAIN ---")
            appendLine(report.causeChain)
            appendLine()
        }
        appendLine("--- ENVIRONMENT ---")
        appendLine("App Version     : ${report.appVersion} (${report.buildNumber})")
        appendLine("Android         : ${report.androidVersion}")
        appendLine("Device          : ${report.manufacturer} ${report.deviceModel}")
        appendLine("Architecture    : ${report.architecture}")
        appendLine("Installation ID : ${report.installationId}")
        appendLine("App State       : ${report.appState}")
        appendLine()
        if (report.internalContext.isNotEmpty()) {
            appendLine("--- INTERNAL CONTEXT ---")
            report.internalContext.forEach { (k, v) -> appendLine("$k: $v") }
            appendLine()
        }
        appendLine("--- FULL STACK TRACE ---")
        appendLine(report.originalStackTrace)
        if (report.nativeBacktrace.isNotBlank()) {
            appendLine()
            appendLine("--- NATIVE BACKTRACE ---")
            appendLine(report.nativeBacktrace)
        }
        if (report.breadcrumbs.isNotEmpty()) {
            appendLine()
            appendLine("--- EVENT HISTORY ---")
            report.breadcrumbs.forEach { b ->
                appendLine("[${b.timestampMs}] ${b.component} :: ${b.event} ${b.detail}".trim())
            }
        }
        report.aiDiagnosis?.let { ai ->
            appendLine()
            appendLine("--- AI INVESTIGATION ---")
            appendLine("Exact Cause     : ${ai.exactCause}")
            appendLine("Location        : ${ai.likelyLocation}")
            appendLine("Source File     : ${ai.sourceFile}")
            appendLine("Method          : ${ai.methodName}")
            appendLine("Dependency      : ${ai.dependencyRelated}")
            appendLine("Native Compat   : ${ai.nativeCompatIssue}")
            appendLine("Initialization  : ${ai.initializationIssue}")
            appendLine("Suggested Fix   : ${ai.suggestedChanges}")
            appendLine("Tests           : ${ai.recommendedTests}")
            appendLine("Regressions     : ${ai.potentialRegressions}")
        }
    }
}
