package io.github.ichiro786.nodandroid.data

import java.math.RoundingMode
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.serialization.json.*

/*
 * Presentation cards: the optional `presentation` object on an assistant reply.
 *
 * Version 1 image, items, schedule, facts and compare cards have a known shape and keep their exact reading.
 * Every other type (chart, flights, booking, seats, map/places, pass, draft, apps, schedule-run, bug-report,
 * diagram, and anything newer) is read defensively: typed fields where they are recognised, then the title,
 * caption, scalar fields and lists that are present. A card is dropped only when it carries no text at all,
 * so a readable card is never replaced by "Open this on your computer".
 *
 * Pictures load only from Nod artifact IDs. Links open only as https or server-relative paths, through the
 * chat's link router. Card text is chat content: shown verbatim, never treated as an approval.
 */

internal val artifactId = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
internal data class Picture(val id: String, val alt: String)

/** A spot to open in a maps app: a search query, or coordinates with a name. */
internal data class Place(val query: String, val lat: Double? = null, val lng: Double? = null) {
    private val point get() = if (lat != null && lng != null) "${plain(lat)},${plain(lng)}" else null
    /** For any installed maps app. */
    fun geoUri() = point?.let { p -> "geo:$p?q=$p" + if (query.isBlank()) "" else "(${encode(query)})" }
        ?: "geo:0,0?q=${encode(query)}"
    /** Used when no app takes geo: links. */
    fun webUrl() = "https://www.google.com/maps/search/?api=1&query=${encode(point ?: query)}"
}

internal data class CardRow(
    val label: String, val detail: String = "", val value: String = "",
    val highlight: Boolean = false, val picture: Picture? = null,
    val place: Place? = null, val link: String? = null,
    /** A section heading between groups of rows, not a row itself. */
    val heading: Boolean = false,
)
internal data class CardLink(val label: String, val url: String)
internal data class ChartSeries(val name: String, val values: List<Double?>)
internal data class Chart(val line: Boolean, val labels: List<String>, val series: List<ChartSeries>, val unit: String = "") {
    fun label(value: Double): String {
        val number = chartNumber(value)
        return when {
            unit.isEmpty() -> number
            unit in prefixUnits -> unit + number
            unit == "%" -> number + unit
            else -> "$number $unit"
        }
    }
    /** The values as rows: the chart's table view. */
    fun table() = labels.mapIndexed { i, name ->
        val cells = series.mapNotNull { s -> s.values.getOrNull(i)?.let { if (series.size > 1) "${s.name} ${label(it)}" else label(it) } }
        CardRow(name, value = cells.joinToString(" · "))
    }
    fun summary(): String {
        val points = table().filter { it.value.isNotEmpty() }
        val listed = points.take(12).joinToString(", ") { "${it.label} ${it.value}" }
        return (if (line) "Line chart" else "Bar chart") + ": " + listed + if (points.size > 12) ", and more" else ""
    }
}
internal enum class SeatState { Open, Taken, Picked }
internal data class Seat(val label: String, val state: SeatState, val detail: String = "")

internal data class ChatCard(
    val title: String, val caption: String?, val columns: List<CardRow>, val note: String?,
    /** The normalised wire type, e.g. `bug-report`. */
    val type: String = "",
    /** Label/value pairs from the card's own scalar fields. */
    val fields: List<CardRow> = emptyList(),
    val status: String? = null,
    val chart: Chart? = null,
    val seats: List<Seat> = emptyList(),
    /** A confirmation, booking reference or pass code, shown large and selectable. */
    val code: CardRow? = null,
    /** A draft's text or a diagram's source, shown whole and selectable. */
    val body: String? = null,
    val bodyMono: Boolean = false,
    val links: List<CardLink> = emptyList(),
    val place: Place? = null,
) {
    val empty get() = title.isBlank() && caption.isNullOrBlank() && note.isNullOrBlank() && columns.isEmpty() &&
        fields.isEmpty() && status.isNullOrBlank() && chart == null && seats.isEmpty() && code == null &&
        body.isNullOrBlank() && links.isEmpty() && place == null
}

