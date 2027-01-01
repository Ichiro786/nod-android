package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.net.URLDecoder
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
    val valid: Boolean get() = (lat == null && lng == null && query.isNotBlank()) ||
        (lat != null && lng != null && lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0)
    private val point get() = if (lat != null && lng != null && lat.isFinite() && lng.isFinite() &&
        lat in -90.0..90.0 && lng in -180.0..180.0) "${plain(lat)},${plain(lng)}" else null
    private val label get() = query.trim().take(120)
    fun geoUri() = point?.let { p -> "geo:$p?q=$p" + if (label.isBlank()) "" else "(${encode(label)})" }
        ?: "geo:0,0?q=${encode(label)}"
    fun webUrl() = "https://www.google.com/maps/search/?api=1&query=${encode(point ?: label)}"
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

private val appPages = setOf("/", "/tasks", "/apps", "/channels", "/usage", "/vault", "/artifacts", "/settings",
    "/settings/notifications", "/settings/models", "/settings/voice", "/settings/memory",
    "/settings/computer-use", "/settings/privacy", "/settings/server")

internal fun appPagePath(raw: String): String? {
    val path = raw.trim()
    return when {
        path == "/trust" -> "/usage"
        path == "/memory" -> "/settings/memory"
        path.startsWith("/prepared/") && artifactId.matches(path.removePrefix("/prepared/")) -> path
        path in appPages -> path
        else -> null
    }
}

internal fun phoneAppRoute(raw: String): Boolean = appPagePath(raw) != null

private val urlControlChars = Regex("""[\u0000-\u0020\u007F\\]""")
private val blockedHostPattern = Regex("""^(?:auth|login|accounts)\.""")
private val blockedHosts = setOf("connect.composio.dev", "app.composio.dev")
private val blockedHostSuffixes = listOf(".localhost", ".local", ".internal", ".home.arpa", ".lan", ".test", ".invalid", ".example")
private val blockedExactHosts = setOf("localhost", "local", "internal", "test", "invalid", "example")
private val actionSensitivePath = Regex(
    """(?i)(?:^|[/#])(?:vault|credentials|credential-requests|payments|payment-requests|approvals?|consent|reset|auth|oauth|authorize|login|signin|reset-password|password-reset|invite|invitation|unsubscribe|logout|signout)(?:$|[/\?#])|/api/artifacts(?:/|$)"""
)
private val previewSensitivePath = Regex(
    """(?i)(?:^|[/#])(?:vault|credentials|credential-requests|payments|payment-requests|approvals?|consent|reset|auth|oauth|authorize|login|signin|reset-password|password-reset|invite|invitation|unsubscribe|logout|signout|confirm|verify|activate)(?:$|[/\?#])|/api/artifacts(?:/|$)"""
)
private val embeddedSecretParam = Regex(
    """(?i)(?:access[_-]?token|refresh[_-]?token|password|secret|session|authorization|api[_-]?key)="""
)
private val actionSensitiveParam = Regex(
    """(?i)(?:token|secret|password|passcode|credential|signature|session|authorization|(?:^|[_-])(?:key|auth|sig|jwt|state|nonce|grant|challenge)(?:$|[_-]))"""
)
private val previewSensitiveParam = Regex(
    """(?i)(?:token|secret|password|passcode|credential|signature|session|authorization|(?:^|[_-])(?:key|code|auth|sig|jwt|state|nonce|grant|ticket|challenge)(?:$|[_-]))"""
)
private val longToken = Regex("""^[A-Za-z0-9_-]{40,}$""")
private val longSegment = Regex("""^[A-Za-z0-9_-]{64,}$""")
private val jwtLike = Regex("""^eyJ[A-Za-z0-9_-]*\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*$""")
private val sensitiveHash = Regex("""(?i)=|token|secret|password|passcode|credential|signature|session|auth""")
private val hashSplit = Regex("""[/?&#=]""")
private val dottedNumeric = Regex("""^[0-9.]+$""")
private val serviceSlug = Regex("""^[a-z][a-z0-9_]{0,79}$""")

