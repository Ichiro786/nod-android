package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.net.URLEncoder
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.serialization.json.*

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
    val photos: List<Picture> = emptyList(), val service: String? = null,
)
internal data class CardLink(val label: String, val url: String)
internal data class ChartSeries(val name: String, val values: List<Double?>)
internal data class Chart(val kind: String, val labels: List<String>, val series: List<ChartSeries>, val unit: String = "") {
    val line get() = kind == "line"
    fun label(value: Double): String {
        val number = plain(value)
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
        return fieldLabel(kind) + " chart: " + listed + if (points.size > 12) ", and more" else ""
    }
}
internal enum class SeatState { Open, Taken, Unknown }
internal data class Seat(
    val label: String, val state: SeatState, val detail: String, val section: String,
    val row: String, val recommended: Boolean, val sectionId: String,
)

internal data class ChatCard(
    val title: String,
    val caption: String? = null,
    val type: String = "",
    val columns: List<CardRow> = emptyList(),
    val note: String? = null,
    val fields: List<CardRow> = emptyList(),
    val status: String? = null,
    val chart: Chart? = null,
    val seats: List<Seat> = emptyList(),
    val code: CardRow? = null,
    val body: String? = null,
    val links: List<CardLink> = emptyList(),
)

private val prefixUnits = setOf("$", "€", "£", "¥", "₹")
private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")
private fun plain(value: Double) = value.toBigDecimal().stripTrailingZeros().toPlainString()
private fun parts(vararg values: String?) = values.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
private fun JsonObject.obj(key: String) = get(key) as? JsonObject
private fun JsonObject.array(key: String) = (get(key) as? JsonArray).orEmpty()
private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }
    ?.doubleOrNull?.takeIf { it.isFinite() }
private fun JsonObject.join(vararg keys: String) = keys.mapNotNull { text(it) }.joinToString(" · ")
private fun JsonObject.words(key: String) = array(key).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
private fun JsonObject.picture() = text("artifactId")?.takeIf(artifactId::matches)?.let { Picture(it, text("alt").orEmpty()) }
private fun JsonObject.field(): CardRow? {
    val label = text("label") ?: return null
    return CardRow(label, text("sub").orEmpty(), text("value") ?: return null, get("strong") == JsonPrimitive(true))
}

// src/shared/app-pages.json and app-links.ts at nod-v0.11.2
private val appPages = setOf("/", "/tasks", "/apps", "/channels", "/usage", "/vault", "/artifacts", "/settings",
    "/settings/notifications", "/settings/models", "/settings/voice", "/settings/memory",
    "/settings/computer-use", "/settings/privacy")

internal fun linkable(url: String): Boolean {
    if (url in appPages || (url.startsWith("/prepared/") && artifactId.matches(url.removePrefix("/prepared/")))) return true
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.rawUserInfo == null
}

private fun JsonObject.url(key: String = "url") = text(key)?.takeIf(::linkable)
private fun JsonObject.link() = url()?.let { CardLink(text("label") ?: "Details", it) }

private val markup = Regex("""<\s*[!/?a-zA-Z]|&lt;\s*[!/?a-zA-Z]""", RegexOption.IGNORE_CASE)
private fun String.preview() = trim().takeIf {
    it.isNotEmpty() && !markup.containsMatchIn(it) && !it.startsWith('{') && !it.startsWith('[') && !it.startsWith("```")
}

// Unknown cards only get inert, human-readable content. Never enumerate arbitrary fields or offer actions.
private fun JsonObject.fallback(): ChatCard? {
    val title = text("title")?.preview()
    val caption = text("caption")?.preview()
    val rows = array("items").take(20).mapNotNull { item ->
        val obj = item as? JsonObject
        val label = obj?.text("title") ?: obj?.text("label") ?: (item as? JsonPrimitive)?.takeIf { it.isString }?.content
        label?.preview()?.let { CardRow(it, value = obj?.text("value")?.preview().orEmpty()) }
    }
    if (title == null && caption == null && rows.isEmpty() && "title" !in this) return null
    return ChatCard(title ?: "Preview", caption, columns = rows)
}

