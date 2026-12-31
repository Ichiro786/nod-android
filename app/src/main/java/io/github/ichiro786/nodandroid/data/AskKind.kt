package io.github.ichiro786.nodandroid.data

import kotlin.math.roundToInt

internal enum class AskKind { Toggle, Segmented, MultiToggle, Slider, Rows }

/** Presentation only. Never reorder options or infer a response from a label. */
internal fun Choices.askKind(): AskKind {
    if (options.size !in 2..11 || options.any { it.id.isBlank() || !it.description.isNullOrBlank() } ||
        options.distinctBy { it.id }.size != options.size) return AskKind.Rows
    val labels = options.map { it.label.trim().lowercase() }
    if (labels.any { it.length !in 1..28 || it.any(Char::isISOControl) } || labels.distinct().size != labels.size) return AskKind.Rows
    if (multiple) return if (options.size <= 4) AskKind.MultiToggle else AskKind.Rows
    if (togglePair() != null) return AskKind.Toggle
    if (labels.isNumericScale()) return AskKind.Slider
    return if (labels.size <= 4) AskKind.Segmented else AskKind.Rows
}

/** Off / on, irrespective of the host's display order. No guessing from opaque IDs. */
internal fun Choices.togglePair(): Pair<Option, Option>? {
    if (multiple || options.size != 2) return null
    val byLabel = options.associateBy { it.label.trim().lowercase() }
    for ((off, on) in listOf("no" to "yes", "off" to "on", "false" to "true")) {
        val negative = byLabel[off] ?: continue
        return negative to (byLabel[on] ?: return null)
    }
    return null
}

private val decimal = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?""")
private fun List<String>.isNumericScale(): Boolean {
    val numbers = map { if (it.length > 12 || !decimal.matches(it)) return false else it.toBigDecimal() }
    return numbers.zipWithNext().all { (a, b) -> a < b }
}

/** Stop zero clears the draft. Stops 1..n correspond to the original options, not numeric labels. */
internal fun Choices.optionAtStop(stop: Float): Option? {
    if (!stop.isFinite()) return null
    return options.getOrNull(stop.coerceIn(0f, options.size.toFloat()).roundToInt() - 1)
}
