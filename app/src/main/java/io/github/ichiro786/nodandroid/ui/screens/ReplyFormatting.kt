package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

// Excerpts are short and may end halfway through a span. Links here must jump to
// the original message, so keep their label and discard the destination.
private val inline = Regex("""(\*\*|__|~~|`|\*|(?<!\w)_)(.+?)(?:\1|$)""")
private val link = Regex("""!?\[([^]]*)]\([^)]*(?:\)|$)""")
private val prefix = Regex("""^\s*(?:#{1,6}|>|[-*+])\s+""")
internal fun quoteText(raw: String) = buildAnnotatedString {
    val text = raw.take(512).replace(prefix, "").replace(link, "$1")
    var start = 0
    for (match in inline.findAll(text)) {
        append(text.substring(start, match.range.first))
        val style = when (match.groupValues[1]) {
            "**", "__" -> SpanStyle(fontWeight = FontWeight.Bold)
            "`" -> SpanStyle(fontFamily = FontFamily.Monospace)
            "~~" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            else -> SpanStyle(fontStyle = FontStyle.Italic)
        }
        withStyle(style) { append(match.groupValues[2]) }
        start = match.range.last + 1
    }
    append(text.substring(start))
}

internal data class ReplyBlock(val body: String, val language: String? = null)

// Split only self-contained top-level fences. Keep incomplete fences in Markdown.
internal fun replyBlocks(text: String): List<ReplyBlock> {
    if ("```" !in text && "~~~" !in text) return listOf(ReplyBlock(text))
    return buildList {
        var marker = ""
        var language = ""
        var start = 0
        var fence = 0
        var code = 0
        var offset = 0
        for (line in text.splitToSequence('\n')) {
            val trimmed = line.trimStart(' ')
            val first = trimmed.firstOrNull()
            if (line.length - trimmed.length <= 3 && (first == '`' || first == '~')) {
                val run = trimmed.takeWhile { it == first }
                val info = trimmed.drop(run.length).trim()
                if (marker.isEmpty() && run.length >= 3 && (first != '`' || '`' !in info)) {
                    marker = run
                    language = info.substringBefore(' ').take(32).ifBlank { "Code" }
                    fence = offset
                    code = offset + line.length + 1
                } else if (marker.isNotEmpty() && run.startsWith(marker) && info.isEmpty()) {
                    text.substring(start, fence).trimEnd().takeIf(String::isNotBlank)?.let { add(ReplyBlock(it)) }
                    add(ReplyBlock(text.substring(code, offset).removeSuffix("\n"), language))
                    start = (offset + line.length + 1).coerceAtMost(text.length)
                    marker = ""
                }
            }
            offset += line.length + 1
        }
        text.substring(start).trimStart('\n').takeIf(String::isNotBlank)?.let { add(ReplyBlock(it)) }
    }
}

/** Only the current paragraph changes during a burst. Never split a fenced block. */
internal fun streamParts(text: String): List<String> = buildList {
    var start = 0
    var offset = 0
    var fence = ""
    for (line in text.splitToSequence('\n')) {
        val value = line.trimStart()
        if (fence.isNotEmpty()) {
            if (value.startsWith(fence) && value.dropWhile { it == fence.first() }.isBlank()) fence = ""
        } else if (value.startsWith("```") || value.startsWith("~~~")) {
            fence = value.takeWhile { it == value.first() }
        } else if (value.isEmpty() && offset < text.length) {
            text.substring(start, offset).trimEnd().takeIf(String::isNotBlank)?.let(::add)
            start = offset + 1
        }
        offset += line.length + 1
    }
    add(text.substring(start))
}
