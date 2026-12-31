package Shabaz.aura.ai.data.support

import Shabaz.aura.ai.ui.support.SupportMarkdownSanitizer
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportSystemUnitTest {

    private fun buildZipBytes(vararg entryNames: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entryNames.forEach { name ->
                zos.putNextEntry(ZipEntry(name))
                zos.write("payload".toByteArray())
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `default permissions start with text enabled and attachments disabled`() {
        val defaults = SupportPermissions()
        assertTrue(defaults.supportOnline)
        assertTrue(defaults.text)
        assertFalse(defaults.voice)
        assertFalse(defaults.files)
        assertFalse(defaults.images)
        assertFalse(defaults.zip)

        assertTrue(defaults.isUserAllowedToSend(SupportMessageType.TEXT))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.VOICE))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.IMAGE))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.PDF))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.WORD))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.SPREADSHEET))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.ZIP))
        assertFalse(defaults.isUserAllowedToSend(SupportMessageType.FILE))
    }

    @Test
    fun `toggling support availability preserves individual permission toggles`() {
        val configured = SupportPermissions(
            text = true,
            voice = true,
            files = true,
            images = false,
            zip = true,
            supportOnline = true,
        )
        val offline = configured.withToggle(SupportPermissionKey.AVAILABILITY, false)
        assertFalse(offline.supportOnline)
        assertTrue(offline.text)
        assertTrue(offline.voice)
        assertTrue(offline.files)
        assertFalse(offline.images)
        assertTrue(offline.zip)
        assertFalse(offline.isUserAllowedToSend(SupportMessageType.TEXT))
        assertFalse(offline.isUserAllowedToSend(SupportMessageType.VOICE))

        val onlineAgain = offline.withToggle(SupportPermissionKey.AVAILABILITY, true)
        assertTrue(onlineAgain.supportOnline)
        assertTrue(onlineAgain.voice)
        assertTrue(onlineAgain.files)
        assertFalse(onlineAgain.images)
        assertTrue(onlineAgain.zip)
        assertTrue(onlineAgain.isUserAllowedToSend(SupportMessageType.ZIP))
        assertFalse(onlineAgain.isUserAllowedToSend(SupportMessageType.IMAGE))
    }

    @Test
    fun `zip and office OOXML formats are strictly distinguished by magic bytes and entries`() {
        val plainZip = buildZipBytes("logs/app.log", "notes.txt")
        val zipRes = SupportAttachmentClassifier.inspectBytes("bundle.zip", "application/zip", plainZip)
        assertTrue(zipRes.isSuccess)
        assertEquals(SupportMessageType.ZIP, zipRes.getOrThrow().type)
        assertEquals("application/zip", zipRes.getOrThrow().mimeType)

        val docxBytes = buildZipBytes("[Content_Types].xml", "word/document.xml")
        val docxRes = SupportAttachmentClassifier.inspectBytes(
            "report.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            docxBytes,
        )
        assertTrue(docxRes.isSuccess)
        assertEquals(SupportMessageType.WORD, docxRes.getOrThrow().type)

        val xlsxBytes = buildZipBytes("[Content_Types].xml", "xl/workbook.xml")
        val xlsxRes = SupportAttachmentClassifier.inspectBytes(
            "metrics.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            xlsxBytes,
        )
        assertTrue(xlsxRes.isSuccess)
        assertEquals(SupportMessageType.SPREADSHEET, xlsxRes.getOrThrow().type)

        val csvRes = SupportAttachmentClassifier.inspectBytes(
            "export.csv",
            "text/csv",
            "id,name\n1,Aura\n".toByteArray(),
        )
        assertTrue(csvRes.isSuccess)
        assertEquals(SupportMessageType.SPREADSHEET, csvRes.getOrThrow().type)
    }

    @Test
    fun `pdf png and audio formats are classified accurately`() {
        val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray()
        val pdfRes = SupportAttachmentClassifier.inspectBytes("manual.pdf", "application/pdf", pdfBytes)
        assertTrue(pdfRes.isSuccess)
        assertEquals(SupportMessageType.PDF, pdfRes.getOrThrow().type)

        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)
        val pngRes = SupportAttachmentClassifier.inspectBytes("shot.png", "image/png", pngBytes, imageDimensions = 100 to 200)
        assertTrue(pngRes.isSuccess)
        assertEquals(SupportMessageType.IMAGE, pngRes.getOrThrow().type)

        val wavBytes = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray()
        val voiceRes = SupportAttachmentClassifier.inspectBytes("note.wav", "audio/wav", wavBytes, durationMs = 2400L)
        assertTrue(voiceRes.isSuccess)
        assertEquals(SupportMessageType.VOICE, voiceRes.getOrThrow().type)
    }

    @Test
    fun `spoofed extensions blocked executables and oversize files are rejected`() {
        val zipAsPng = buildZipBytes("evil.txt")
        assertTrue(SupportAttachmentClassifier.inspectBytes("fake.png", "image/png", zipAsPng).isFailure)

        val pdfAsZip = "%PDF-1.4\nbody".toByteArray()
        assertTrue(SupportAttachmentClassifier.inspectBytes("disguised.zip", "application/zip", pdfAsZip).isFailure)

        assertTrue(SupportAttachmentClassifier.inspectBytes("app.apk", "application/vnd.android.package-archive", zipAsPng).isFailure)
        assertTrue(SupportAttachmentClassifier.inspectBytes("page.html", "text/html", "<html></html>".toByteArray()).isFailure)
        assertTrue(SupportAttachmentClassifier.inspectBytes("vector.svg", "image/svg+xml", "<svg/>".toByteArray()).isFailure)

        // >10MB image rejected
        val bigPng = ByteArray(10 * 1024 * 1024 + 64)
        bigPng[0] = 0x89.toByte()
        bigPng[1] = 0x50
        bigPng[2] = 0x4E
        bigPng[3] = 0x47
        assertTrue(SupportAttachmentClassifier.inspectBytes("huge.png", "image/png", bigPng).isFailure)
    }

    @Test
    fun `markdown sanitizer removes HTML and unsafe links while preserving fenced code blocks`() {
        val input = """
            Hello **team** <script>alert(1)</script>
            Click [bad](javascript:alert(2)) or [docs](https://aura.ai/docs)
            <img src="x" onerror="alert(3)">
            ```html
            <script>notExecuted()</script>
            ```
        """.trimIndent()

        val cleaned = SupportMarkdownSanitizer.sanitize(input)
        assertTrue(cleaned.contains("**team**"))
        assertTrue(cleaned.contains("[docs](https://aura.ai/docs)"))
        assertFalse(cleaned.contains("javascript:alert"))
        assertFalse(cleaned.contains("<img"))
        assertTrue(cleaned.contains("bad"))
        // Fenced code preserves literal example code safely
        assertTrue(cleaned.contains("<script>notExecuted()</script>"))
        // Inline prose script tag was stripped
        assertFalse(cleaned.contains("alert(1)"))
    }

    @Test
    fun `mergeMessages deduplicates identical ids and lets remote confirmed status win`() {
        val remote = listOf(
            SupportMessage(
                id = "m1",
                conversationId = "u1",
                senderId = "u1",
                senderRole = "user",
                text = "First",
                createdAt = 1000L,
                deliveryStatus = SupportDeliveryStatus.READ,
            ),
            SupportMessage(
                id = "m2",
                conversationId = "u1",
                senderId = "admin",
                senderRole = "admin",
                text = "Reply",
                createdAt = 2000L,
                deliveryStatus = SupportDeliveryStatus.SENT,
            ),
        )
        val local = listOf(
            SupportMessage(
                id = "m1",
                conversationId = "u1",
                senderId = "u1",
                senderRole = "user",
                text = "First",
                createdAt = 999L,
                deliveryStatus = SupportDeliveryStatus.SENDING,
            ),
            SupportMessage(
                id = "m3",
                conversationId = "u1",
                senderId = "u1",
                senderRole = "user",
                text = "Queued",
                createdAt = 3000L,
                deliveryStatus = SupportDeliveryStatus.FAILED,
            ),
        )

        val merged = SupportCodec.mergeMessages(remote, local)
        assertEquals(3, merged.size)
        assertEquals("m1", merged[0].id)
        assertEquals(SupportDeliveryStatus.READ, merged[0].deliveryStatus)
        assertEquals("m2", merged[1].id)
        assertEquals("m3", merged[2].id)
        assertEquals(SupportDeliveryStatus.FAILED, merged[2].deliveryStatus)
    }

    @Test
    fun `legacy office permitted text formats and attachment size bounds are validated`() {
        val oleHeader = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
            0x01, 0x02,
        )
        val docRes = SupportAttachmentClassifier.inspectBytes("legacy.doc", "application/msword", oleHeader)
        assertTrue(docRes.isSuccess)
        assertEquals(SupportMessageType.WORD, docRes.getOrThrow().type)

        val xlsRes = SupportAttachmentClassifier.inspectBytes("sheet.xls", "application/vnd.ms-excel", oleHeader)
        assertTrue(xlsRes.isSuccess)
        assertEquals(SupportMessageType.SPREADSHEET, xlsRes.getOrThrow().type)

        val jsonRes = SupportAttachmentClassifier.inspectBytes(
            "diag.json",
            "application/json",
            """{"status":"ok"}""".toByteArray(),
        )
        assertTrue(jsonRes.isSuccess)
        assertEquals(SupportMessageType.FILE, jsonRes.getOrThrow().type)

        // Spoofed zip with mismatched OLE bytes must not be misclassified as ZIP
        assertTrue(SupportAttachmentClassifier.inspectBytes("fake.zip", "application/zip", oleHeader).isFailure)
    }

    @Test
    fun `markdown sanitizer blocks data file and intent URIs while preserving formatting syntax`() {
        val input = """
            # Incident Summary
            > Always check **logs** and *timestamps*
            - Step 1: `adb logcat`
            1. Open [link](intent://scan/#Intent)
            2. Or [inline](data:text/html,<script>x</script>)
            3. Or [local](file:///etc/passwd)
            4. Safe [Portal](https://support.aura.ai/status)
        """.trimIndent()

        val cleaned = SupportMarkdownSanitizer.sanitize(input)
        assertTrue(cleaned.contains("# Incident Summary"))
        assertTrue(cleaned.contains("> Always check **logs** and *timestamps*"))
        assertTrue(cleaned.contains("`adb logcat`"))
        assertTrue(cleaned.contains("[Portal](https://support.aura.ai/status)"))
        assertFalse(cleaned.contains("intent://"))
        assertFalse(cleaned.contains("data:text/html"))
        assertFalse(cleaned.contains("file:///etc/passwd"))
        assertFalse(SupportMarkdownSanitizer.isSafeExternalUrl("javascript:alert(1)"))
        assertFalse(SupportMarkdownSanitizer.isSafeExternalUrl("data:text/html,hi"))
        assertTrue(SupportMarkdownSanitizer.isSafeExternalUrl("https://aura.ai"))
    }

    @Test
    fun `codec returns secure defaults when settings snapshot is missing`() {
        val defaults = SupportCodec.parsePermissions(null)
        assertTrue(defaults.loadedFromServer)
        assertTrue(defaults.supportOnline)
        assertTrue(defaults.text)
        assertFalse(defaults.voice)
        assertFalse(defaults.files)
        assertFalse(defaults.images)
        assertFalse(defaults.zip)
    }
}
