package io.github.ichiro786.nodandroid.data

import kotlin.math.roundToInt

internal enum class AskKind { Toggle, Segmented, MultiToggle, Slider, Date, Time, Rating, Color, Rows }

/** Presentation only. Never reorder options or infer a response from a label. */
internal fun Choices.askKind(): AskKind {
    if (!valid || options.size < 2 || options.any { it.description != null }) return AskKind.Rows
    val labels = options.map { it.label.trim().lowercase() }
    if (labels.any { it.length !in 1..28 || it.any(Char::isISOControl) } || labels.distinct().size != labels.size) return AskKind.Rows
    // Require a homogeneous, unambiguous set. Never convert zones or synthesize missing values.
    if (labels.all { isoDay.matches(it) && runCatching { java.time.LocalDate.parse(it) }.isSuccess }) return AskKind.Date
    if (labels.all(clockTime::matches)) return AskKind.Time
    if (labels.all(rgb::matches)) return AskKind.Color
    if (!multiple && labels.all(stars::matches)) return AskKind.Rating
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

private val isoDay = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val clockTime = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
private val rgb = Regex("#[0-9a-f]{6}")
private val stars = Regex("★{1,6}")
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