/** src/shared/presentation.ts at nod-v0.11.4. A presentation never authorizes an action. */
internal fun Message.card(): ChatCard? {
    val visual = presentation as? JsonObject ?: return (presentation as? JsonPrimitive)?.takeIf { it.isString }
        ?.content?.preview()?.let { ChatCard("Preview", it) }
    return visual.readPresentation()
}

private fun JsonObject.readPresentation(): ChatCard? {
    if (get("version") != JsonPrimitive(1)) return fallback()
    val type = text("type") ?: return fallback()
    val title = text("title")?.preview() ?: "Preview"
    val sources = objects("sources").mapNotNull { it.link() }
    val card = ChatCard(title, text("caption")?.preview(), type, links = sources,
        note = parts(text("note"), text("asOf")).ifBlank { null })
    val items = objects("items")
    return when (type) {
        "image" -> card.copy(columns = listOfNotNull(picture()?.let { CardRow(it.alt, picture = it) }))
        "items" -> card.copy(columns = items.mapIndexedNotNull { i, item ->
            item.itemRow(if (get("ranked") == JsonPrimitive(true)) i + 1 else null)
        })
        "schedule" -> card.copy(columns = items.mapNotNull { item ->
            val time = listOfNotNull(item.text("start"), item.text("end")).joinToString(" – ")
            val clash = item["clash"] == JsonPrimitive(true)
            val quiet = item["quiet"] == JsonPrimitive(true)
            CardRow(item.text("title") ?: return@mapNotNull null, parts(item.text("detail"),
                if (clash) "Clash" else null, if (quiet) "Quiet" else null), parts(item.text("day"), time), clash || !quiet)
        })
        "facts" -> card.copy(status = obj("status")?.text("label"), code = obj("reference")?.field(),
            columns = (objects("stats") + items).mapNotNull { it.field() },
            links = listOfNotNull(obj("action")?.link()) + sources)
        "compare" -> card.copy(columns = compareRows(), body = text("verdict"))
        "map" -> card.copy(columns = objects("places").mapNotNull { p ->
            val name = p.text("name") ?: return@mapNotNull null
            CardRow(name, p.text("description").orEmpty(), place = p.place(name), link = p.url())
        })
        "flights" -> card.copy(columns = objects("options").mapIndexed { i, option -> option.flightRow(i + 1) })
        "booking" -> {
            val venues = listOf(this) + objects("alternatives")
            card.copy(columns = venues.mapNotNull { it.bookingRow() }, links = venues.mapNotNull { venue ->
                venue.obj("rating")?.let { rating -> rating.url()?.let { CardLink(rating.text("sourceLabel") ?: "Reviews", it) } }
            } + sources)
        }
        "seats" -> card.copy(seats = seatMap(), fields = listOfNotNull(
            text("aircraft")?.let { CardRow("Aircraft", value = it) }, text("flight")?.let { CardRow("Flight", value = it) },
            obj("coverage")?.text("description")?.let { CardRow("Coverage", detail = it) }))
        "chart" -> card.copy(chart = chart(), fields = listOfNotNull(
            text("xLabel")?.let { CardRow("X", value = it) }, text("yLabel")?.let { CardRow("Y", value = it) }))
        "apps" -> card.copy(columns = words("services").map { CardRow(fieldLabel(it), service = it) },
            links = listOf(CardLink("Open Apps", "/apps")) + sources)
        "diagram" -> card.copy(columns = diagramRows())
        "draft" -> card.copy(status = text("status")?.let(::fieldLabel), body = text("body"),
            fields = listOf("via", "from", "to", "cc", "subject", "attachments", "when").mapNotNull { key ->
                val value = if (key in listOf("to", "cc", "attachments")) words(key).joinToString(", ") else text(key)
                value?.takeIf { it.isNotBlank() }?.let { CardRow(fieldLabel(key), value = it) }
            }, links = listOfNotNull(url("open")?.let { CardLink("Open message", it) }) + sources)
        "pass" -> card.copy(body = text("body"))
        "bug-report" -> card.copy(body = text("summary"))
        "schedule-run" -> card.copy(status = text("outcome")?.let(::fieldLabel), body = listOfNotNull(text("reason"),
                "It may already have done something outside Nod, so check that before you run it again."
                    .takeIf { get("acted") == JsonPrimitive(true) }).joinToString("\n\n").ifBlank { null },
            fields = listOf("dueAt", "startedAt", "nextRunAt").mapNotNull { key ->
                localTime(key)?.let { CardRow(fieldLabel(key), value = it) }
            }, columns = objects("skipped").mapNotNull { skip ->
                val reason = skip.text("reason") ?: return@mapNotNull null
                CardRow("Skipped", skip.localTime("at").orEmpty(), fieldLabel(reason))
            })
        else -> fallback()
    }
}