internal fun Message.card(): ChatCard? {
    val visual = when (val raw = presentation) {
        is JsonObject -> raw
        is JsonArray -> JsonObject(mapOf("items" to raw))
        is JsonPrimitive -> if (raw.isString && raw.content.isNotBlank()) JsonObject(mapOf("caption" to raw)) else return null
        else -> return null
    }
    val type = presentationType(visual.text("type"))
    val known = if (visual["version"] == JsonPrimitive(1)) visual.legacy(type) else null
    val card = known ?: when (type) {
        "chart", "bar-chart", "line-chart", "graph" -> visual.chartCard(type)
        "flights", "flight" -> visual.listCard(type, flightLists) { flightRow() }
        "booking", "reservation" -> visual.ticketCard(type, arrayOf("booking", "reservation"))
        "pass", "boarding-pass", "ticket" -> visual.ticketCard(type, arrayOf("pass", "ticket", "boardingPass"))
        "seats", "seat-map" -> visual.seatsCard(type)
        "map", "places", "place", "locations" -> visual.listCard(type, placeLists, maps = true)
        "draft" -> visual.draftCard(type)
        "apps", "connections" -> visual.listCard(type, arrayOf("apps", "connections", "accounts", "items"))
        "bug-report" -> visual.generic(type, setOf("severity", "priority")).let { base ->
            base.copy(status = base.status ?: visual.pick("severity", "priority"))
        }
        "diagram" -> visual.diagramCard(type)
        else -> visual.generic(type) // schedule-run, a newer version of a known type, or a type this app doesn't know
    }
    return card.takeUnless { it.empty }
}

/** `bugReport`, `bug_report` and `Bug Report` all read as `bug-report`. */
internal fun presentationType(raw: String?) = raw.orEmpty().trim()
    .replace(Regex("([a-z0-9])([A-Z])"), "$1-$2").replace('_', '-').replace(' ', '-').lowercase()

/** https, or a path on the paired server: the only links a card offers. */
internal fun linkable(url: String) = url.startsWith("https://", true) || (url.startsWith("/") && !url.startsWith("//"))

internal fun chartNumber(value: Double): String =
    value.toBigDecimal().setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Seats grouped by their row number ("12A" → row "12"), or one group when the labels carry no row. */
internal fun seatRows(seats: List<Seat>): List<Pair<String, List<Seat>>> {
    val rows = seats.groupBy { rowNumber.find(it.label)?.value }
    if (null in rows || rows.size > MaxSeatRows) return listOf("" to seats)
    return rows.map { (row, list) -> row.orEmpty() to list }
}

/** A Mermaid flowchart or sequence diagram as "A → B" rows. Empty when nothing reads as an edge. */
internal fun mermaidEdges(source: String): List<CardRow> {
    val names = mutableMapOf<String, String>()
    fun node(part: String): Pair<String, String?>? {
        val (head, said) = part.trim().let { p ->
            if (':' in p && mermaidNode.matchEntire(p) == null) p.substringBefore(':').trim() to p.substringAfter(':').trim()
            else p to null
        }
        val match = mermaidNode.matchEntire(head) ?: return null
        val id = match.groupValues[1]
        match.groupValues[2].trim().takeIf { it.isNotEmpty() }?.let { names[id] = it }
        return id to said?.takeIf { it.isNotEmpty() }
    }
    val edges = mutableListOf<Triple<String, String, String>>()
    // Statements end at a line break or a semicolon: "graph TD; A-->B; B-->C" is three of them.
    source.split('\n', ';').map { it.trim() }.filter { line ->
        line.isNotEmpty() && mermaidSkip.none { line.startsWith(it, true) }
    }.forEach { line ->
        val arrows = arrow.findAll(line).toList()
        if (arrows.isEmpty()) return@forEach
        val parts = arrow.split(line)
        for (i in 0 until parts.size - 1) {
            val from = node(parts[i]) ?: continue
            val to = node(parts[i + 1]) ?: continue
            val match = arrows[i]
            val label = match.groupValues[1].ifBlank { match.groupValues[2] }.trim().ifEmpty { to.second.orEmpty() }
            edges += Triple(from.first, to.first, label)
        }
    }
    return edges.take(MaxRows).map { (from, to, label) -> CardRow("${names[from] ?: from} → ${names[to] ?: to}", label) }
}

// --- Version 1 cards: their exact reading, unchanged in what they show ---

