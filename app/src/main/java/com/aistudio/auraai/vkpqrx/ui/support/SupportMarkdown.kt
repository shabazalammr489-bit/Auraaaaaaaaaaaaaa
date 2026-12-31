package Shabaz.aura.ai.ui.support

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import Shabaz.aura.ai.ui.chat.MarkdownText

/**
 * Sanitizes Support Chat Markdown before rendering so embedded HTML tags,
 * script/style blocks, event handlers, and unsafe URI schemes (javascript:,
 * data:, file:, intent:, content:) can never be interpreted or executed.
 */
object SupportMarkdownSanitizer {

    private val DANGEROUS_BLOCK_REGEX = Regex(
        """<(script|style|iframe|object|embed|svg|math|form|meta|link)\b[^>]*>[\s\S]*?</\1>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val HTML_TAG_REGEX = Regex("""</?[a-zA-Z][a-zA-Z0-9-]*(?:\s+[^<>]*)?/?>""")
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\(([^)\s]+)\)""")

    fun sanitize(raw: String): String {
        if (raw.isBlank()) return ""
        val lines = raw.replace("\r\n", "\n").split('\n')
        val out = StringBuilder(raw.length)
        var inFence = false
        var fenceTicks = 0

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                val ticks = trimmed.takeWhile { it == '`' }.length
                if (!inFence) {
                    inFence = true
                    fenceTicks = ticks
                } else if (ticks >= fenceTicks && trimmed.drop(ticks).isBlank()) {
                    inFence = false
                    fenceTicks = 0
                }
                out.append(line)
            } else if (inFence) {
                // Fenced code blocks are rendered as literal text by MarkdownText
                out.append(line)
            } else {
                out.append(sanitizeNonCodeLine(line))
            }
            if (idx < lines.lastIndex) out.append('\n')
        }
        return out.toString()
    }

    private fun sanitizeNonCodeLine(line: String): String {
        // Preserve inline code spans verbatim
        val sb = StringBuilder(line.length)
        var cursor = 0
        while (cursor < line.length) {
            val backtick = line.indexOf('`', cursor)
            if (backtick < 0) {
                sb.append(sanitizeProseSegment(line.substring(cursor)))
                break
            }
            if (backtick > cursor) {
                sb.append(sanitizeProseSegment(line.substring(cursor, backtick)))
            }
            val endTick = line.indexOf('`', backtick + 1)
            if (endTick < 0) {
                sb.append(sanitizeProseSegment(line.substring(backtick)))
                break
            }
            sb.append(line, backtick, endTick + 1)
            cursor = endTick + 1
        }
        return sb.toString()
    }

    private fun sanitizeProseSegment(segment: String): String {
        val withoutBlocks = DANGEROUS_BLOCK_REGEX.replace(segment, "")
        val withoutTags = HTML_TAG_REGEX.replace(withoutBlocks, "")
        return MARKDOWN_LINK_REGEX.replace(withoutTags) { match ->
            val label = match.groupValues[1]
            val target = match.groupValues[2].trim()
            if (isSafeExternalUrl(target)) {
                "[$label]($target)"
            } else {
                label
            }
        }
    }

    fun isSafeExternalUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    fun openSafeUrl(context: Context, rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (!isSafeExternalUrl(trimmed)) {
            Toast.makeText(context, "Blocked unsafe link.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No browser available to open link.", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
internal fun SupportMarkdownMessage(text: String) {
    val context = LocalContext.current
    val sanitized = remember(text) { SupportMarkdownSanitizer.sanitize(text) }
    MarkdownText(
        text = sanitized,
        streaming = false,
        media = false,
        onOpenUrl = { url -> SupportMarkdownSanitizer.openSafeUrl(context, url) },
    )
}