private fun JsonObject.localTime(key: String) = text(key)?.let {
    runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)) }.getOrNull()
}

private fun JsonObject.place(name: String): Place? {
    val lat = number("latitude")?.takeIf { it in -90.0..90.0 } ?: return null
    val lng = number("longitude")?.takeIf { it in -180.0..180.0 } ?: return null
    return Place(name, lat, lng)
}

private fun JsonObject.route() = listOfNotNull(obj("from")?.join("place", "time", "note"),
    words("middle").joinToString(" → ").ifBlank { null }, obj("to")?.join("place", "time", "note")).joinToString(" → ")

private fun JsonObject.itemRow(rank: Int?): CardRow? {
    val title = text("title") ?: return null
    val status = obj("status")?.text("label")
    val detail = buildList {
        add(join("sub", "detail"))
        add(words("tags").joinToString(" · "))
        obj("route")?.let { route ->
            add(parts(route.route(), route.text("duration")))
            route.objects("stops").forEach { add(it.join("label", "place", "detail")) }
        }
        objects("journeys").forEach { journey ->
            add(journey.join("label", "summary"))
            journey.objects("legs").forEach { add(parts(it.text("name"), it.route(), it.join("detail", "after"))) }
        }
        addAll(objects("facts").map { it.join("label", "value") })
        text("warning")?.let { add(it) }
    }.filter { it.isNotBlank() }
    return CardRow(if (rank == null) title else "$rank. $title", detail.joinToString("\n"),
        parts(status, join("badge", "value", "valueSub")), status != null, obj("image")?.picture(),
        obj("location")?.place(title), url())
}

