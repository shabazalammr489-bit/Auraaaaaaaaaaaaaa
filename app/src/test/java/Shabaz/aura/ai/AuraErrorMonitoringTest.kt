package Shabaz.aura.ai

import Shabaz.aura.ai.data.diagnostics.AuraErrorSanitizer
import Shabaz.aura.ai.data.diagnostics.BugStatus
import Shabaz.aura.ai.data.diagnostics.DeliveryStatus
import Shabaz.aura.ai.data.diagnostics.DiagnosticReport
import Shabaz.aura.ai.data.diagnostics.ErrorSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraErrorMonitoringTest {

    @Test
    fun sanitizerRedactsSecretsButPreservesNativeTechnicalDetails() {
        val raw = """
            java.lang.UnsatisfiedLinkError: dlopen failed: library "libharness_local.so" not found
            at Shabaz.aura.ai.local.LocalNative.ensureLoaded(LocalNative.kt:28)
            Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjMifQ.signatureXYZ
            api_key=sk-1234567890abcdefghijklmnop
            refresh_token="super-secret-refresh-token"
            https://example.com/api?token=abc987654321&mode=fast
            password: mySecretPassword123
        """.trimIndent()

        val clean = AuraErrorSanitizer.redact(raw)

        // Secrets MUST be redacted
        assertFalse(clean.contains("eyJhbGciOiJIUzI1Ni"))
        assertFalse(clean.contains("sk-1234567890"))
        assertFalse(clean.contains("super-secret-refresh-token"))
        assertFalse(clean.contains("abc987654321"))
        assertFalse(clean.contains("mySecretPassword123"))
        assertTrue(clean.contains("[REDACTED]"))

        // Harmless developer diagnostics MUST be preserved
        assertTrue(clean.contains("java.lang.UnsatisfiedLinkError"))
        assertTrue(clean.contains("libharness_local.so"))
        assertTrue(clean.contains("Shabaz.aura.ai.local.LocalNative"))
        assertTrue(clean.contains("LocalNative.kt:28"))
    }

    @Test
    fun sanitizerExtractsMissingSharedLibraryName() {
        val msg = """dlopen failed: library "libharness_local.so" not found"""
        assertEquals("libharness_local.so", AuraErrorSanitizer.extractMissingLibrary(msg, ""))
        assertEquals(
            "libggml-cpu.so",
            AuraErrorSanitizer.extractMissingLibrary("""couldn't find "libggml-cpu.so"""", ""),
        )
        assertEquals("", AuraErrorSanitizer.extractMissingLibrary("IndexOutOfBoundsException", ""))
    }

    @Test
    fun causeChainCapturesNestedExceptions() {
        val root = UnsatisfiedLinkError("""dlopen failed: library "libharness_local.so" not found""")
        val outer = IllegalStateException("On-device engine failed to start", root)
        val chain = AuraErrorSanitizer.buildCauseChain(outer)
        assertTrue(chain.contains("java.lang.IllegalStateException"))
        assertTrue(chain.contains("java.lang.UnsatisfiedLinkError"))
        assertTrue(chain.contains("libharness_local.so"))
    }

    @Test
    fun reportIdAndSignatureAreValidAndDeterministic() {
        val id1 = AuraErrorSanitizer.generateReportId()
        val id2 = AuraErrorSanitizer.generateReportId()
        assertTrue(id1.matches(Regex("AURA-[0-9A-F]{6}")))
        assertNotEquals(id1, id2)

        val sigA = AuraErrorSanitizer.computeSignature(
            "java.lang.UnsatisfiedLinkError",
            "LocalNative.kt",
            "ensureLoaded",
            "libharness_local.so",
        )
        val sigB = AuraErrorSanitizer.computeSignature(
            "java.lang.UnsatisfiedLinkError",
            "LocalNative.kt",
            "ensureLoaded",
            "libharness_local.so",
        )
        val sigC = AuraErrorSanitizer.computeSignature(
            "java.lang.NullPointerException",
            "ChatScreen.kt",
            "render",
            "",
        )
        assertEquals(sigA, sigB)
        assertNotEquals(sigA, sigC)
    }

    @Test
    fun downloadableReportIncludesOriginalDiagnosticsWithoutSecrets() {
        val report = DiagnosticReport(
            reportId = "AURA-8F29C1",
            signature = "grp_test123",
            errorTitle = "Missing native library: libharness_local.so",
            severity = ErrorSeverity.HIGH.key,
            exceptionClass = "java.lang.UnsatisfiedLinkError",
            originalMessage = """dlopen failed: library "libharness_local.so" not found""",
            originalStackTrace = "java.lang.UnsatisfiedLinkError: dlopen failed",
            missingLibrary = "libharness_local.so",
            userEmail = "tester@gmail.com",
            userName = "Test User",
            status = BugStatus.NEW.key,
            deliveryStatus = DeliveryStatus.SUBMITTED.key,
        )
        val dump = AuraErrorSanitizer.buildDownloadableReport(report)
        assertTrue(dump.contains("AURA-8F29C1"))
        assertTrue(dump.contains("java.lang.UnsatisfiedLinkError"))
        assertTrue(dump.contains("libharness_local.so"))
        assertTrue(dump.contains("tester@gmail.com"))
    }
}
