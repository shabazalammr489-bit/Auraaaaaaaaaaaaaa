package Shabaz.aura.ai.data.diagnostics

import Shabaz.aura.ai.AppContainer
import Shabaz.aura.ai.core.ChatMessage
import Shabaz.aura.ai.core.Role
import Shabaz.aura.ai.llm.HarnessProvider
import Shabaz.aura.ai.llm.RequestOptions
import Shabaz.aura.ai.llm.StreamEvent
import kotlinx.coroutines.flow.collect

/**
 * Runs real AI-assisted technical investigation for a sanitized diagnostic
 * report using Aura's configured AI provider (Aura Flash).
 * Never auto-modifies code and never fabricates mock responses.
 */
object AuraDiagnosticAnalyzer {

    suspend fun analyze(
        container: AppContainer,
        report: DiagnosticReport,
        adminEmail: String,
    ): Result<AiInvestigationResult> = runCatching {
        val sanitizedDump = AuraErrorSanitizer.redact(AuraErrorSanitizer.buildDownloadableReport(report))
        val systemPrompt = """
            You are a senior Android/Kotlin/NDK debugging engineer analyzing a real crash report inside Aura Command.
            Respond concisely using EXACTLY these section headers (one per line, starting with the exact label followed by a colon):
            EXACT_CAUSE:
            LIKELY_LOCATION:
            SOURCE_FILE:
            METHOD_NAME:
            DEPENDENCY_RELATED:
            NATIVE_COMPAT_ISSUE:
            INITIALIZATION_ISSUE:
            SUGGESTED_CHANGES:
            RECOMMENDED_TESTS:
            POTENTIAL_REGRESSIONS:
            Be concrete, cite the exact class, library, file, or line from the report, and do not claim you modified production code.
        """.trimIndent()

        val provider = HarnessProvider.create()
        val buffer = StringBuilder()
        var failureMessage: String? = null
        provider.streamChat(
            config = HarnessProvider.config,
            apiKey = HarnessProvider.KEYLESS,
            systemPrompt = systemPrompt,
            messages = listOf(
                ChatMessage(
                    role = Role.USER,
                    text = "Analyze this sanitized Aura AI diagnostic report:\n\n$sanitizedDump",
                ),
            ),
            tools = emptyList(),
            options = RequestOptions(maxOutputTokens = 1200),
        ).collect { event ->
            when (event) {
                is StreamEvent.TextDelta -> buffer.append(event.text)
                is StreamEvent.Failure -> failureMessage = event.message
                is StreamEvent.Batch -> event.events.forEach { nested ->
                    if (nested is StreamEvent.TextDelta) buffer.append(nested.text)
                    if (nested is StreamEvent.Failure) failureMessage = nested.message
                }
                else -> Unit
            }
        }
        val raw = buffer.toString().trim()
        if (raw.isBlank()) {
            throw IllegalStateException(failureMessage ?: "AI analysis returned an empty response. Please try again.")
        }

        fun section(key: String, nextKeys: List<String>): String {
            val startIdx = raw.indexOf("$key:")
            if (startIdx < 0) return ""
            val bodyStart = startIdx + key.length + 1
            val endIdx = nextKeys.mapNotNull { next ->
                val idx = raw.indexOf("$next:", startIndex = bodyStart)
                if (idx >= 0) idx else null
            }.minOrNull() ?: raw.length
            return raw.substring(bodyStart, endIdx).trim()
        }

        val keys = listOf(
            "EXACT_CAUSE",
            "LIKELY_LOCATION",
            "SOURCE_FILE",
            "METHOD_NAME",
            "DEPENDENCY_RELATED",
            "NATIVE_COMPAT_ISSUE",
            "INITIALIZATION_ISSUE",
            "SUGGESTED_CHANGES",
            "RECOMMENDED_TESTS",
            "POTENTIAL_REGRESSIONS",
        )
        fun get(key: String): String = section(key, keys.filterNot { it == key })

        AiInvestigationResult(
            exactCause = get("EXACT_CAUSE").ifBlank { raw.take(300) },
            likelyLocation = get("LIKELY_LOCATION"),
            sourceFile = get("SOURCE_FILE").ifBlank { report.sourceFile },
            methodName = get("METHOD_NAME").ifBlank { report.methodName },
            dependencyRelated = get("DEPENDENCY_RELATED"),
            nativeCompatIssue = get("NATIVE_COMPAT_ISSUE"),
            initializationIssue = get("INITIALIZATION_ISSUE"),
            suggestedChanges = get("SUGGESTED_CHANGES"),
            recommendedTests = get("RECOMMENDED_TESTS"),
            potentialRegressions = get("POTENTIAL_REGRESSIONS"),
            rawSummary = raw,
            analyzedAtMs = System.currentTimeMillis(),
            analyzedBy = adminEmail,
        )
    }
}
