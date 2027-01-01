package io.github.ichiro786.nodandroid.ui.screens

// Keep emoji, variation selectors and international punctuation on the natural-width Text path.
// Reserve Markdown syntax (including bare links) for the existing rich renderer.
internal fun plainReply(text: String): Boolean = !text.startsWith("    ") && text.all {
    it.isLetterOrDigit() || it in " ,.!?…’'" || (it.code >= 128 && !it.isWhitespace())
}

internal fun replyWidthFraction(text: String): Float =
    if (text.length <= 48 && plainReply(text)) .82f else 1f
