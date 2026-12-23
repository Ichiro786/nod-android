package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PresentationCardsTest {
    private fun card(raw: JsonElement) = Message("m", "assistant", presentation = raw).card()
    private fun card(json: String) = card(wire.parseToJsonElement(json))
    private val fixtures = javaClass.getResourceAsStream("/presentations-v0.11.2.json")!!.bufferedReader().use {
        wire.parseToJsonElement(it.readText()).jsonArray.associateBy { it.jsonObject["type"]!!.jsonPrimitive.content }
    }
    private fun visual(type: String) = card(fixtures.getValue(type))!!

    @Test fun everyHostTypeHasAReader() {
        assertEquals(16, fixtures.size)
        fixtures.keys.forEach { assertEquals(it, visual(it).type) }
        assertEquals("Harbour", visual("image").columns.single().picture?.alt)
        val items = visual("items")
        val marina = items.columns.single()
        assertTrue("Rain" in marina.detail && "Wind" in marina.detail)
        assertEquals(Place("Marina", 37.756, -122.421), marina.place)
        assertEquals("https://example.com/marina", marina.link)
        assertEquals("Station", items.links.single().label)
        assertTrue("Clash" in visual("schedule").columns.single().detail)
        assertEquals(CardLink("Details", "/tasks"), visual("facts").links.single())
        assertTrue("Refundable" in visual("compare").columns.last().detail)
        assertEquals("geo:37.756,-122.421?q=37.756,-122.421(Ritual)", visual("map").columns.single().place!!.geoUri())
        assertEquals(listOf(CardRow("Ask → Archive", "Done"), CardRow("Pause")), visual("diagram").columns)
    }

    @Test fun flightsKeepJourneysAndAirportLocalTimes() {
        val detail = visual("flights").columns.single().detail
        listOf("Outbound", "CDG", "LHR", "12:00", "12:10", "A7", "ABC123").forEach { assertTrue(it, it in detail) }
    }

    @Test fun seatsKeepSectionsAndUnknownAvailability() {
        val seats = visual("seats").seats
        assertEquals(listOf("1A","1C","1A"), seats.map { it.label })
        assertEquals(listOf("Taken", "Unknown", "Open"), seats.map { it.state.name })
        assertEquals(2, seatRows(seats).size)
        assertTrue("Window" in seats.last().detail)
        assertEquals(listOf(false, false, true), seats.map { it.recommended })
        val duplicated = fixtures.getValue("seats").toString().replace("Upper", "Main")
        assertEquals(2, seatRows(card(duplicated)!!.seats).size)
    }

    @Test fun bookingsKeepAlternativesSeparate() {
        val rows = visual("booking").columns
        assertEquals(listOf("Harbour", "City"), rows.map { it.label })
        assertTrue("42" in rows.first().detail && "8" in rows.last().detail)
        assertEquals("https://example.com/city", rows.last().link)
    }

    @Test fun sparseBarsAlignByPointLabel() {
        val chart = visual("chart").chart!!
        assertEquals(listOf("Jan", "Feb", "Mar"), chart.labels)
        assertEquals(listOf(null, 2.0, 4.0), chart.series.last().values)
        assertEquals("North £5 · South £2", chart.table()[1].value)
    }

    @Test fun pieAndDonutRequirePositiveTotalAndNonNegativeSlices() {
        fun slices(kind: String, first: String) = card("""{"version":1,"type":"chart","title":"Owners","sources":[],
            "chart":"$kind","series":[{"id":"n","label":"Share","points":[{"label":"A","value":$first},{"label":"B","value":0}]}]}""")!!.chart
        for (kind in listOf("pie","donut")) {
            assertEquals(kind, slices(kind,"1")?.kind)
            assertNull(slices(kind, "-1"))
            assertNull(slices(kind, "0"))
            assertNull(slices(kind, "\"1\""))
        }
    }

    @Test fun draftPassAndServices() {
        val draft = visual("draft")
        assertEquals("Hi\nSee you!", draft.body)
        assertEquals("one@example.com, two@example.com", draft.fields.first { it.label == "To" }.value)
        assertEquals("https://example.com/mail", draft.links.single().url)
        assertEquals("Check the dates", visual("pass").body)
        assertEquals(listOf("Gmail", "Slack"), visual("apps").columns.map { it.label })
    }

    @Test fun reportsAndRuns() {
        assertEquals("Keyboard covers chat", visual("bug-report").body)
        val run = visual("schedule-run")
        assertEquals("Failed", run.status)
        assertEquals("Model unavailable", run.body)
        assertEquals("Paused", run.columns.single().value)
        assertFalse("2026-12-16T" in run.fields.first().value)
    }

    @Test fun fallbackNeverEchoesMarkupPayloadsOrOffersActions() {
        for (title in listOf("<b>Bad</b>", "<!doctype html>", """{\"key\":1}""", "[1,2]")) {
            val unknown = card("""{"version":2,"type":"pass","title":"$title","caption":"Preview","body":"private",
                "url":"https://example.com","token":"hidden","items":[{"title":"<img>"}]}""")!!
            assertEquals("Preview", unknown.caption)
            assertFalse(unknown.title.contains("Bad") || unknown.title.contains("html") || unknown.title.contains("key") || '[' in unknown.title)
            assertTrue(unknown.links.isEmpty() && unknown.columns.isEmpty() && unknown.fields.isEmpty())
            assertNull(unknown.body)
        }
        assertNull(card("""{"type":"x","items":[true,null,{}]}"""))
        assertEquals("Plain words", card("\"Plain words\"")!!.caption)
    }

    @Test fun linksOnlyOpenOverHttpsOrOnKnownNodPages() {
        assertTrue(linkable("https://example.com"))
        assertTrue(linkable("/settings/models"))
        for (url in listOf("http://example.com", "//example.com", "javascript:alert(1)", "https://a:b@example.com",
            "/api/vault", "/\\example.com", "https://")) assertFalse(url, linkable(url))
    }
}