private fun JsonObject.compareRows() = array("columns").mapIndexedNotNull { i, column ->
    val obj = column as? JsonObject
    val label = obj?.text("label") ?: (column as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapIndexedNotNull null
    val values = objects("rows").mapNotNull { row ->
        val value = row.words("values").getOrNull(i) ?: return@mapNotNull null
        parts(row.text("label"), value, if (row["best"] == JsonPrimitive(i)) "Best" else null)
    }
    val winner = get("winner") == JsonPrimitive(i)
    CardRow(label, (listOfNotNull(obj?.text("sub")) + values).joinToString("\n"), if (winner) "Top pick" else "",
        winner, obj?.obj("image")?.picture(), link = obj?.url())
}

private fun JsonObject.airport() = parts(join("airport", "date", "time", "timeZone"), text("terminal")?.let { "Terminal $it" })

private fun JsonObject.flightRow(index: Int): CardRow {
    val details = buildList {
        text("bookingReference")?.let { add("Booking reference · $it") }
        text("baggage")?.let { add("Baggage · $it") }
        objects("journeys").forEach { journey ->
            add(journey.join("label", "duration"))
            journey.objects("segments").forEach { segment ->
                add(parts(segment.join("airline", "flightNumber", "aircraft", "cabin", "duration"),
                    segment.text("operatedBy")?.let { "Operated by $it" }))
                add(listOfNotNull(segment.obj("departure")?.airport(), segment.obj("arrival")?.airport()).joinToString(" → "))
                segment.objects("technicalStops").forEach { add(parts("Technical stop", it.join("airport", "duration", "details"))) }
                segment.obj("connectionAfter")?.let { connection ->
                    add(parts("Connection", connection.text("duration"), connection.text("airportChange")?.let { "Airport change · $it" },
                        connection.text("selfTransfer")?.let { "Self-transfer · $it" }, connection.text("details")))
                }
            }
        }
    }
    val recommended = get("recommended") == JsonPrimitive(true) && text("status") !in listOf("booked", "unknown")
    return CardRow(text("label") ?: "Flight $index", details.joinToString("\n"),
        parts(text("status")?.let(::fieldLabel), text("price"), if (recommended) "Recommended" else null), recommended, link = url())
}

private fun JsonObject.bookingRow(): CardRow? {
    val details = buildList {
        addAll(objects("facts").map { it.join("label", "value") })
        obj("rating")?.let { rating ->
            val value = rating.number("value") ?: return@let
            val scale = rating.number("scale") ?: return@let
            add(parts("${plain(value)}/${plain(scale)}", rating.text("sourceLabel"),
                rating.number("count")?.let { "${plain(it)} reviews" }, rating.text("summary")))
        }
        addAll(words("notes"))
    }
    return CardRow(text("name") ?: return null, details.joinToString("\n"), text("status")?.let(::fieldLabel).orEmpty(),
        link = url(), photos = objects("photos").mapNotNull { it.picture() })
}

private fun JsonObject.seatMap(): List<Seat> = buildList {
    val pick = obj("recommended")
    objects("sections").forEach { section ->
        val name = section.join("name", "deck")
        section.objects("rows").forEach { row ->
            row.array("groups").filterIsInstance<JsonArray>().forEach { group ->
                for (seat in group.filterIsInstance<JsonObject>()) {
                    val label = seat.text("label") ?: continue
                    val state = when (seat.text("status")) {
                        "available" -> SeatState.Open
                        "unavailable" -> SeatState.Taken
                        else -> SeatState.Unknown
                    }
                    add(Seat(label, state, seat.join("note", "price"), name, row.text("label").orEmpty(),
                        pick != null && pick.text("sectionId") == section.text("id") && pick.text("seatLabel") == label,
                        section.text("id") ?: name))
                }
            }
        }
    }
}

internal fun seatRows(seats: List<Seat>) = seats.groupBy { it.sectionId to it.row }.values.map { it.first().row to it }

private fun JsonObject.chart(): Chart? {
    val kind = text("chart")?.takeIf { it in listOf("bar", "line", "pie", "donut") } ?: return null
    val data = objects("series").take(3).mapNotNull { set ->
        val name = set.text("label") ?: return@mapNotNull null
        val points = buildMap {
            for (point in set.objects("points").take(24)) {
                val label = point.text("label") ?: continue
                val value = point.number("value")?.takeIf { it in -1e12..1e12 } ?: continue
                put(label, value)
            }
        }
        if (points.isEmpty()) null else name to points
    }
    if (data.isEmpty()) return null
    val labels = data.flatMap { it.second.keys }.distinct()
    val series = data.map { (name, points) -> ChartSeries(name, labels.map { points[it] }) }
    if (kind == "pie" || kind == "donut") {
        val values = series.singleOrNull()?.values?.filterNotNull() ?: return null
        if (values.size > 12 || values.any { it < 0 } || values.none { it > 0 }) return null
    }
    return Chart(kind, labels, series, text("unit").orEmpty())
}

private fun JsonObject.diagramRows(): List<CardRow> {
    val nodes = objects("nodes").associateBy { it.text("id") }
    val connected = mutableSetOf<String>()
    val edges = objects("edges").mapNotNull { edge ->
        val from = edge.text("from") ?: return@mapNotNull null
        val to = edge.text("to") ?: return@mapNotNull null
        val start = nodes[from]?.text("label") ?: return@mapNotNull null
        val end = nodes[to]?.text("label") ?: return@mapNotNull null
        connected += from
        connected += to
        CardRow("$start → $end", edge.text("label").orEmpty())
    }
    return edges + nodes.mapNotNull { (id, node) ->
        if (id in connected && node.text("detail") == null) return@mapNotNull null
        CardRow(node.text("label") ?: return@mapNotNull null, node.text("detail").orEmpty())
    }
}
