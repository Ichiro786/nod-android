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

internal fun playbackProgress(position: Int, duration: Int): Float? =
    if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null

internal fun startsReply(x: Float, y: Float) = -x > kotlin.math.abs(y)

internal fun quickReactions(current: String?, history: List<String>): List<String> {
    val counts = history.groupingBy { it }.eachCount()
    val frequent = counts.keys.sortedByDescending { counts[it] }
    return (listOfNotNull(current) + frequent + listOf("👍", "❤️", "😂", "👎")).distinct().take(4)
}

// Boundaries in the bundled fully-qualified Unicode 15.1 asset, after folding tone variants.
internal fun emojiSections(groups: Map<String, List<String>>): Map<String, Map<String, List<String>>> {
    val starts = mapOf("😀" to "Faces", "👋" to "People", "🐵" to "Nature", "🍇" to "Food",
        "🌍" to "Travel", "🎃" to "Activities", "👓" to "Objects", "🏧" to "Symbols", "🏁" to "Flags")
    val result = linkedMapOf<String, MutableMap<String, List<String>>>()
    var category = "Faces"
    groups.forEach { (name, variants) ->
        category = starts[variants.firstOrNull()] ?: category
        result.getOrPut(category) { linkedMapOf() }[name] = variants
    }
    return result
}
