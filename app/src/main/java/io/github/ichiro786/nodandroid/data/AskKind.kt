package io.github.ichiro786.nodandroid.data

import kotlin.math.roundToInt

internal enum class AskKind { Toggle, Segmented, MultiToggle, Slider, Rows }

/** Presentation only. Never reorder options or infer a response from a label. */
internal fun Choices.askKind(): AskKind {
    if (options.size !in 2..11 || options.any { it.id.isBlank() || !it.description.isNullOrBlank() } ||
        options.distinctBy { it.id }.size != options.size) return AskKind.Rows
    val labels = options.map { it.label.trim().lowercase() }
    if (labels.any { it.length !in 1..16 || '\n' in it } || labels.distinct().size != labels.size) return AskKind.Rows
    if (multiple) return if (options.size <= 6) AskKind.MultiToggle else AskKind.Rows
    if (labels.toSet() in listOf(setOf("yes", "no"), setOf("on", "off"), setOf("true", "false"))) return AskKind.Toggle
    if (labels == listOf("low", "medium", "high") || labels.isEvenScale()) return AskKind.Slider
    return if (labels.size <= 4 && labels.all { it.length <= 10 }) AskKind.Segmented else AskKind.Rows
}

private fun List<String>.isEvenScale(): Boolean {
    if (size < 3) return false
    val numbers = map { label -> label.toIntOrNull()?.takeIf { it.toString() == label }?.toLong() ?: return false }
    val step = numbers[1] - numbers[0]
    return step > 0 && numbers.zipWithNext().all { (a, b) -> b - a == step }
}

/** Stop zero clears the draft. Stops 1..n correspond to the original options, not numeric labels. */
internal fun Choices.optionAtStop(stop: Float): Option? {
    if (!stop.isFinite()) return null
    return options.getOrNull(stop.coerceIn(0f, options.size.toFloat()).roundToInt() - 1)
}