private fun isPublicIpv4(address: String): Boolean {
    val parts = address.split('.')
    if (parts.size != 4) return false
    if (parts.any { it.isEmpty() || it.length > 3 || (it.length > 1 && it.startsWith('0')) || !it.all(Char::isDigit) }) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    if (octets.any { it !in 0..255 }) return false
    val (a, b, c) = octets
    return !(
        a == 0 || a == 10 || a == 127 || a >= 224 ||
            (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && ((b == 0 && (c == 0 || c == 2)) || b == 168 || (b == 88 && c == 99))) ||
            (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) ||
            (a == 203 && b == 0 && c == 113)
        )
}

private fun parseIpv6Groups(raw: String): IntArray? {
    val cleaned = raw.removePrefix("[").removeSuffix("]").lowercase()
    if (cleaned.isEmpty() || '%' in cleaned) return null
    val halves = cleaned.split("::")
    if (halves.size > 2) return null
    fun parseSide(side: String, allowIpv4: Boolean): List<Int>? {
        if (side.isEmpty()) return emptyList()
        val tokens = side.split(':')
        val out = mutableListOf<Int>()
        tokens.forEachIndexed { index, token ->
            if (token.isEmpty()) return null
            if ('.' in token) {
                if (!allowIpv4 || index != tokens.lastIndex) return null
                val parts = token.split('.')
                if (parts.size != 4 || parts.any { it.isEmpty() || (it.length > 1 && it.startsWith('0')) || !it.all(Char::isDigit) }) return null
                val o = parts.map { it.toIntOrNull()?.takeIf { v -> v in 0..255 } ?: return null }
                out += (o[0] shl 8) or o[1]
                out += (o[2] shl 8) or o[3]
            } else {
                if (token.length > 4) return null
                out += token.toIntOrNull(16)?.takeIf { it in 0..0xFFFF } ?: return null
            }
        }
        return out
    }
    val left = parseSide(halves[0], halves.size == 1) ?: return null
    if (halves.size == 1) return if (left.size == 8) left.toIntArray() else null
    val right = parseSide(halves[1], true) ?: return null
    val missing = 8 - left.size - right.size
    if (missing < 1) return null
    return (left + List(missing) { 0 } + right).toIntArray()
}

private fun isPublicIpv6(rawHost: String): Boolean {
    val g = parseIpv6Groups(rawHost) ?: return false
    val mapped = (0..4).all { g[it] == 0 } && g[5] == 0xFFFF
    val nat64 = g[0] == 0x0064 && g[1] == 0xFF9B && (2..5).all { g[it] == 0 }
    if (mapped || nat64) {
        val ipv4 = "${g[6] ushr 8}.${g[6] and 0xFF}.${g[7] ushr 8}.${g[7] and 0xFF}"
        return isPublicIpv4(ipv4)
    }
    if (g[0] !in 0x2000..0x3FFF) return false
    if (g[0] == 0x2002) return false
    if (g[0] == 0x2001 && (g[1] == 0x0000 || g[1] == 0x0DB8 || (g[1] == 0x0002 && g[2] == 0x0000) ||
            (g[1] and 0xFFF0) == 0x0010 || (g[1] and 0xFFF0) == 0x0020)) return false
    if (g[0] == 0x3FFF && (g[1] and 0xF000) == 0x0000) return false
    return true
}

private fun percentDecode(raw: String): String? =
    runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrNull()

private fun hasSensitiveQuery(rawQuery: String, sensitive: Regex): Boolean {
    for (entry in rawQuery.split('&')) {
        if (entry.isEmpty()) continue
        val keyRaw = entry.substringBefore('=')
        val valueRaw = if ('=' in entry) entry.substringAfter('=') else ""
        val key = runCatching { URLDecoder.decode(keyRaw, "UTF-8") }.getOrNull() ?: return true
        val value = runCatching { URLDecoder.decode(valueRaw, "UTF-8") }.getOrNull() ?: return true
        if (sensitive.containsMatchIn(key) || longToken.matches(value) || jwtLike.matches(value)) return true
    }
    return false
}

