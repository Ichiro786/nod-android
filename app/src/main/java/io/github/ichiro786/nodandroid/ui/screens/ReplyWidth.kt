package io.github.ichiro786.nodandroid.ui.screens

// Keep emoji, variation selectors and everyday punctuation on the natural-width Text path.
// Markdown, math, entities and links still need the rich renderer.
private val markup = Regex("""^\s*(?:[-+=]|\d+[.)]\s)|://|www\.|mailto:|&[#\w]+;|\$.*\$|--|\w/\w+/|\w\.\w{2,}/""")
internal fun plainReply(text: String): Boolean = !text.startsWith("    ") && !markup.containsMatchIn(text) && text.all {
    it.isLetterOrDigit() || it in " ,.!?…’':;()\"%&+=-/$" || (it.code >= 128 && !it.isWhitespace())
}

internal fun replyWidthFraction(text: String): Float =
    if (text.length <= 48 && plainReply(text)) .82f else 1f
