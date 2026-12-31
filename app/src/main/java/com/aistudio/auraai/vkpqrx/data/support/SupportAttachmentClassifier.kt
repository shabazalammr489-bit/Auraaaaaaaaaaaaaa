package Shabaz.aura.ai.data.support

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Classifies and validates support attachments using file extension, MIME type,
 * file-size limits, and actual magic-byte inspection so ZIP archives, OOXML Office
 * documents (.docx/.xlsx), PDFs, images, and voice notes are never misclassified
 * or spoofed by deceptive file extensions.
 */
object SupportAttachmentClassifier {

    const val MAX_IMAGE_BYTES = 10L * 1024L * 1024L
    const val MAX_VOICE_BYTES = 10L * 1024L * 1024L
    const val MAX_DOCUMENT_BYTES = 25L * 1024L * 1024L
    const val MAX_TEXT_CHARS = 8000

    private val BLOCKED_EXTENSIONS = setOf(
        "apk", "dex", "jar", "so", "exe", "dll", "bat", "cmd", "msi",
        "sh", "bash", "zsh", "csh", "html", "htm", "xhtml", "js", "mjs",
        "vbs", "ps1", "scr", "pif", "svg", "php", "jsp", "asp",
    )

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    private val VOICE_EXTENSIONS = setOf("m4a", "aac", "mp3", "ogg", "opus", "wav", "amr", "flac", "3gp")
    private val PDF_EXTENSIONS = setOf("pdf")
    private val WORD_EXTENSIONS = setOf("doc", "docx", "rtf", "odt")
    private val SPREADSHEET_EXTENSIONS = setOf("xls", "xlsx", "xlsm", "csv", "tsv", "ods")
    private val ZIP_EXTENSIONS = setOf("zip")
    private val PERMITTED_OTHER_EXTENSIONS = setOf(
        "txt", "log", "json", "md", "markdown", "yml", "yaml", "ini", "conf", "ppt", "pptx", "7z", "tar", "gz",
    )

    data class InspectedAttachment(
        val type: SupportMessageType,
        val fileName: String,
        val extension: String,
        val mimeType: String,
        val sizeBytes: Long,
        val bytes: ByteArray,
        val width: Int = 0,
        val height: Int = 0,
        val durationMs: Long = 0L,
        val sha256: String,
    )

    fun inspectBytes(
        fileName: String,
        declaredMimeType: String?,
        bytes: ByteArray,
        durationMs: Long = 0L,
        imageDimensions: Pair<Int, Int>? = null,
    ): Result<InspectedAttachment> = runCatching {
        val cleanName = sanitizeFileName(fileName)
        require(bytes.isNotEmpty()) { "Selected file is empty." }

        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.US)
        require(ext !in BLOCKED_EXTENSIONS) {
            "File type .$ext is not permitted for security reasons."
        }

        val normalizedMime = declaredMimeType?.trim()?.lowercase(Locale.US).orEmpty()
        require(!normalizedMime.contains("html") && !normalizedMime.contains("javascript") && !normalizedMime.contains("svg")) {
            "Potentially unsafe MIME type ($normalizedMime) is not permitted."
        }

        val header = bytes.copyOfRange(0, minOf(bytes.size, 64))
        val detectedType = classifyType(
            extension = ext,
            mimeType = normalizedMime,
            header = header,
            fullBytes = bytes,
        )

        val maxAllowed = when (detectedType) {
            SupportMessageType.IMAGE -> MAX_IMAGE_BYTES
            SupportMessageType.VOICE -> MAX_VOICE_BYTES
            else -> MAX_DOCUMENT_BYTES
        }
        require(bytes.size.toLong() <= maxAllowed) {
            val mb = maxAllowed / (1024 * 1024)
            "${detectedType.label} exceeds the ${mb} MB upload limit."
        }

        val canonicalMime = canonicalMimeType(detectedType, ext, normalizedMime)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