private fun safePublicHttps(raw: String, preview: Boolean): String? {
    val value = raw.trim()
    if (value.isEmpty() || value.length > 2048 || urlControlChars.containsMatchIn(value)) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null) return null
    if (uri.rawAuthority?.endsWith(':') == true || (uri.port != -1 && uri.port != 443)) return null
    val host = uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
    if (host.startsWith('[') || ':' in host) {
        if (!isPublicIpv6(host)) return null
    } else if (dottedNumeric.matches(host)) {
        if (!isPublicIpv4(host)) return null
    } else {
        if (!host.contains('.') || host in blockedExactHosts ||
            blockedHostSuffixes.any { host.endsWith(it) } ||
            host in blockedHosts || blockedHostPattern.containsMatchIn(host)) return null
    }
    val rawPath = uri.rawPath.orEmpty()
    val rawQuery = uri.rawQuery
    val rawHash = uri.rawFragment
    val decodedPath = percentDecode(rawPath) ?: return null
    val decodedHash = rawHash?.let(::percentDecode) ?: if (rawHash != null) return null else ""
    val decodedCombined = decodedPath + (if (rawHash != null) "#$decodedHash" else "")
    if (decodedCombined.any { it.code < 0x20 || it.code == 0x7F }) return null
    val pathRegex = if (preview) previewSensitivePath else actionSensitivePath
    val paramRegex = if (preview) previewSensitiveParam else actionSensitiveParam
    if (pathRegex.containsMatchIn(decodedCombined) || embeddedSecretParam.containsMatchIn(decodedCombined)) return null
    if (decodedPath.split('/').any { longSegment.matches(it) || jwtLike.matches(it) }) return null
    if (rawQuery != null && hasSensitiveQuery(rawQuery, paramRegex)) return null
    if (rawHash != null) {
        if (decodedHash.split(hashSplit).any { longSegment.matches(it) || jwtLike.matches(it) }) return null
        val hashQueryIndex = rawHash.indexOf('?')
        if (hashQueryIndex >= 0 && hasSensitiveQuery(rawHash.substring(hashQueryIndex + 1), paramRegex)) return null
        if ('=' in rawHash && hasSensitiveQuery(rawHash, paramRegex)) return null
        if (preview) return value.substringBefore('#').takeIf { it.isNotEmpty() }
        if (sensitiveHash.containsMatchIn(decodedHash)) return value.substringBefore('#')
    }
    return value
}

internal fun previewableCardUrl(raw: String): String? = safePublicHttps(raw, preview = true)
internal fun actionCardUrl(raw: String): String? = appPagePath(raw) ?: safePublicHttps(raw, preview = false)
internal fun linkable(url: String): Boolean = actionCardUrl(url) != null

private fun JsonObject.url(key: String = "url") = text(key)?.let(::previewableCardUrl)
private fun JsonObject.actionUrl(key: String = "url") = text(key)?.let(::actionCardUrl)
private fun JsonObject.link(action: Boolean = false) = (if (action) actionUrl() else url())?.let {
    CardLink(text("label")?.preview() ?: "Details", it)
}

