package io.github.ichiro786.nodandroid.ui.screens

import android.util.LruCache
import androidx.compose.ui.MotionDurationScale
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.DefaultMarkdownAnimation
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.delay
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

private val definition = Regex("""(?m)^ {0,3}\[[^\]]+]:\s""")
private val indented = Regex("""^(\s{2,}|\t)""")

/**
 * Splits a reply into top-level blocks at blank lines, so a streaming reply re-parses only its last block. A fence is
 * never split, and neither is a paragraph indented under a list. Text with link definitions stays whole: they may be
 * used anywhere.
 */
internal fun markdownBlocks(text: String): List<String> {
    if ("\n\n" !in text || definition.containsMatchIn(text)) return listOf(text)
    val blocks = mutableListOf<StringBuilder>()
    var fence = ""
    var gap = true
    for (line in text.lineSequence()) {
        val trimmed = line.trimStart()
        val marker = trimmed.takeWhile { it == '`' || it == '~' }
        if (line.isBlank() && fence.isEmpty()) {
            gap = true
            continue
        }
        if (gap && (blocks.isEmpty() || !indented.containsMatchIn(line))) blocks += StringBuilder(line)
        else blocks.last().append(if (gap) "\n\n" else "\n").append(line)
        gap = false
        if (marker.length >= 3) {
            if (fence.isEmpty()) fence = marker
            else if (marker.startsWith(fence) && trimmed.length == marker.length) fence = ""
        }
    }
    return blocks.map { it.toString() }.ifEmpty { listOf(text) }
}

/**
 * How much of a streaming reply to show next: at least a few characters, and a share of what is waiting, so bursts from
 * the network read as an even flow and never fall behind. Surrogate pairs are kept together.
 */
internal fun revealNext(shown: Int, target: String): Int {
    val left = target.length - shown
    if (left <= 0) return target.length
    val next = shown + maxOf(3, left / 8).coerceAtMost(left)
    return if (next < target.length && target[next - 1].isHighSurrogate()) next + 1 else next
}

private const val RevealMs = 32L

/** [target] arriving at an even pace. With animations off it shows as it lands. */
@Composable
internal fun flowingText(target: String): String {
    val still = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    var shown by remember { mutableIntStateOf(target.length) }
    val latest by rememberUpdatedState(target)
    if (!still) LaunchedEffect(Unit) {
        while (true) {
            snapshotFlow { latest.length }.collect { length ->
                while (shown < length) {
                    shown = revealNext(shown, latest)
                    delay(RevealMs)
                }
            }
        }
    }
    return if (still) target else target.take(shown)
}

private val parser = MarkdownParser(GFMFlavourDescriptor())
private val parsed = LruCache<String, State.Success>(256)

private fun parse(text: String, keep: Boolean): State.Success = parsed[text] ?: State.Success(
    parser.buildMarkdownTreeFromString(text), text, false, ReferenceLinkHandlerImpl(),
).also { if (keep) parsed.put(text, it) }

// The renderer animates every paragraph's size by default, which fights the list and makes streaming rubber-band.
private val stillText = DefaultMarkdownAnimation { this }


/** A link found in chat text, with the label a person saw (or the host, for a bare address). */
internal data class ChatLink(val label: String, val url: String)

private val fencedCodeBlock = Regex("(?s)(```|~~~).*?\\1")
private val inlineCodeSpan = Regex("`[^`\n]*`")
private val inlineLink = Regex("""(?<!!)\[([^\]\n]{1,160})]\(\s*(<[^>\s]+>|[^\s()]+(?:\([^\s()]*\))?[^\s()]*)(?:\s+["'][^"']*["'])?\s*\)""")
private val referenceDefinition = Regex("""(?m)^ {0,3}\[([^\]\n]{1,80})]:\s*(<[^>\s]+>|\S+)""")
private val referenceLink = Regex("""(?<!!)\[([^\]\n]{1,160})]\[([^\]\n]{0,80})]""")
private val autolink = Regex("""<((?:https?|mailto|tel):[^>\s]+)>""", RegexOption.IGNORE_CASE)
private val imageMarkdown = Regex("""!\[[^\]\n]*]\([^)\n]*\)""")
private val bareLink = Regex("""(?<![\w/@.-])((?:https?://|www\.)[^\s<>"'\[\]]+)""", RegexOption.IGNORE_CASE)

/** Only destinations a chat link may open: web, mail, phone, or a path on Nod's own host. */
internal fun openableChatUrl(raw: String): String? {
    var url = raw.trim().trim('<', '>').trimEnd('.', ',', ';', ':', '!', '?')
    // A bare address in prose often carries the sentence's closing bracket; a balanced one is part of it.
    while (url.endsWith(")") && url.count { it == ')' } > url.count { it == '(' }) url = url.dropLast(1)
    if (url.isEmpty() || url.any { it.isWhitespace() || it.code < 0x20 }) return null
    if (url.startsWith("//")) return "https:$url"
    if (url.startsWith("www.", ignoreCase = true)) return "https://$url"
    if (url.startsWith("/")) return url
    // A host-relative path without its leading slash, as the host sometimes writes it.
    if (':' !in url && ('/' in url || '?' in url) && url.first().isLetterOrDigit()) return "/$url"
    val scheme = url.substringBefore(':', "").lowercase()
    if (scheme !in setOf("http", "https", "mailto", "tel")) return null
    if (scheme in setOf("http", "https")) {
        val parsed = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        if (parsed.host.isNullOrBlank() || parsed.rawUserInfo != null) return null
    }
    return url
}

