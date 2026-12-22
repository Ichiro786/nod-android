package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.ChatRow
import io.github.ichiro786.nodandroid.data.Message

internal fun Message.questionSpeech(): String? {
    if (row != ChatRow.Reply || !openQuestion) return null
    return (listOf(replyText) + answerChoices?.options.orEmpty().map { it.caption })
        .filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
}

/** Exclusive end of the next utterance. Wait for a word boundary before treating a dot as punctuation. */
internal fun speechEnd(text: String, from: Int, complete: Boolean, limit: Int): Int {
    val end = minOf(text.length, from + limit)
    var space = from
    for (i in from until end) {
        val c = text[i]
        if (c in "\n。！？" || (c in ".!?" && text.getOrNull(i + 1)?.isWhitespace() == true)) return i + 1
        if (c.isWhitespace()) space = i + 1
    }
    return when {
        complete && end == text.length -> end
        end - from < limit -> from
        space > from -> space
        text[end - 1].isHighSurrogate() -> end - 1
        else -> end
    }
}