private val markup = Regex("""<\s*[!/?a-zA-Z]|&lt;\s*[!/?a-zA-Z]""", RegexOption.IGNORE_CASE)
private val unsafeText = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F\u202A-\u202E\u2066-\u2069]""")
private fun String.preview() = takeIf { it.length <= 512 && !unsafeText.containsMatchIn(it) }?.trim()?.takeIf {
    it.isNotEmpty() && !markup.containsMatchIn(it) && !it.startsWith('{') && !it.startsWith('[') && !it.startsWith("```")
}

// Bound the whole tree before filtering arrays, joining nested rows or building UI models.
// Reject rather than truncate: a partial comparison, chart or handoff can change meaning.
private fun JsonObject.withinCardBudget(): Boolean {
    var nodes = 4096
    var chars = 48_000
    fun fits(value: JsonElement, depth: Int, key: String): Boolean {
        if (depth > 10 || --nodes < 0) return false
        return when (value) {
            is JsonObject -> value.size <= 64 && value.all { (name, child) ->
                name.length <= 64 && (name != "artifactId" || value.text(name)?.matches(artifactId) == true) &&
                    fits(child, depth + 1, name)
            }
            is JsonArray -> value.size <= 100 && value.all { fits(it, depth + 1, key) }
            is JsonPrimitive -> {
                val limit = when (key) {
                    "body" -> 8000
                    "title", "label", "name", "unit" -> 160
                    "caption" -> 512
                    else -> 2048
                }
                val text = value.content
                chars -= text.length
                chars >= 0 && text.length <= limit && !unsafeText.containsMatchIn(text) && !markup.containsMatchIn(text)
            }
        }
    }
    return fits(this, 0, "")
}

private fun JsonObject.hasRows(key: String, max: Int, valid: (JsonObject) -> Boolean): Boolean {
    val rows = array(key)
    return rows.size in 1..max && rows.all { it is JsonObject && valid(it) }
}

private fun JsonObject.hasText(key: String) = !text(key).isNullOrBlank()

// Unknown cards only get inert, human-readable content. Never enumerate arbitrary fields or offer actions.
private fun JsonObject.fallback(): ChatCard? {
    val title = text("title")?.preview()
    val caption = text("caption")?.preview() ?: text("text")?.preview() ?: text("fallback")?.preview()
    val rows = array("items").take(20).mapNotNull { item ->
        val obj = item as? JsonObject
        val label = obj?.text("title") ?: obj?.text("label") ?: (item as? JsonPrimitive)?.takeIf { it.isString }?.content
        label?.preview()?.let { CardRow(it, value = obj?.text("value")?.preview().orEmpty()) }
    }
    if (title == null && caption == null && rows.isEmpty() && "title" !in this) return null
    return ChatCard(title ?: "Preview", caption, columns = rows)
}

internal fun Message.card(): ChatCard? {
    if (role != "assistant") return null
    val visual = presentation as? JsonObject ?: return (presentation as? JsonPrimitive)?.takeIf { it.isString }
        ?.content?.preview()?.let { ChatCard("Preview", it) }
    return visual.readPresentation()
}

private fun JsonObject.readPresentation(): ChatCard? {
    if (get("version") != JsonPrimitive(1)) return fallback()
    val type = text("type") ?: return fallback()
    if (!withinCardBudget()) return fallback()
    // Older hosts can send a draft reference without a title or summary.
    val legacyReport = type == "bug-report" && keys == setOf("type", "version", "draftId")
    val title = text("title")?.preview() ?: if (legacyReport) "Bug report" else return fallback()
    if ("caption" in this && text("caption") == null) return fallback()
    if ("sources" in this && this["sources"] !is JsonArray) return fallback()
    if (array("sources").size > 8) return fallback()
    val sources = array("sources").map { source ->
        if (source !is JsonObject || !source.hasText("label")) return fallback()
        source.link() ?: return fallback()
    }
    val card = ChatCard(title, text("caption")?.preview(), type, links = sources,
        note = parts(text("note"), text("asOf")).ifBlank { null })
    val items = objects("items")
    val valid = when (type) {
        "image" -> picture() != null
        "items", "schedule" -> hasRows("items", if (type == "items") 20 else 24) { it.hasText("title") }
        "facts" -> listOf("items", "stats").all { key ->
            key !in this || (this[key] as? JsonArray)?.isEmpty() == true ||
                hasRows(key, if (key == "stats") 4 else 20) { it.hasText("label") && it.hasText("value") }
        } && (items.isNotEmpty() || array("stats").isNotEmpty() || obj("reference")?.field() != null || obj("status")?.hasText("label") == true)
        "compare" -> {
            val columns = array("columns")
            columns.size in 1..4 && columns.all {
                (it is JsonObject && it.hasText("label")) || (it is JsonPrimitive && it.isString && it.content.isNotBlank())
            } && hasRows("rows", 40) { it.array("values").size == columns.size && it.words("values").size == columns.size }
        }
        "map" -> hasRows("places", 12) { it.hasText("name") && it.place("") != null }
        "flights" -> hasRows("options", 8) { option ->
            option.hasRows("journeys", 16) { it.hasRows("segments", 16) { segment ->
                segment.obj("departure") != null && segment.obj("arrival") != null
            } }
        }
        "booking" -> hasText("name") && array("alternatives").size <= 3
        "seats" -> hasRows("sections", 8) { it.hasRows("rows", 60) { row -> row.array("groups").isNotEmpty() } }
        "chart" -> true // Validated by chart() below.
        "apps" -> words("services").any(serviceSlug::matches)
        "diagram" -> hasRows("nodes", 20) { it.hasText("id") && it.hasText("label") } && array("edges").size <= 32
        "draft" -> hasText("body") && listOf("to", "cc", "attachments").all { key ->
            key !in this || this[key] is JsonArray && words(key).size == array(key).size
        }
        "pass" -> text("title").orEmpty().length <= 120 && hasText("body") && text("botId")?.matches(artifactId) == true
        "bug-report" -> (legacyReport || hasText("summary")) && text("draftId")?.matches(artifactId) == true
        "schedule-run" -> hasText("outcome") && ("acted" !in this || this["acted"] in listOf(JsonPrimitive(true), JsonPrimitive(false)))
        else -> false
    }
    if (!valid) return fallback()
    return when (type) {
        "image" -> card.copy(columns = listOfNotNull(picture()?.let { CardRow(it.alt, picture = it) }))
        "items" -> card.copy(columns = items.take(20).mapIndexedNotNull { i, item ->
            item.itemRow(if (get("ranked") == JsonPrimitive(true)) i + 1 else null)
        })
        "schedule" -> card.copy(columns = items.take(24).mapNotNull { item ->
            val time = listOfNotNull(item.text("start"), item.text("end")).joinToString(" – ")
            val clash = item["clash"] == JsonPrimitive(true)
            val quiet = item["quiet"] == JsonPrimitive(true)
            CardRow(item.text("title") ?: return@mapNotNull null, parts(item.text("detail"),
                if (clash) "Clash" else null, if (quiet) "Quiet" else null), parts(item.text("day"), time), clash || !quiet)
        })
        "facts" -> card.copy(status = obj("status")?.text("label"), code = obj("reference")?.field(),
            columns = (objects("stats").take(4) + items.take(20)).mapNotNull { it.field() },
            links = listOfNotNull(obj("action")?.link(action = true)) + sources)
        "compare" -> card.copy(columns = compareRows(), body = text("verdict"))
        "map" -> card.copy(columns = objects("places").take(12).mapNotNull { p ->
            val name = p.text("name") ?: return@mapNotNull null
            CardRow(name, p.text("description").orEmpty(), place = p.place(name), link = p.url())
        })
        "flights" -> card.copy(columns = objects("options").take(8).mapIndexed { i, option -> option.flightRow(i + 1) })
        "booking" -> {
            val venues = listOf(this) + objects("alternatives").take(3)
            card.copy(columns = venues.mapNotNull { it.bookingRow() }, links = venues.mapNotNull { venue ->
                venue.obj("rating")?.let { rating -> rating.url()?.let { CardLink(rating.text("sourceLabel")?.preview() ?: "Reviews", it) } }
            } + sources)
        }
        "seats" -> card.copy(seats = seatMap()?.takeIf { it.isNotEmpty() } ?: return fallback(), fields = listOfNotNull(
            text("aircraft")?.let { CardRow("Aircraft", value = it) }, text("flight")?.let { CardRow("Flight", value = it) },
            obj("coverage")?.text("description")?.let { CardRow("Coverage", detail = it) }))
        "chart" -> card.copy(chart = chart() ?: return fallback(), fields = listOfNotNull(
            text("xLabel")?.let { CardRow("X", value = it) }, text("yLabel")?.let { CardRow("Y", value = it) }))
        "apps" -> card.copy(columns = words("services").filter(serviceSlug::matches).distinct().take(3).map { CardRow(fieldLabel(it), service = it) },
            links = listOf(CardLink("Open Apps", "/apps")) + sources)
        "diagram" -> card.copy(columns = diagramRows())
        "draft" -> card.copy(
            status = text("status")?.let { if (it == "draft") "Draft · not sent" else fieldLabel(it) },
            body = text("body"),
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
            } + listOfNotNull(
                text("timeZone")?.let { CardRow("Schedule time zone", value = it) },
                text("code")?.let { CardRow("Code", value = it) },
            ), links = listOfNotNull(when (text("link")) {
                "server" -> CardLink("Server settings", "/settings/server")
                "models" -> CardLink("Review models", "/settings/models")
                "usage" -> CardLink("Review usage", "/usage")
                else -> null
            }) + sources, columns = objects("skipped").take(100).mapNotNull { skip ->
                val reason = skip.text("reason") ?: return@mapNotNull null
                val label = when (reason) {
                    "stopped" -> "Skipped while Nod was off or computer was asleep"
                    "paused" -> "Paused"
                    "instruction" -> "Skipped because the saved instruction was incomplete"
                    else -> fieldLabel(reason)
                }
                CardRow("Skipped", skip.localTime("at").orEmpty(), label)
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

private fun JsonObject.compareRows() = array("columns").take(4).mapIndexedNotNull { i, column ->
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
            val value = rating.number("value")?.takeIf { it in 0.0..100.0 } ?: return@let
            val scale = rating.number("scale")?.takeIf { it > 0.0 && it <= 100.0 && value <= it } ?: return@let
            add(parts("${plain(value)}/${plain(scale)}", rating.text("sourceLabel"),
                rating.number("count")?.let { "${plain(it)} reviews" }, rating.text("summary")))
        }
        addAll(words("notes"))
    }
    return CardRow(text("name") ?: return null, details.joinToString("\n"), text("status")?.let(::fieldLabel).orEmpty(),
        link = url(), photos = objects("photos").take(4).mapNotNull { it.picture() })
}

private fun JsonObject.seatMap(): List<Seat>? = buildList {
    val pick = obj("recommended")
    var rowCount = 0
    objects("sections").take(8).forEach { section ->
        val name = section.join("name", "deck")
        section.objects("rows").forEach { row ->
            if (rowCount >= 60) return null
            rowCount++
            var width = 0
            row.array("groups").forEach { group ->
                if (group !is JsonArray) return null
                width += group.size
                if (width > 24) return null
                for (seat in group) {
                    if (seat is JsonNull) continue
                    if (seat !is JsonObject || size >= 600) return null
                    val label = seat.text("label")?.takeIf { it.isNotBlank() } ?: return null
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
    if (!hasRows("series", 3) { it.hasText("label") && it.hasRows("points", 24) { p -> p.hasText("label") } }) return null
    val data = objects("series").map { set ->
        val name = set.text("label") ?: return null
        val points = buildMap<String, Double> {
            for (point in set.objects("points").take(24)) {
                val label = point.text("label") ?: return null
                val value = point.number("value")?.takeIf { it in -1e12..1e12 } ?: return null
                if (label in this) return null
                put(label, value)
            }
        }
        name to points
    }
    val labels = data.flatMap { it.second.keys }.distinct()
    val series = data.map { (name, points) -> ChartSeries(name, labels.map { points[it] }) }
    if (kind == "pie" || kind == "donut") {
        val values = series.singleOrNull()?.values?.filterNotNull() ?: return null
        if (values.size > 12 || values.any { it < 0 } || values.none { it > 0 }) return null
    }
    return Chart(kind, labels, series, text("unit").orEmpty())
}

private fun JsonObject.diagramRows(): List<CardRow> {
    val nodes = objects("nodes").take(20).associateBy { it.text("id") }
    val connected = mutableSetOf<String>()
    val edges = objects("edges").take(32).mapNotNull { edge ->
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
