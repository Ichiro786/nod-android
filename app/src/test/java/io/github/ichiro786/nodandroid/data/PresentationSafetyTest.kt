package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PresentationSafetyTest {
    private val fixtures = javaClass.getResourceAsStream("/presentations-v0.11.2.json")!!.bufferedReader().use {
        wire.parseToJsonElement(it.readText()).jsonArray.map { value -> value.jsonObject }.associateBy { obj -> obj.text("type")!! }
    }

    private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
    private fun read(raw: JsonElement) = Message("m", "assistant", presentation = raw).card()

    private fun preview(raw: JsonObject): ChatCard {
        val card = checkNotNull(read(raw))
        val rows = card.columns.map { CardRow(it.label, value = it.value) }
        assertEquals(ChatCard(card.title, card.caption, columns = rows), card)
        return card
    }

    @Test fun everyFixtureLosesRichContentOnWrongVersionOrMalformedCoreField() {
        val core = mapOf(
            "image" to "artifactId", "items" to "items", "schedule" to "items", "facts" to "stats",
            "compare" to "columns", "map" to "places", "flights" to "options", "seats" to "sections",
            "booking" to "name", "chart" to "series", "apps" to "services", "diagram" to "nodes",
            "draft" to "body", "pass" to "botId", "bug-report" to "draftId", "schedule-run" to "outcome",
        )
        assertEquals(core.keys, fixtures.keys)
        for ((type, raw) in fixtures) {
            assertEquals(type, read(raw)?.type)
            assertEquals(type, read(JsonObject(raw - "sources"))?.type)
            preview(raw.with(core.getValue(type), JsonPrimitive(false)))
            preview(raw.with("version", JsonPrimitive("1")))
            preview(raw.with("version", JsonPrimitive(2)))
            preview(raw.with("type", JsonPrimitive("future")))
            preview(raw.with("title", JsonPrimitive("<script>bad</script>")))
        }
    }

    @Test fun unknownPreviewOnlyKeepsBoundedPlainLabelsAndValues() {
        val raw = wire.parseToJsonElement("""{
            "type":"future","version":1,"title":"Safe","caption":"&lt;script&gt;",
            "body":"private","action":{"url":"/apps"},"pick":{"id":"secret"},
            "items":[{"label":"Visible","value":"42","url":"https://example.com"},
                "<img>","[1,2]","```code","bad\u202etext",{"token":"secret"}]
        }""").jsonObject
        assertEquals(ChatCard("Safe", columns = listOf(CardRow("Visible", value = "42"))), preview(raw))
        assertNull(read(JsonPrimitive("x".repeat(513))))
        assertNull(read(JsonNull))
        assertNull(read(JsonArray(emptyList())))
    }

    @Test fun oversizedInputsFailBeforeBuildingRichRows() {
        val items = fixtures.getValue("items")
        val row = items.getValue("items").jsonArray.single()
        assertEquals(20, preview(items.with("items", JsonArray(List(5000) { row }))).columns.size)
        preview(items.with("items", JsonArray(List(21) { row })))
        preview(items.with("extra", JsonArray(List(50) { JsonPrimitive("x".repeat(1000)) })))
        preview(items.with("extra", JsonArray(List(70) { JsonArray(List(70) { JsonNull }) })))
        var nested: JsonElement = JsonNull
        repeat(1000) { nested = JsonArray(listOf(nested)) }
        preview(items.with("extra", nested))
        preview(items.with("sources", JsonArray(List(9) { items.getValue("sources").jsonArray.single() })))
    }

    @Test fun handoffIsExactOrInertAndReportIdsStayPrivate() {
        val pass = fixtures.getValue("pass")
        val exact = "  keep spaces\n".padEnd(8000, 'x')
        assertEquals(exact, read(pass.with("body", JsonPrimitive(exact)))?.body)
        for (body in listOf(" ", exact + "x", "hidden\u0000text", "<img src='bad'>")) {
            preview(pass.with("body", JsonPrimitive(body)))
        }
        val report = fixtures.getValue("bug-report")
        val minimal = JsonObject(report.filterKeys { it in setOf("version", "type", "draftId") })
        assertEquals(ChatCard("Bug report", type = "bug-report"), read(minimal))
        preview(report.with("summary", JsonNull))
    }

    @Test fun invalidNestedDataCannotShiftColumnsOrSilentlyDropPoints() {
        fun replace(type: String, before: String, after: String) {
            val raw = fixtures.getValue(type).toString()
            assertTrue(before in raw)
            preview(wire.parseToJsonElement(raw.replace(before, after)).jsonObject)
        }
        replace("compare", "[\"1\",\"2\"]", "[null,\"2\"]")
        replace("chart", "\"value\":9", "\"value\":\"9\"")
        replace("chart", "\"Jan\"", "\"Feb\"")
        replace("map", "37.756", "91")
        replace("seats", "null", "false")
        replace("items", "https://example.com/weather", "http://localhost/private")
        replace("image", fixtures.getValue("image").text("artifactId")!!, "https://example.com/image")
        replace("draft", "\"one@example.com\"", "null")
    }
}