/**
 * Every openable link in [text]: inline and reference Markdown links, autolinks, and bare addresses.
 * Code is not prose, so links inside fences or inline code are left alone. One entry per destination.
 */
internal fun chatLinks(text: String): List<ChatLink> {
    val prose = imageMarkdown.replace(inlineCodeSpan.replace(fencedCodeBlock.replace(text, " "), " "), " ")
    val found = linkedMapOf<String, ChatLink>()
    fun add(label: String, raw: String) {
        val url = openableChatUrl(raw) ?: return
        val clean = label.trim().replace(Regex("""[*_`~]"""), "").ifBlank {
            runCatching { java.net.URI(url).host }.getOrNull() ?: url
        }
        found.putIfAbsent(url, ChatLink(clean.take(80), url))
    }
    inlineLink.findAll(prose).forEach { add(it.groupValues[1], it.groupValues[2]) }
    val definitions = referenceDefinition.findAll(prose)
        .associate { it.groupValues[1].trim().lowercase() to it.groupValues[2] }
    if (definitions.isNotEmpty()) referenceLink.findAll(prose).forEach { match ->
        val key = match.groupValues[2].ifBlank { match.groupValues[1] }.trim().lowercase()
        definitions[key]?.let { add(match.groupValues[1], it) }
    }
    autolink.findAll(prose).forEach { add(it.groupValues[1], it.groupValues[1]) }
    bareLink.findAll(prose).forEach { add(it.groupValues[1], it.groupValues[1]) }
    return found.values.take(6)
}

/**
 * Tappable pills for a message's links. The Markdown renderer's own link taps can be swallowed by the
 * bubble's long-press and swipe gestures, so these are the reliable way out: tap opens, long-press copies.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ChatLinkChips(text: String, links: UriHandler, modifier: Modifier = Modifier) {
    val found = remember(text) { chatLinks(text) }
    if (found.isEmpty()) return
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    FlowRow(modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        found.forEach { link ->
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                Text("↗ ${link.label}", style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 280.dp)
                        .combinedClickable(role = Role.Button,
                            onClickLabel = "Open link",
                            onLongClickLabel = "Copy link",
                            onClick = { links.openUri(link.url) },
                            onLongClick = {
                                clipboard.setText(AnnotatedString(link.url))
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                            })
                        .padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
    }
}

/** A reply as Markdown. [streaming] text is parsed block by block; finished blocks keep their composition. */
@Composable
internal fun ReplyText(text: String, links: UriHandler, streaming: Boolean = false) {
    CompositionLocalProvider(LocalUriHandler provides links) {
        val blocks = remember(text) { markdownBlocks(text) }
        Column {
            if (blocks.size == 1) ReplyBlock(text, keep = !streaming)
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                blocks.forEachIndexed { index, block ->
                    key(index) { ReplyBlock(block, keep = !streaming || index < blocks.lastIndex) }
                }
            }
            if (!streaming) ChatLinkChips(text, links)
        }
    }
}

@Composable
private fun ReplyBlock(text: String, keep: Boolean) {
    if (text.all { it.isLetterOrDigit() || it in " ,.!?…’'" }) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        return
    }
    val c = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val type = MaterialTheme.typography
    val body = type.bodyLarge.copy(color = ink)
    val code = NodMono.copy(color = c.onSurface)
    val colors = markdownColor(text = ink, codeBackground = c.surfaceContainer,
        inlineCodeBackground = c.surfaceContainerHighest, dividerColor = c.outlineVariant,
        tableBackground = c.surfaceContainer)
    val typography = markdownTypography(
        h1 = type.headlineSmall.copy(color = ink), h2 = type.titleLarge.copy(color = ink),
        h3 = type.titleMedium.copy(color = ink), h4 = type.titleMedium.copy(color = ink),
        h5 = type.titleSmall.copy(color = ink), h6 = type.titleSmall.copy(color = ink),
        text = body, paragraph = body, quote = body, list = body, bullet = body, ordered = body,
        table = body.copy(color = c.onSurface), code = code, inlineCode = code,
        link = body.copy(color = c.primary, textDecoration = TextDecoration.Underline),
    )
    val fill = Modifier.fillMaxWidth()
    // Parsed once per text and drawn at once: an async parse would show an empty bubble that then jumps open.
    if (definition.containsMatchIn(text)) Markdown(text, colors, typography, fill, animations = stillText)
    else Markdown(remember(text) { parse(text, keep) }, colors, typography, fill, animations = stillText)
    val blocks = remember(text) { if ("```" in text || "~~~" in text) fencedCode(text) else emptyList() }
    val clipboard = LocalClipboardManager.current
    blocks.forEachIndexed { index, block ->
        TextButton({ clipboard.setText(AnnotatedString(block)) }) {
            Text(if (blocks.size == 1) "Copy code" else "Copy code block ${index + 1}")
        }
    }
}