private fun JsonObject.legacy(type: String): ChatCard? {
    val title = text("title") ?: return null
    val items = objects("items")
    var links = emptyList<CardLink>()
    val rows = when (type) {
        "image" -> listOfNotNull(picture()?.let { CardRow(it.alt, picture = it) })
        "items" -> items.mapNotNull { item ->
            val status = (item["status"] as? JsonObject)?.text("label")
            val facts = item.objects("facts").mapNotNull { it.field()?.run { "$label · $value" } }
            val detail = listOfNotNull(item.text("sub"), item.text("detail"), item.text("warning")) + facts
            CardRow(item.text("title") ?: return@mapNotNull null, detail.joinToString("\n"),
                listOfNotNull(status, item.text("badge"), item.text("value"), item.text("valueSub")).joinToString(" · "),
                status != null, (item["image"] as? JsonObject)?.picture())
        }
        "schedule" -> items.mapNotNull { item ->
            val time = listOfNotNull(item.text("start"), item.text("end")).joinToString(" – ")
            CardRow(item.text("title") ?: return@mapNotNull null, item.text("detail").orEmpty(),
                listOfNotNull(item.text("day"), time).joinToString(" · "), true)
        }
        "facts" -> buildList {
            (get("status") as? JsonObject)?.text("label")?.let { add(CardRow(it, highlight = true)) }
            addAll((objects("stats") + items).mapNotNull { it.field() })
            (get("reference") as? JsonObject)?.field()?.let { add(it) }
            (get("action") as? JsonObject)?.let { action ->
                action.text("url")?.let { url ->
                    val label = action.text("label") ?: "Details"
                    if (linkable(url)) links = listOf(CardLink(label, url)) else add(CardRow(label, url))
                }
            }
        }
        "compare" -> compareRows()
        else -> return null
    }
    // An empty v1 card (an external image, say) falls through to the generic reading, which keeps its text.
    return if (rows.isEmpty() && links.isEmpty()) null else ChatCard(title, text("caption"), rows, text("note"), type, links = links)
}

private fun JsonObject.compareRows() = (get("columns") as? JsonArray).orEmpty().mapIndexedNotNull { index, column ->
    val obj = column as? JsonObject
    val label = obj?.text("label") ?: (column as? JsonPrimitive)?.contentOrNull ?: return@mapIndexedNotNull null
    val values = objects("rows").mapNotNull { row ->
        val value = (row["values"] as? JsonArray)?.getOrNull(index) as? JsonPrimitive
        value?.contentOrNull?.let { row.text("label").orEmpty() + " · " + it }
    }
    val winner = get("winner") == JsonPrimitive(index)
    CardRow(label, values.joinToString("\n"), if (winner) "Top pick" else "", winner, (obj?.get("image") as? JsonObject)?.picture())
}

// --- Reading values ---