        InspectedAttachment(
            type = detectedType,
            fileName = cleanName,
            extension = ext,
            mimeType = canonicalMime,
            sizeBytes = bytes.size.toLong(),
            bytes = bytes,
            width = imageDimensions?.first ?: 0,
            height = imageDimensions?.second ?: 0,
            durationMs = durationMs.coerceAtLeast(0L),
            sha256 = digest,
        )
    }

    fun inspectLocalFile(
        file: File,
        declaredMimeType: String? = null,
        durationMs: Long = 0L,
    ): Result<InspectedAttachment> = runCatching {
        require(file.isFile && file.canRead()) { "File could not be read." }
        val len = file.length()
        require(len > 0L) { "Recorded file is empty." }
        require(len <= MAX_DOCUMENT_BYTES) { "File exceeds the 25 MB upload limit." }
        val bytes = file.readBytes()
        val dims = decodeImageBounds(bytes)
        inspectBytes(
            fileName = file.name,
            declaredMimeType = declaredMimeType,
            bytes = bytes,
            durationMs = durationMs,
            imageDimensions = dims,
        ).getOrThrow()
    }

    fun inspectContentUri(
        context: Context,
        uri: Uri,
    ): Result<InspectedAttachment> = runCatching {
        val resolver = context.contentResolver
        var displayName = ""
        var reportedSize = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
            }
        }
        val mime = resolver.getType(uri)
        if (displayName.isBlank()) {
            val guessedExt = extensionFromMime(mime)
            displayName = if (guessedExt.isNotBlank()) "attachment.$guessedExt" else "attachment"
        }
        if (reportedSize > MAX_DOCUMENT_BYTES) {
            error("Selected file is larger than 25 MB.")
        }
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_DOCUMENT_BYTES) {
                    error("Selected file exceeds the 25 MB upload limit.")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: error("Unable to open selected file.")

        val dims = decodeImageBounds(bytes)
        inspectBytes(
            fileName = displayName,
            declaredMimeType = mime,
            bytes = bytes,
            imageDimensions = dims,
        ).getOrThrow()
    }

    /**
     * Core deterministic classifier shared by runtime and JVM tests.
     */
    internal fun classifyType(
        extension: String,
        mimeType: String,
        header: ByteArray,
        fullBytes: ByteArray = header,
    ): SupportMessageType {
        val ext = extension.lowercase(Locale.US)
        val mime = mimeType.lowercase(Locale.US)

        // 1. Magic byte detections take precedence against extension spoofing.
        if (isPdfSignature(header)) {
            require(ext.isBlank() || ext in PDF_EXTENSIONS) {
                "File content is a PDF document, which does not match .$ext."
            }
            return SupportMessageType.PDF
        }

        if (isImageSignature(header)) {
            require(ext.isBlank() || ext in IMAGE_EXTENSIONS) {
                "File content is an image, which does not match .$ext."
            }
            return SupportMessageType.IMAGE
        }

        if (isZipSignature(header)) {
            val entries = inspectZipTopEntries(fullBytes)
            val isWordOOXML = entries.any { it.startsWith("word/") } ||
                ext == "docx" ||
                mime.contains("wordprocessingml") ||
                mime.contains("opendocument.text")
            if (isWordOOXML && ext != "zip") {
                return SupportMessageType.WORD
            }
            val isExcelOOXML = entries.any { it.startsWith("xl/") } ||
                ext == "xlsx" || ext == "xlsm" ||
                mime.contains("spreadsheetml") ||
                mime.contains("opendocument.spreadsheet")
            if (isExcelOOXML && ext != "zip") {
                return SupportMessageType.SPREADSHEET
            }
            val isPowerPoint = entries.any { it.startsWith("ppt/") } || ext == "pptx" || mime.contains("presentationml")
            if (isPowerPoint && ext != "zip") {
                return SupportMessageType.FILE
            }
            if (ext == "odt") return SupportMessageType.WORD
            if (ext == "ods") return SupportMessageType.SPREADSHEET

            // Any generic PK archive or .zip file must be strictly categorized as ZIP archive!
            require(ext.isBlank() || ext in ZIP_EXTENSIONS) {
                "Compressed ZIP content cannot be disguised as .$ext."
            }
            return SupportMessageType.ZIP
        }

        if (isOle2Signature(header)) {
            return when {
                ext in SPREADSHEET_EXTENSIONS || mime.contains("ms-excel") -> SupportMessageType.SPREADSHEET
                ext in WORD_EXTENSIONS || mime.contains("msword") -> SupportMessageType.WORD
                ext in PERMITTED_OTHER_EXTENSIONS || mime.contains("powerpoint") -> SupportMessageType.FILE
                else -> error("Legacy Office binary format does not match .$ext.")
            }
        }

        if (isAudioSignature(header)) {
            require(ext.isBlank() || ext in VOICE_EXTENSIONS || mime.startsWith("audio/")) {
                "Audio file content does not match .$ext."
            }
            return SupportMessageType.VOICE
        }

        // Reject spoofed binary extensions when header lacks matching signature
        require(ext !in ZIP_EXTENSIONS) { "Invalid ZIP archive header." }
        require(ext !in PDF_EXTENSIONS) { "Invalid PDF file header." }
        require(ext !in IMAGE_EXTENSIONS) { "Unsupported or corrupted image file header." }

        return when {
            ext in WORD_EXTENSIONS || mime == "application/rtf" -> SupportMessageType.WORD
            ext in SPREADSHEET_EXTENSIONS || mime == "text/csv" || mime == "text/tab-separated-values" -> SupportMessageType.SPREADSHEET
            ext in VOICE_EXTENSIONS || mime.startsWith("audio/") -> SupportMessageType.VOICE
            ext in PERMITTED_OTHER_EXTENSIONS || mime.startsWith("text/plain") -> SupportMessageType.FILE
            else -> error("Unsupported file format (${ext.ifBlank { mime.ifBlank { "unknown" } }}).")
        }
    }

    internal fun isPdfSignature(header: ByteArray): Boolean =
        header.size >= 5 &&
            header[0] == 0x25.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x44.toByte() &&
            header[3] == 0x46.toByte() &&
            header[4] == 0x2D.toByte()

    internal fun isZipSignature(header: ByteArray): Boolean {
        if (header.size < 4) return false
        val p = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
        if (!p) return false
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        return (b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06) || (b2 == 0x07 && b3 == 0x08)
    }

    internal fun isOle2Signature(header: ByteArray): Boolean =
        header.size >= 8 &&
            header[0] == 0xD0.toByte() &&
            header[1] == 0xCF.toByte() &&
            header[2] == 0x11.toByte() &&
            header[3] == 0xE0.toByte() &&
            header[4] == 0xA1.toByte() &&
            header[5] == 0xB1.toByte() &&
            header[6] == 0x1A.toByte() &&
            header[7] == 0xE1.toByte()

    internal fun isImageSignature(header: ByteArray): Boolean {
        // PNG
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
        ) return true
        // JPEG
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
        ) return true
        // GIF
        if (header.size >= 6 &&
            header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == '8'.code.toByte()
        ) return true
        // WEBP: RIFF....WEBP
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        ) return true
        // BMP
        if (header.size >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) return true
        // HEIC/HEIF ISO BMFF
        if (header.size >= 12 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
        ) {
            val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
            if (brand in setOf("heic", "heix", "hevc", "mif1", "msf1", "avif")) return true
        }
        return false
    }

    internal fun isAudioSignature(header: ByteArray): Boolean {
        // WAV: RIFF....WAVE
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
            header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
        ) return true
        // OGG
        if (header.size >= 4 &&
            header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
            header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
        ) return true
        // FLAC
        if (header.size >= 4 &&
            header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
            header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
        ) return true
        // MP3 ID3 or frame sync
        if (header.size >= 3 &&
            header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
        ) return true
        if (header.size >= 2 &&
            header[0] == 0xFF.toByte() && ((header[1].toInt() and 0xE0) == 0xE0)
        ) return true
        // AMR
        if (header.size >= 5 &&
            header[0] == '#'.code.toByte() && header[1] == '!'.code.toByte() &&
            header[2] == 'A'.code.toByte() && header[3] == 'M'.code.toByte() && header[4] == 'R'.code.toByte()
        ) return true
        // M4A / MP4 ISO BMFF audio
        if (header.size >= 12 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
        ) {
            val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
            if (brand in setOf("m4a ", "mp42", "isom", "3gp4", "3gp5")) return true
        }
        return false
    }

    private fun inspectZipTopEntries(bytes: ByteArray): List<String> {
        if (bytes.size <= 32) return emptyList()
        val entries = mutableListOf<String>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var count = 0
                while (count < 24) {
                    val entry = zis.nextEntry ?: break
                    entries += entry.name.lowercase(Locale.US)
                    zis.closeEntry()
                    count++
                }
            }
        }
        return entries
    }

    private fun decodeImageBounds(bytes: ByteArray): Pair<Int, Int>? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }.getOrNull()

    fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F\\x7F<>:\"|?*]"), "_")
            .trim()
            .take(120)
        return base.ifBlank { "file_${System.currentTimeMillis()}" }
    }

    private fun canonicalMimeType(type: SupportMessageType, ext: String, declared: String): String = when (type) {
        SupportMessageType.PDF -> "application/pdf"
        SupportMessageType.ZIP -> "application/zip"
        SupportMessageType.WORD -> when (ext) {
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "rtf" -> "application/rtf"
            else -> declared.ifBlank { "application/vnd.openxmlformats-officedocument.wordprocessingml.document" }
        }
        SupportMessageType.SPREADSHEET -> when (ext) {
            "xlsx", "xlsm" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xls" -> "application/vnd.ms-excel"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            else -> declared.ifBlank { "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }
        }
        SupportMessageType.IMAGE -> when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> declared.ifBlank { "image/jpeg" }
        }
        SupportMessageType.VOICE -> when (ext) {
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> declared.ifBlank { "audio/mp4" }
        }
        SupportMessageType.FILE -> declared.ifBlank { "application/octet-stream" }
        SupportMessageType.TEXT -> "text/plain"
    }

    private fun extensionFromMime(mime: String?): String = when (mime?.lowercase(Locale.US)) {
        "application/pdf" -> "pdf"
        "application/zip", "application/x-zip-compressed" -> "zip"
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "audio/mp4", "audio/m4a" -> "m4a"
        "audio/mpeg" -> "mp3"
        "audio/ogg" -> "ogg"
        "audio/wav" -> "wav"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/vnd.ms-excel" -> "xls"
        "text/csv" -> "csv"
        "text/plain" -> "txt"
        else -> ""
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
