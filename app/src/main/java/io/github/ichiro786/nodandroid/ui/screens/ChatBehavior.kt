package io.github.ichiro786.nodandroid.ui.screens

internal fun replyDrag(distance: Float, delta: Float, threshold: Float) =
    (distance - delta).coerceIn(0f, threshold * 1.5f)

/** Leave Markdown layout to the renderer. Copy only complete top-level code blocks. */
internal fun fencedCode(text: String): List<String> = buildList {
    var marker = ""
    val lines = mutableListOf<String>()
    for (line in text.lineSequence()) {
        val trimmed = line.trimStart(' ')
        val first = trimmed.firstOrNull()
        val fence = line.length - trimmed.length <= 3 && (first == '`' || first == '~')
        if (marker.isEmpty()) {
            if (fence) {
                val run = trimmed.takeWhile { it == first }
                if (run.length >= 3 && (first != '`' || '`' !in trimmed.drop(run.length))) marker = run
            }
        } else if (fence && trimmed.startsWith(marker) && trimmed.dropWhile { it == first }.isBlank()) {
            if (lines.isNotEmpty()) add(lines.joinToString("\n"))
            lines.clear()
            marker = ""
        } else lines += line
    }
}

/** The next message after [latest], in a newest-first timeline. A missing anchor means a fresh page. */
internal fun firstUnseen(messages: List<String>, latest: String?): String? =
    latest?.let { messages.getOrNull(messages.indexOf(it) - 1) }

internal fun emojiGroups(lines: Sequence<String>) =
    lines.filterNot { it.isBlank() || it == "#" || it.startsWith("# ") }.groupBy(
        { line ->
            val name = line.substringAfter(' ')
            if ("skin tone" !in name) name else {
                val details = name.substringAfter(": ").split(", ").filterNot { it.endsWith("skin tone") }
                name.substringBefore(": ") + if (details.isEmpty()) "" else ": " + details.joinToString()
            }
        },
        { it.substringBefore(' ') },
    )

/** A titled run of the emoji catalog, which keeps Unicode's own order. */
internal data class EmojiSection(val title: String, val entries: List<Pair<String, List<String>>>)

private val sectionStarts = mapOf(
    "waving hand" to "People", "monkey face" to "Animals and nature", "grapes" to "Food and drink",
    "globe showing Europe-Africa" to "Travel and places", "jack-o-lantern" to "Activities", "glasses" to "Objects",
    "ATM sign" to "Symbols", "chequered flag" to "Flags",
)

/** Splits [groups] into the catalog's sections, dropping any that end up empty. */
internal fun emojiSections(groups: Map<String, List<String>>): List<EmojiSection> {
    val sections = mutableListOf<Pair<String, MutableList<Pair<String, List<String>>>>>("Smileys" to mutableListOf())
    groups.forEach { (name, variants) ->
        sectionStarts[name]?.let { sections += it to mutableListOf() }
        sections.last().second += name to variants
    }
    return sections.filter { it.second.isNotEmpty() }.map { EmojiSection(it.first, it.second) }
}

/** Emoji whose name has every word of [query], or that are the emoji itself. */
internal fun searchEmoji(groups: Map<String, List<String>>, query: String): List<Pair<String, List<String>>> {
    val words = query.trim().split(' ').filter { it.isNotBlank() }
    return groups.filter { (name, variants) -> query.trim() in variants || words.all { name.contains(it, ignoreCase = true) } }
        .map { it.key to it.value }
}

internal fun playbackProgress(position: Int, duration: Int): Float? =
    if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null

internal fun startsReply(x: Float, y: Float) = -x > kotlin.math.abs(y)

internal fun quickReactions(current: String?, history: List<String>, limit: Int = 4): List<String> {
    val counts = history.groupingBy { it }.eachCount()
    val frequent = counts.keys.sortedByDescending { counts[it] }
    return (listOfNotNull(current) + frequent + listOf("👍", "❤️", "😂", "👎", "🎉", "👀")).distinct().take(limit)
}