private const val MaxRows = 40
private const val MaxExtras = 6
private const val MaxPoints = 60
private const val MaxSeats = 240
private const val MaxSeatRows = 60
private const val LongText = 60
private val prefixUnits = setOf("$", "€", "£", "¥", "₹")
private val rowNumber = Regex("^\\d+")
private val isoStamp = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}.*""")
private val numberNoise = Regex("""[\s,${'$'}€£¥₹%]""")
private val arrow = Regex("""\s*(?:--\s*([^\-|>][^>]*?)\s*-->|-\.->|==>|->>|-->|---|->)\s*(?:\|([^|]*)\|)?\s*""")
private val mermaidNode = Regex("""([A-Za-z0-9_]+)\s*(?:[\[({>]+\s*"?(.*?)"?\s*[\])}]+)?""")
private val mermaidSkip = listOf("graph", "flowchart", "sequencediagram", "%%", "classdef", "class ", "style", "subgraph",
    "end", "participant", "actor", "direction", "linkstyle", "click", "note")

private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")
private fun plain(value: Double) = value.toBigDecimal().toPlainString()

private fun String.isIdKey() = this == "id" || endsWith("Id") || endsWith("_id") || endsWith("Ids")

/** A string, number or yes/no. ISO date-times read as local dates and times unless [format] is off. */
private fun JsonElement?.scalar(format: Boolean = true): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return when {
        p.isString -> p.content.trim().takeIf { it.isNotEmpty() }?.let { if (format) moment(it) else it }
        p.booleanOrNull != null -> if (p.boolean) "Yes" else "No"
        else -> p.content
    }
}

/** A scalar, or an object's own label: `{"label":"Confirmed"}` reads as "Confirmed". */
private fun JsonElement?.words(): String? =
    scalar() ?: (this as? JsonObject)?.let { obj -> arrayOf("label", "name", "title", "text", "value").firstNotNullOfOrNull { obj[it].scalar() } }

private fun JsonElement?.number(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    val value = if (p.isString) p.content.replace(numberNoise, "").toDoubleOrNull() else p.doubleOrNull
    return value?.takeIf { it.isFinite() }
}

private fun JsonObject.pick(vararg keys: String): String? = keys.firstNotNullOfOrNull { get(it).words() }
private fun JsonObject.bool(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private fun moment(raw: String, timeOnly: Boolean = false): String {
    if (!isoStamp.matches(raw)) return raw
    val stamp = runCatching { OffsetDateTime.parse(raw) }.getOrNull()
    val time = when {
        stamp == null -> runCatching { LocalDateTime.parse(raw) }.getOrNull()
        // A flight's times are local to its airports, so they keep their own offset.
        timeOnly -> stamp.toLocalDateTime()
        else -> stamp.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
    } ?: return raw
    return time.format(if (timeOnly) DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        else DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
}

private fun JsonObject.picture() = text("artifactId")?.takeIf(artifactId::matches)?.let {
    Picture(it, text("alt").orEmpty())
}

private fun JsonObject.field() = text("label")?.let { label ->
    get("value").scalar()?.let { CardRow(label, text("sub").orEmpty(), it) }
}

/** An object's readable values joined, for a nested object with no label/value pair. */
private fun JsonObject.flat() = entries.filterNot { it.key.isIdKey() }.mapNotNull { it.value.words() }
    .distinct().take(MaxExtras).joinToString(" · ").ifBlank { null }

private fun JsonObject.statusText(): String? = get("status").words()
    ?: bool("connected")?.let { if (it) "Connected" else "Not connected" }

private fun JsonObject.placeOf(name: String?): Place? {
    val geo = arrayOf("location", "coordinates", "position", "geo", "center").firstNotNullOfOrNull { get(it) as? JsonObject } ?: this
    val lat = geo["lat"].number() ?: geo["latitude"].number()
    val lng = geo["lng"].number() ?: geo["lon"].number() ?: geo["long"].number() ?: geo["longitude"].number()
    val valid = lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0
    val query = listOfNotNull(name, pick("address", "vicinity")).distinct().joinToString(", ")
    if (!valid && query.isBlank()) return null
    return Place(query, lat.takeIf { valid }, lng.takeIf { valid })
}

private fun JsonObject.links(): List<CardLink> = buildList {
    pick("url", "href", "link")?.takeIf(::linkable)?.let { add(CardLink(pick("linkLabel", "actionLabel") ?: "Open", it)) }
    (listOfNotNull(get("action") as? JsonObject) + objects("actions")).forEach { action ->
        action.pick("url", "href", "link")?.takeIf(::linkable)?.let { add(CardLink(action.pick("label", "title", "text") ?: "Open", it)) }
    }
}.distinctBy { it.url }.take(4)

// --- Generic reading: title, caption, fields and lists, for any type ---

/** Keys the card itself handles, never shown as fields. */
private val meta = setOf("type", "version", "title", "heading", "caption", "subtitle", "note", "footnote", "disclaimer",
    "id", "artifactId", "alt", "image", "images", "icon", "color", "colour", "tone", "theme", "style", "variant", "layout",
    "url", "href", "link", "linkLabel", "actionLabel", "action", "actions", "status", "connected", "items", "rows", "columns")
private val labelKeys = arrayOf("title", "name", "label", "heading", "subject")
private val detailKeys = arrayOf("sub", "subtitle", "detail", "description", "summary", "address", "location", "text",
    "body", "warning", "reason")
private val valueKeys = arrayOf("value", "price", "amount", "total", "cost", "count", "rating", "score", "distance",
    "badge", "valueSub")
private val dayKeys = arrayOf("when", "date", "day")
private val startKeys = arrayOf("start", "startsAt", "time", "at")
private val endKeys = arrayOf("end", "endsAt")
private val flagKeys = arrayOf("selected", "recommended", "best", "winner", "primary", "featured", "current")
private val entryKeys = (labelKeys + detailKeys + valueKeys + dayKeys + startKeys + endKeys + flagKeys).toSet() +
    setOf("status", "connected", "image", "artifactId", "alt", "url", "href", "link", "coordinates", "position", "geo",
        "lat", "latitude", "lng", "lon", "long", "longitude", "vicinity")
/** Lists whose strings are rows of their own rather than one bulleted row. */
private val containers = setOf("items", "rows", "entries", "results", "options", "list", "data")
private val ordered = setOf("steps", "instructions", "stepsToReproduce", "reproduction", "reproSteps", "timeline")

private fun JsonObject.generic(type: String, skip: Set<String> = emptySet(), maps: Boolean = false,
    lead: List<CardRow> = emptyList()): ChatCard {
    val picture = picture() ?: (get("image") as? JsonObject)?.picture()
    val title = pick("title", "heading").orEmpty()
    val place = if (!maps) null else placeOf(pick("query", "search", "area", "city")).takeIf {
        it?.lat != null || listOf("query", "search", "address", "area", "city").any { key -> get(key).words() != null }
    }
    return ChatCard(title, pick("caption", "subtitle"),
        (listOfNotNull(picture?.let { CardRow(it.alt, picture = it) }) + lead + sections(skip, maps)).take(MaxRows),
        pick("note", "footnote", "disclaimer"), type, facts(skip), statusText(), links = links(), place = place)
}

/** Top-level scalars and small objects as label/value pairs. Long text keeps its own line. */
private fun JsonObject.facts(skip: Set<String>): List<CardRow> = entries.mapNotNull { (key, value) ->
    if (key in skip || key in meta || key.isIdKey()) return@mapNotNull null
    val text = when (value) {
        is JsonPrimitive -> value.scalar()
        is JsonObject -> value.field()?.let { return@mapNotNull it } ?: value.flat()
        else -> null
    } ?: return@mapNotNull null
    if (text.length > LongText || '\n' in text) CardRow(fieldLabel(key), detail = text) else CardRow(fieldLabel(key), value = text)
}.take(MaxRows)

/** Every list in the object as rows, headed by its name when there is more than one. */
private fun JsonObject.sections(skip: Set<String>, maps: Boolean): List<CardRow> {
    val table = if ("columns" !in skip && get("columns") is JsonArray && get("rows") is JsonArray) compareRows() else emptyList()
    val groups = entries.filter { (key, value) ->
        key !in skip && value is JsonArray && key !in setOf("columns", "actions", "images") && !key.isIdKey() &&
            !(key == "rows" && table.isNotEmpty())
    }.map { (key, value) -> key to rowsOf(key, value as JsonArray, maps) }.filter { it.second.isNotEmpty() }
    val headed = groups.size + (if (table.isEmpty()) 0 else 1) > 1
    return table + groups.flatMap { (key, rows) ->
        if (headed && key !in containers) listOf(CardRow(fieldLabel(key), heading = true)) + rows else rows
    }
}

private fun rowsOf(key: String, array: JsonArray, maps: Boolean): List<CardRow> {
    val objects = array.filterIsInstance<JsonObject>().mapNotNull { it.entryRow(maps) }
        .mapIndexed { i, row -> if (key in ordered) row.copy(label = "${i + 1}. ${row.label}") else row }
    val words = array.mapNotNull { item ->
        (item as? JsonPrimitive)?.takeIf { it.isString || it.doubleOrNull != null }.scalar()
    }
    val listed = when {
        words.isEmpty() -> emptyList()
        key in containers || maps -> words.map { CardRow(it, place = if (maps) Place(it) else null) }
        else -> listOf(CardRow(fieldLabel(key),
            words.mapIndexed { i, word -> if (key in ordered) "${i + 1}. $word" else "• $word" }.joinToString("\n")))
    }
    return objects + listed
}

/** One list entry: its name, details, value and status, and any other fields as "Label · value" lines. */
private fun JsonObject.entryRow(maps: Boolean = false): CardRow? {
    val status = statusText()
    val details = detailKeys.mapNotNull { get(it).words() }
    val span = listOfNotNull(pick(*startKeys), pick(*endKeys)).joinToString(" – ").ifEmpty { null }
    val time = listOfNotNull(pick(*dayKeys), span).joinToString(" · ").ifEmpty { null }
    val values = (listOf(status) + valueKeys.map { get(it).words() } + time).filterNotNull().distinct()
    val extras = entries.filter { (key, _) -> key !in entryKeys && key !in meta && !key.isIdKey() }
        .mapNotNull { (key, value) -> value.line(key) }.take(MaxExtras)
    val lines = (details + extras).distinct()
    val label = pick(*labelKeys) ?: lines.firstOrNull() ?: values.firstOrNull() ?: return null
    val highlighted = status != null || flagKeys.any { bool(it) == true }
    val coordinates = arrayOf("location", "coordinates", "position", "geo").any { get(it) is JsonObject } ||
        get("lat") != null || get("latitude") != null
    return CardRow(label, (lines - label).joinToString("\n"), (values - label).joinToString(" · "), highlighted,
        picture() ?: (get("image") as? JsonObject)?.picture(),
        if (maps || coordinates) placeOf(label) else null,
        pick("url", "href", "link")?.takeIf(::linkable))
}

private fun JsonElement.line(key: String): String? = when (this) {
    is JsonPrimitive -> scalar()?.let { "${fieldLabel(key)} · $it" }
    is JsonObject -> field()?.let { "${it.label} · ${it.value}" } ?: flat()?.let { "${fieldLabel(key)} · $it" }
    is JsonArray -> {
        val pairs = filterIsInstance<JsonObject>().mapNotNull { it.field()?.run { "$label · $value" } }
        val words = mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString || p.doubleOrNull != null }.scalar() }
        when {
            pairs.isNotEmpty() -> pairs.joinToString("\n")
            words.isNotEmpty() -> "${fieldLabel(key)} · ${words.joinToString(", ")}"
            else -> null
        }
    }
}

// --- Typed cards ---

private val flightLists = arrayOf("flights", "options", "results", "items", "segments")
private val placeLists = arrayOf("places", "locations", "results", "items", "pins", "markers", "stops")

private fun JsonObject.listCard(type: String, keys: Array<String>, maps: Boolean = false,
    row: JsonObject.() -> CardRow? = { null }): ChatCard {
    val skip = if (maps) setOf("query", "search", "center") else emptySet()
    val key = keys.firstOrNull { (get(it) as? JsonArray)?.isNotEmpty() == true } ?: return generic(type, skip, maps)
    val array = get(key) as JsonArray
    val rows = array.mapNotNull { item ->
        when (item) {
            is JsonObject -> item.row() ?: item.entryRow(maps)
            else -> item.takeIf { (it as? JsonPrimitive)?.isString == true }.scalar()?.let { CardRow(it, place = if (maps) Place(it) else null) }
        }
    }
    return generic(type, skip + key, maps, rows)
}

private fun JsonObject.endpoint(vararg keys: String): Pair<String?, String?> {
    for (key in keys) when (val value = get(key)) {
        is JsonPrimitive -> value.scalar()?.let { return it to null }
        is JsonObject -> return value.pick("code", "iata", "airport", "city", "name") to
            value.rawTime("time", "at", "scheduled", "local", "departs", "arrives")
        else -> Unit
    }
    return null to null
}

private fun JsonObject.rawTime(vararg keys: String) = keys.firstNotNullOfOrNull { get(it).scalar(format = false) }?.let { moment(it, timeOnly = true) }

private fun JsonObject.flightRow(): CardRow? {
    val (from, fromTime) = endpoint("from", "origin", "departure", "depart", "departureAirport")
    val (to, toTime) = endpoint("to", "destination", "arrival", "arrive", "arrivalAirport")
    val carrier = listOfNotNull(pick("airline", "carrier", "operator"), pick("flightNumber", "flight", "number")).joinToString(" ")
    val route = if (from != null && to != null) "$from → $to" else null
    val departs = fromTime ?: rawTime("departTime", "departureTime", "departs", "departAt", "departureAt", "departs_at")
    val arrives = toTime ?: rawTime("arriveTime", "arrivalTime", "arrives", "arriveAt", "arrivalAt", "arrives_at")
    val times = listOfNotNull(departs, arrives).joinToString(" – ").ifEmpty { null }
    val stops = when (val value = get("stops")) {
        is JsonArray -> if (value.isEmpty()) "Nonstop" else stopsLabel(value.size) + " · " + value.mapNotNull { it.words() }.joinToString(", ")
        else -> value.number()?.toInt()?.let(::stopsLabel) ?: value.words()
    }
    val label = carrier.ifEmpty { null } ?: route ?: pick(*labelKeys) ?: return null
    val facts = listOfNotNull(times, pick("duration"), stops, pick("cabin", "class", "fareClass")).joinToString(" · ").ifEmpty { null }
    val detail = listOfNotNull(route.takeIf { it != label }, facts, pick("note", "detail", "warning", "baggage"))
    val status = statusText()
    val value = listOfNotNull(pick("price", "fare", "total", "cost"), status, pick("badge")).joinToString(" · ")
    return CardRow(label, detail.joinToString("\n"), value, status != null || flagKeys.any { bool(it) == true },
        link = pick("url", "href", "link", "bookingUrl")?.takeIf(::linkable))
}

private fun stopsLabel(count: Int) = when (count) {
    0 -> "Nonstop"
    1 -> "1 stop"
    else -> "$count stops"
}

private val codeKeys = arrayOf("confirmation", "confirmationCode", "confirmationNumber", "bookingReference", "reference",
    "pnr", "recordLocator", "code", "barcode", "ticketNumber", "passNumber")

/** Bookings and passes: their fields, the confirmation or pass code, and where it is. */
private fun JsonObject.ticketCard(type: String, nested: Array<String>): ChatCard {
    val inner = nested.firstNotNullOfOrNull { get(it) as? JsonObject }
    val source = if (inner == null) this else JsonObject(this + inner)
    val codeKey = codeKeys.firstOrNull { source[it].words() != null }
    val code = codeKey?.let { key ->
        (source[key] as? JsonObject)?.field()?.let { CardRow(it.label, value = it.value) }
            ?: CardRow(if (key == "pnr") "Booking reference" else fieldLabel(key), value = source[key].words().orEmpty())
    }
    val venue = source.pick("venue", "hotel", "restaurant", "property", "name")
    val place = source.placeOf(venue).takeIf { it?.lat != null || source.pick("address") != null }
    val base = source.generic(type, nested.toSet() + listOfNotNull(codeKey))
    return base.copy(code = code, place = place)
}

private val draftBodies = arrayOf("body", "text", "content", "message", "draft", "markdown")

private fun JsonObject.draftCard(type: String): ChatCard {
    val inner = get("draft") as? JsonObject
    val source = if (inner == null) this else JsonObject(this + inner)
    val key = draftBodies.firstOrNull { source[it].scalar(format = false) != null }
    val base = source.generic(type, setOf("draft") + listOfNotNull(key))
    return base.copy(body = key?.let { source[it].scalar(format = false) })
}

private val seatKeys = setOf("seats", "rows", "available", "taken", "occupied", "unavailable", "selected", "assigned")
private val takenWords = setOf("taken", "occupied", "unavailable", "booked", "sold", "blocked", "reserved", "full")
private val pickedWords = setOf("selected", "chosen", "assigned", "yours", "current", "picked", "mine")

private fun JsonObject.seatsCard(type: String): ChatCard {
    val seats = seatMap()
    if (seats.isEmpty()) return generic(type)
    // Seats with a price or class, once picked, are listed too: the map shows only their labels.
    val picked = seats.filter { it.state == SeatState.Picked && it.detail.isNotEmpty() }.map { CardRow(it.label, it.detail, highlight = true) }
    return generic(type, seatKeys, lead = picked).copy(seats = seats)
}

private fun JsonObject.names(key: String): Set<String> = when (val value = get(key)) {
    is JsonArray -> value.mapNotNull { it.words() }
    else -> listOfNotNull(value.takeUnless { it is JsonPrimitive && !it.isString }.words())
}.toSet()

private fun JsonObject.seatState(): SeatState {
    val status = pick("status", "state", "availability")?.lowercase().orEmpty()
    return when {
        bool("selected") == true || bool("chosen") == true || bool("assigned") == true || status in pickedWords ->
            SeatState.Picked
        bool("available") == false || bool("taken") == true || bool("occupied") == true || status in takenWords -> SeatState.Taken
        else -> SeatState.Open
    }
}

internal fun JsonObject.seatMap(): List<Seat> {
    val picked = names("selected") + names("assigned")
    val taken = names("taken") + names("occupied") + names("unavailable")
    fun named(name: String, row: String) = if (row.isNotEmpty() && !name.startsWith(row)) row + name else name
    fun read(item: JsonElement, row: String): Seat? = when (item) {
        is JsonObject -> item.pick("label", "seat", "number", "name", "id", "code")?.let { name ->
            Seat(named(name, row), item.seatState(),
                listOfNotNull(item.pick("price", "fare"), item.pick("class", "cabin", "kind", "position")).joinToString(" · "))
        }
        is JsonPrimitive -> item.takeIf { it.isString || it.doubleOrNull != null }.scalar()?.let { Seat(named(it, row), SeatState.Open) }
        else -> null
    }
    val listed = (get("seats") as? JsonArray)?.mapNotNull { read(it, "") }.orEmpty().ifEmpty {
        objects("rows").flatMap { row ->
            val number = row.pick("row", "label", "number", "name").orEmpty()
            (row["seats"] as? JsonArray).orEmpty().mapNotNull { read(it, number) }
        }
    }.ifEmpty { (names("available") + taken + picked).map { Seat(it, SeatState.Open) } }
    return listed.map { seat ->
        when (seat.label) {
            in picked -> seat.copy(state = SeatState.Picked)
            in taken -> seat.copy(state = SeatState.Taken)
            else -> seat
        }
    }.distinctBy { it.label }.take(MaxSeats)
}

private val chartData = arrayOf("data", "points", "values", "bars", "series", "items", "rows")
private val chartKeys = setOf("data", "series", "datasets", "labels", "categories", "xLabels", "x", "unit", "yUnit", "valueSuffix",
    "chartType", "chart", "kind", "seriesName", "xLabel", "yLabel", "min", "max")

internal fun JsonObject.chart(): Chart? {
    // Chart.js-style `data: {labels, datasets}` reads like the same keys at the top level.
    (get("data") as? JsonObject)?.let { inner -> return JsonObject(this - "data" + inner).chart() }
    val style = listOf("chartType", "chart", "kind", "variant", "style", "type").mapNotNull { text(it) }.joinToString(" ").lowercase()
    val line = listOf("line", "area", "trend", "spark").any { it in style }
    val sets = objects("series").ifEmpty { objects("datasets") }.filter { set -> arrayOf("values", "data", "points").any { set[it] is JsonArray } }
    val parsed = if (sets.isNotEmpty()) sets.mapIndexed { i, set ->
        val raw = arrayOf("values", "data", "points").firstNotNullOf { set[it] as? JsonArray }
        (set.pick("name", "label", "title") ?: "Series ${i + 1}") to raw.map(::point)
    } else chartData.firstNotNullOfOrNull { (get(it) as? JsonArray)?.takeIf { raw -> raw.isNotEmpty() } }?.let { raw ->
        listOf((pick("seriesName", "yLabel") ?: text("title").orEmpty()) to raw.map(::point))
    }.orEmpty()
    val count = parsed.maxOfOrNull { it.second.size }?.coerceAtMost(MaxPoints) ?: return null
    val given = arrayOf("labels", "categories", "xLabels", "x").firstNotNullOfOrNull { key ->
        (get(key) as? JsonArray)?.map { it.words().orEmpty() }
    }
    val labels = List(count) { i ->
        given?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: parsed.firstNotNullOfOrNull { it.second.getOrNull(i)?.first } ?: "${i + 1}"
    }
    val series = parsed.map { (name, points) -> ChartSeries(name, List(count) { points.getOrNull(it)?.second }) }
        .filter { set -> set.values.any { it != null } }
    if (series.isEmpty()) return null
    return Chart(line, labels, series, pick("unit", "yUnit", "valueSuffix").orEmpty())
}

private fun point(item: JsonElement): Pair<String?, Double?> = when (item) {
    is JsonObject -> item.pick("label", "x", "name", "title", "category", "date", "month", "day", "key", "period") to
        arrayOf("value", "y", "count", "amount", "total").firstNotNullOfOrNull { item[it].number() }
    is JsonArray -> item.getOrNull(0).words() to item.getOrNull(1).number()
    else -> null to item.number()
}

private fun JsonObject.chartCard(type: String): ChatCard {
    val chart = chart() ?: return generic(type)
    val used = if (objects("series").isNotEmpty() || objects("datasets").isNotEmpty()) null
        else chartData.firstOrNull { (get(it) as? JsonArray)?.isNotEmpty() == true }
    return generic(type, chartKeys + listOfNotNull(used)).copy(chart = chart)
}

private val diagramSources = arrayOf("mermaid", "source", "code", "definition", "dot", "diagram", "text")

/** A diagram as a text list: its edges as "A → B", unconnected nodes as rows, or failing that its source. */
private fun JsonObject.diagramCard(type: String): ChatCard {
    val nodes = objects("nodes")
    val names = buildMap<String, String> {
        nodes.forEach { node ->
            val id = node.pick("id", "key", "name") ?: return@forEach
            put(id, node.pick("label", "title", "name", "text") ?: id)
        }
    }
    val edgeList = arrayOf("edges", "links", "connections").firstNotNullOfOrNull { key -> objects(key).ifEmpty { null } }.orEmpty()
    val ends = edgeList.mapNotNull { edge ->
        val from = edge.pick("from", "source", "start") ?: return@mapNotNull null
        val to = edge.pick("to", "target", "end") ?: return@mapNotNull null
        Triple(from, to, edge.pick("label", "text", "description").orEmpty())
    }
    val edges = ends.map { (from, to, label) -> CardRow("${names[from] ?: from} → ${names[to] ?: to}", label) }
    val linked = ends.flatMap { listOf(it.first, it.second) }.toSet()
    val loose = nodes.filter { node -> node.pick("id", "key", "name").let { it == null || it !in linked } }.mapNotNull { it.entryRow() }
    val sourceKey = diagramSources.firstOrNull { get(it).scalar(format = false) != null }
    val source = sourceKey?.let { get(it).scalar(format = false) }
    val fromSource = if (edges.isEmpty() && loose.isEmpty() && source != null) mermaidEdges(source) else emptyList()
    val base = generic(type, setOf("nodes", "edges", "links", "connections") + listOfNotNull(sourceKey), lead = edges + loose + fromSource)
    // Source that reads as no edges at all stays visible as text.
    return if (base.columns.isEmpty() && source != null) base.copy(body = source, bodyMono = true) else base
}
