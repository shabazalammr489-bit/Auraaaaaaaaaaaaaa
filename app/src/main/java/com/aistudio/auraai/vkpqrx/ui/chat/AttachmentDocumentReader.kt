package Shabaz.aura.ai.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import Shabaz.aura.ai.R
import Shabaz.aura.ai.core.ImageRef
import Shabaz.aura.ai.data.ImageStore
import Shabaz.aura.ai.data.ImageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class AttachmentDocumentTooLargeException(message: String) : IOException(message)

/** Bounded, content-cached text extraction for documents attached to a conversation. */
class AttachmentDocumentReader(
    private val cacheDir: File,
    private val context: Context? = null,
    private val imageText: ImageText? = null,
    private val imageStore: ImageStore? = null,
) {
    data class Result(
        val text: String,
        val pageCount: Int? = null,
        val visualPages: List<ImageRef> = emptyList(),
        val truncated: Boolean = false,
    )

    suspend fun read(
        name: String,
        mime: String?,
        input: InputStream,
        onProgress: (String) -> Unit = {},
    ): Result? {
        val bytes = input.use { it.readBounded(MAX_INPUT_BYTES) }
        val key = sha256(bytes)
        val cached = File(cacheDir, "$key.txt")
        if (cached.isFile) {
            val text = cached.readText(Charsets.UTF_8)
            if (text.isNotBlank()) {
                val metadata = File(cacheDir, "$key.meta").takeIf(File::isFile)?.readLines().orEmpty()
                val names = metadata.drop(2).filter(String::isNotBlank)
                val pages = names.mapIndexedNotNull { index, name ->
                    imageStore?.savedImageFile(name)?.let {
                        ImageRef(name, "image/png", caption = "PDF page ${index + 1}", origin = "pdf_page")
                    }
                }
                if (names.isEmpty() || pages.size == names.size) {
                    return Result(
                        text,
                        metadata.firstOrNull()?.toIntOrNull()?.takeIf { it > 0 },
                        pages,
                        metadata.getOrNull(1) == "1" || text.length >= FileAttachments.INLINE_CHAR_LIMIT,
                    )
                }
            }
        }

        val ext = name.substringAfterLast('.', "").lowercase()
        val result = when {
            FileAttachments.isPdf(name, mime) -> readPdf(bytes, onProgress)
            ext == "docx" -> officeText(bytes, "word/document.xml") { extractWordDocument(it) }
            ext == "xlsx" -> officeText(bytes, "xl/") { extractWorkbook(it) }
            ext == "pptx" -> officeText(bytes, "ppt/slides/") { extractSlides(it) }
            FileAttachments.isTextLike(name, mime) -> {
                if (bytes.size > MAX_CACHED_TEXT_CHARS * 4) {
                    throw AttachmentDocumentTooLargeException("Document text exceeds the safe processing limit.")
                }
                val text = String(bytes, Charsets.UTF_8)
                if (text.contains('\u0000')) null else Result(text)
            }
            else -> null
        } ?: return null

        val text = result.text.trim()
        if (text.isBlank()) return null
        if (text.length > MAX_CACHED_TEXT_CHARS) {
            throw AttachmentDocumentTooLargeException("Document text exceeds the safe processing limit.")
        }
        File(cacheDir, "$key.txt").apply {
            parentFile?.mkdirs()
            writeText(text, Charsets.UTF_8)
        }
        File(cacheDir, "$key.meta").writeText(
            (result.pageCount ?: -1).toString() + "\n" +
                (if (result.truncated || text.length >= FileAttachments.INLINE_CHAR_LIMIT) "1" else "0") + "\n" +
                result.visualPages.joinToString("\n") { it.name },
            Charsets.UTF_8,
        )
        return result.copy(text = text, truncated = result.truncated || text.length >= FileAttachments.INLINE_CHAR_LIMIT)
    }

    private suspend fun readPdf(bytes: ByteArray, onProgress: (String) -> Unit): Result? {
        PdfTextExtractor.extract(bytes)?.let {
            return Result(it.text, it.pageCount, truncated = it.text.length >= FileAttachments.INLINE_CHAR_LIMIT)
        }
        val app = context ?: return null
        val ocr = imageText ?: return null
        onProgress(app.getString(R.string.chat_attachment_scanned_pdf_ocr))
        return ocrPdf(app, bytes, ocr)
    }

    private suspend fun ocrPdf(app: Context, bytes: ByteArray, ocr: ImageText): Result? = withContext(Dispatchers.IO) {
        val file = File.createTempFile("aura_pdf_ocr_", ".pdf", app.cacheDir)
        val visualPages = mutableListOf<ImageRef>()
        var completed = false
        try {
            file.writeBytes(bytes)
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            descriptor.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val pageCount = renderer.pageCount
                    val output = StringBuilder()
                    val limit = minOf(pageCount, MAX_OCR_PAGES)
                    for (index in 0 until limit) {
                        currentCoroutineContext().ensureActive()
                        val page = renderer.openPage(index)
                        val bitmap = try {
                            val scale = minOf(1f, MAX_RENDER_EDGE.toFloat() / maxOf(page.width, page.height))
                            val width = (page.width * scale).toInt().coerceAtLeast(1)
                            val height = (page.height * scale).toInt().coerceAtLeast(1)
                            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        } finally {
                            page.close()
                        }
                        if (index < MAX_PDF_VISION_PAGES) {
                            imageStore?.saveCloseUp(bitmap, "pdf-page")?.let { ref ->
                                visualPages += ref.copy(
                                    caption = "PDF page ${index + 1}",
                                    origin = "pdf_page",
                                )
                            }
                        }
                        val pageText = try { ocr.read(bitmap).orEmpty() } finally { bitmap.recycle() }
                        if (pageText.isNotBlank()) {
                            if (output.isNotEmpty()) output.append("\n\n")
                            output.append("--- Page ${index + 1} ---\n").append(pageText)
                        }
                        if (output.length >= FileAttachments.INLINE_CHAR_LIMIT) break
                    }
                    val text = output.toString().takeIf(String::isNotBlank)
                        ?: visualPages.takeIf { it.isNotEmpty() }?.let {
                            "Scanned PDF pages are attached as images for visual analysis; on-device OCR found no readable text."
                        }
                    text?.let {
                        completed = true
                        Result(
                            it.take(FileAttachments.INLINE_CHAR_LIMIT),
                            pageCount,
                            visualPages,
                            truncated = output.length >= FileAttachments.INLINE_CHAR_LIMIT,
                        )
                    }
                }
            }
        } finally {
            file.delete()
            if (!completed) visualPages.forEach { imageStore?.delete(it.name) }
        }
    }

    private fun <T> officeText(
        bytes: ByteArray,
        requiredEntry: String,
        extract: (Map<String, ByteArray>) -> T?,
    ): T? {
        val entries = readOfficeEntries(bytes)
        if (requiredEntry.endsWith("/") && entries.keys.none { it.startsWith(requiredEntry) }) return null
        if (!requiredEntry.endsWith("/") && requiredEntry !in entries) return null
        return extract(entries)
    }

    private fun readOfficeEntries(bytes: ByteArray): Map<String, ByteArray> {
        val wanted = mutableMapOf<String, ByteArray>()
        var expanded = 0L
        var count = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                if (count > MAX_ZIP_ENTRIES) throw AttachmentDocumentTooLargeException("Office document contains too many entries.")
                if (!entry.isDirectory) {
                    if (isOfficeXml(entry.name)) {
                        val content = zip.readZipEntryBounded(MAX_XML_ENTRY_BYTES)
                        expanded += content.size
                        wanted[entry.name] = content
                    } else {
                        expanded += zip.drainZipEntryBounded(MAX_ZIP_EXPANSION_BYTES - expanded)
                    }
                    if (expanded > MAX_ZIP_EXPANSION_BYTES) {
                        throw AttachmentDocumentTooLargeException("Office document expands beyond the safe processing limit.")
                    }
                }
                zip.closeEntry()
            }
        }
        return wanted
    }

    private fun isOfficeXml(name: String): Boolean =
        name == "word/document.xml" ||
            name == "xl/sharedStrings.xml" ||
            name == "xl/workbook.xml" ||
            name.startsWith("xl/worksheets/") && name.endsWith(".xml") ||
            name.startsWith("ppt/slides/") && name.endsWith(".xml")

    private fun extractWordDocument(entries: Map<String, ByteArray>): Result? {
        val document = parseXml(entries["word/document.xml"] ?: return null)
        val body = document.documentElement.elements("body").firstOrNull() ?: document.documentElement
        val lines = mutableListOf<String>()
        fun walk(node: Node) {
            for (child in node.childNodes.asSequence()) {
                when (localName(child)) {
                    "p" -> child.textContent.trim().takeIf(String::isNotEmpty)?.let(lines::add)
                    "tr" -> {
                        val cells = child.childNodes.asSequence()
                            .filter { localName(it) == "tc" }
                            .map { cell ->
                                cell.elements("p").mapNotNull { it.textContent.trim().takeIf(String::isNotEmpty) }
                                    .joinToString(" ")
                            }.toList()
                        if (cells.any(String::isNotEmpty)) lines.add(cells.joinToString("\t"))
                    }
                    else -> walk(child)
                }
            }
        }
        walk(body)
        return lines.joinToString("\n").takeIf(String::isNotBlank)?.let(::Result)
    }

    private fun extractWorkbook(entries: Map<String, ByteArray>): Result? {
        val strings = entries["xl/sharedStrings.xml"]?.let(::parseXml)?.let { document ->
            document.documentElement.elements("si").map { item ->
                item.elements("t").joinToString("") { it.textContent }
            }
        }.orEmpty()
        val sheets = entries.filterKeys { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .toSortedMap(compareBy(::naturalSheetOrder)).entries.toList()
        val output = StringBuilder()
        sheets.forEachIndexed { index, entry ->
            val xml = entry.value
            val document = parseXml(xml)
            val rows = document.documentElement.elements("row")
            if (rows.isEmpty()) return@forEachIndexed
            if (output.isNotEmpty()) output.append("\n\n")
            output.append("Sheet ${index + 1}\n")
            for (row in rows) {
                val cells = row.childNodes.asSequence().filter { localName(it) == "c" }.toList()
                val values = sortedMapOf<Int, String>()
                cells.forEach { cell ->
                    val element = cell as? Element ?: return@forEach
                    val column = columnIndex(element.getAttribute("r"))
                    val type = element.getAttribute("t")
                    val value = when (type) {
                        "inlineStr" -> element.elements("t").joinToString("") { it.textContent }
                        else -> element.elements("v").firstOrNull()?.textContent.orEmpty().let { raw ->
                            if (type == "s") strings.getOrNull(raw.toIntOrNull() ?: -1).orEmpty() else raw
                        }
                    }
                    if (column >= 0) values[column] = value
                }
                if (values.isNotEmpty()) {
                    val last = values.lastKey().coerceAtMost(MAX_COLUMNS - 1)
                    output.append((0..last).joinToString("\t") { values[it].orEmpty() }).append('\n')
                }
                if (output.length > MAX_CACHED_TEXT_CHARS) {
                    throw AttachmentDocumentTooLargeException("Spreadsheet text exceeds the safe processing limit.")
                }
            }
        }
        return output.toString().trim().takeIf(String::isNotBlank)?.let(::Result)
    }

    private fun extractSlides(entries: Map<String, ByteArray>): Result? {
        val slides = entries.filterKeys { it.startsWith("ppt/slides/") && it.endsWith(".xml") }
            .toSortedMap(compareBy(::naturalSlideOrder)).entries.toList()
        val output = slides.mapIndexedNotNull { index, entry ->
            val xml = entry.value
            val document = parseXml(xml)
            val paragraphs = document.documentElement.elements("p")
            val text = paragraphs.mapNotNull { paragraph ->
                paragraphText(paragraph).takeIf(String::isNotBlank)
            }.joinToString("\n")
            text.takeIf(String::isNotBlank)?.let { "Slide ${index + 1}\n$it" }
        }.joinToString("\n\n")
        return output.takeIf(String::isNotBlank)?.let(::Result)
    }

    private fun paragraphText(node: Node): String = buildString {
        fun visit(current: Node) {
            if (localName(current) == "t") append(current.textContent)
            else for (child in current.childNodes.asSequence()) visit(child)
        }
        visit(node)
    }.trim()

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true)
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun Node.elements(name: String): List<Element> =
        (this as? Element)?.getElementsByTagNameNS("*", name)?.let { nodes ->
            (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
        }.orEmpty()

    private fun localName(node: Node): String =
        (node.localName ?: node.nodeName.substringAfter(':')).lowercase()

    private fun columnIndex(reference: String): Int {
        var value = 0
        for (char in reference.takeWhile(Char::isLetter)) {
            value = value * 26 + (char.uppercaseChar() - 'A' + 1)
            if (value > MAX_COLUMNS) return MAX_COLUMNS - 1
        }
        return value - 1
    }

    private fun naturalSheetOrder(name: String): Int =
        Regex("sheet(\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private fun naturalSlideOrder(name: String): Int =
        Regex("slide(\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private suspend fun InputStream.readBounded(limit: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw AttachmentDocumentTooLargeException("Attachment exceeds the safe processing limit.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun InputStream.readZipEntryBounded(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw AttachmentDocumentTooLargeException("Office document entry exceeds the safe processing limit.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun InputStream.drainZipEntryBounded(limit: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw AttachmentDocumentTooLargeException("Office document expands beyond the safe processing limit.")
        }
        return total
    }

    private fun org.w3c.dom.NodeList.asSequence(): Sequence<Node> =
        (0 until length).asSequence().map { item(it) }

    companion object {
        private const val MAX_INPUT_BYTES = 64L * 1024 * 1024
        private const val MAX_ZIP_ENTRIES = 4_096
        private const val MAX_XML_ENTRY_BYTES = 8 * 1024 * 1024
        private const val MAX_ZIP_EXPANSION_BYTES = 64L * 1024 * 1024
        private const val MAX_OCR_PAGES = 8
        private const val MAX_PDF_VISION_PAGES = 2
        private const val MAX_CACHED_TEXT_CHARS = 1_000_000
        private const val MAX_RENDER_EDGE = 1_600
        private const val MAX_COLUMNS = 256
    }
}
