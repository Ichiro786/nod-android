package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class PresentationCardsTest {
    private fun card(json: String) = Message("m", "assistant", presentation = wire.parseToJsonElement(json)).card()

    @Test fun unknownTypesKeepTheirText() {
        val card = card("""{"type":"weather","title":"Tomorrow","caption":"Light rain",
            "items":[{"name":"Morning","value":"12°"},"Bring an umbrella"],"windKmh":14,"sourceId":"x"}""")!!
        assertEquals("Tomorrow", card.title)
        assertEquals("Light rain", card.caption)
        assertEquals(listOf("Morning", "Bring an umbrella"), card.columns.map { it.label })
        assertEquals("12°", card.columns.first().value)
        assertEquals(listOf(CardRow("Wind kmh", value = "14")), card.fields)
        // Any text at all is enough for a card; only a card with none is dropped.
        assertEquals("Only words", card("""{"type":"x","caption":"Only words"}""")!!.caption)
        assertEquals("Plain words", card("\"Plain words\"")!!.caption)
        assertNull(card("""{"type":"x","version":1}"""))
        assertNull(card("""{"type":"x","items":[true,null,{}]}"""))
        // Item fields the app doesn't know become lines; IDs never do.
        val hotel = card("""{"type":"x","items":[{"title":"Hotel","nights":3,"refundable":true,"bookingId":"z"}]}""")!!
        assertEquals("Nights · 3\nRefundable · Yes", hotel.columns.single().detail)
    }

    @Test fun newerVersionsOfKnownTypesReadGenerically() {
        val row = card("""{"version":2,"type":"items","title":"Trips",
            "items":[{"title":"Rome","sub":"3 nights","status":{"label":"Booked"}}]}""")!!.columns.single()
        assertEquals(CardRow("Rome", "3 nights", "Booked", highlight = true), row)
    }

    @Test fun barChartsReadLabelledPoints() {
        val card = card("""{"type":"chart","title":"Steps","unit":"km",
            "data":[{"label":"Mon","value":3},{"label":"Tue","value":"5"}]}""")!!
        val chart = card.chart!!
        assertFalse(chart.line)
        assertEquals(listOf("Mon", "Tue"), chart.labels)
        assertEquals(listOf(3.0, 5.0), chart.series.single().values)
        assertEquals("5 km", chart.label(5.0))
        assertEquals(listOf(CardRow("Mon", value = "3 km"), CardRow("Tue", value = "5 km")), chart.table())
        assertTrue(card.columns.isEmpty())
        assertTrue(card.fields.isEmpty())
    }

    @Test fun lineChartsReadChartJsDatasets() {
        val chart = card("""{"type":"chart","chartType":"line","title":"Spend","data":{"labels":["Oct","Nov","Dec"],
            "datasets":[{"label":"Food","data":[120.5,"$1,200",null]},{"label":"Travel","data":[10,20,30]}]}}""")!!.chart!!
        assertTrue(chart.line)
        assertEquals(listOf("Food", "Travel"), chart.series.map { it.name })
        assertEquals(listOf(120.5, 1200.0, null), chart.series.first().values)
        assertEquals("Food 120.5 · Travel 10", chart.table().first().value)
        assertEquals("Travel 30", chart.table().last().value)
        assertTrue(chart.summary().startsWith("Line chart: Oct"))
        assertEquals("$4", Chart(false, listOf("a"), emptyList(), "$").label(4.0))
        assertEquals("12%", Chart(false, listOf("a"), emptyList(), "%").label(12.0))
    }

    @Test fun chartsWithoutNumbersKeepTheirRows() {
        val card = card("""{"type":"chart","title":"Plan","items":[{"title":"Phase one"}]}""")!!
        assertNull(card.chart)
        assertEquals("Phase one", card.columns.single().label)
        assertEquals("2", chartNumber(2.0))
        assertEquals("1.01", chartNumber(1.005))
        assertEquals("-3.5", chartNumber(-3.5))
        assertEquals("1200000", chartNumber(1.2e6))
    }

    @Test fun flightsReadRouteTimesStopsAndPrice() {
        val rows = card("""{"type":"flights","title":"SFO to JFK","flights":[
            {"airline":"United","flightNumber":"UA 512","from":{"code":"SFO","time":"2026-12-20T08:05:00-08:00"},
             "to":{"code":"JFK","time":"2026-12-20T16:40:00-05:00"},"duration":"5h 35m","stops":0,"price":"$320","recommended":true},
            {"title":"Any later flight"}]}""")!!.columns
        val first = rows.first()
        assertEquals("United UA 512", first.label)
        assertTrue(first.detail.startsWith("SFO → JFK\n"))
        assertTrue("5h 35m" in first.detail && "Nonstop" in first.detail)
        // Times are each airport's local time, never the raw ISO stamp.
        assertTrue("8:05" in first.detail && ":40" in first.detail)
        assertFalse("2026-12-20T" in first.detail)
        assertEquals("$320", first.value)
        assertTrue(first.highlight)
        assertEquals(CardRow("Any later flight"), rows.last())
    }

    @Test fun bookingsShowTheirCodeFieldsPlaceAndLink() {
        val card = card("""{"type":"booking","title":"Dinner","url":"https://example.com/res/1",
            "booking":{"restaurant":"Nopa","date":"Fri, Dec 19","partySize":2,"address":"560 Divisadero St, San Francisco","confirmation":"QX7-22"}}""")!!
        assertEquals(CardRow("Confirmation", value = "QX7-22"), card.code)
        assertEquals(listOf("Restaurant", "Date", "Party size", "Address"), card.fields.map { it.label })
        assertEquals("geo:0,0?q=Nopa%2C+560+Divisadero+St%2C+San+Francisco", card.place!!.geoUri())
        assertEquals(listOf(CardLink("Open", "https://example.com/res/1")), card.links)
    }

    @Test fun passesShowTheirCodeAndFields() {
        val card = card("""{"type":"boardingPass","title":"UA 512","passenger":"Sam Lee","seat":"14C","gate":"B7","boards":"07:35","pnr":"K9LMQP"}""")!!
        assertEquals("boarding-pass", card.type)
        assertEquals(CardRow("Booking reference", value = "K9LMQP"), card.code)
        assertEquals(listOf("Passenger", "Seat", "Gate", "Boards"), card.fields.map { it.label })
        assertNull(card.place)
    }

    @Test fun seatMapsReadRowsAndStates() {
        val card = card("""{"type":"seats","title":"Pick a seat","rows":[
            {"row":"12","seats":[{"seat":"A","status":"taken"},{"seat":"B","selected":true,"price":"$25"},"C"]},
            {"row":"13","seats":["A"]}]}""")!!
        assertEquals(listOf(Seat("12A", SeatState.Taken), Seat("12B", SeatState.Picked, "$25"), Seat("12C", SeatState.Open),
            Seat("13A", SeatState.Open)), card.seats)
        assertEquals(listOf("12", "13"), seatRows(card.seats).map { it.first })
        assertEquals(listOf(CardRow("12B", "$25", highlight = true)), card.columns)
        val flat = (wire.parseToJsonElement("""{"seats":["1A","1B"],"taken":["1B"],"selected":"1A"}""") as JsonObject).seatMap()
        assertEquals(listOf(SeatState.Picked, SeatState.Taken), flat.map { it.state })
        assertEquals(listOf(""), seatRows(listOf(Seat("Window", SeatState.Open))).map { it.first })
    }

    @Test fun placesOpenInMaps() {
        val card = card("""{"type":"map","title":"Coffee nearby","query":"coffee near Mission","places":[
            {"name":"Ritual","address":"1026 Valencia St","rating":4.6,"lat":37.756,"lng":-122.421},
            {"name":"Four Barrel","address":"375 Valencia St"}]}""")!!
        val (ritual, barrel) = card.columns
        assertEquals(CardRow("Ritual", "1026 Valencia St", "4.6", place = Place("Ritual, 1026 Valencia St", 37.756, -122.421)), ritual)
        assertEquals("geo:37.756,-122.421?q=37.756,-122.421(Ritual%2C+1026+Valencia+St)", ritual.place!!.geoUri())
        assertEquals("https://www.google.com/maps/search/?api=1&query=37.756%2C-122.421", ritual.place!!.webUrl())
        assertEquals("geo:0,0?q=Four+Barrel%2C+375+Valencia+St", barrel.place!!.geoUri())
        assertEquals(Place("coffee near Mission"), card.place)
        assertTrue(card.fields.isEmpty())
        // Out-of-range coordinates fall back to the name.
        val far = card("""{"type":"places","items":[{"name":"Nowhere","lat":95,"lng":10}]}""")!!.columns.single()
        assertEquals(Place("Nowhere"), far.place)
    }

    @Test fun draftsAppsRunsAndBugReports() {
        val draft = card("""{"type":"draft","title":"Reply to Dana","to":"dana@example.com","subject":"Friday","body":"Hi Dana,\nFriday works."}""")!!
        assertEquals("Hi Dana,\nFriday works.", draft.body)
        assertEquals(listOf("To", "Subject"), draft.fields.map { it.label })

        val apps = card("""{"type":"apps","title":"Your apps","apps":[{"name":"Gmail","connected":true,"description":"Mail"},
            {"name":"Slack","status":"Needs sign-in"}]}""")!!.columns
        assertEquals(CardRow("Gmail", "Mail", "Connected", highlight = true), apps.first())
        assertEquals("Needs sign-in", apps.last().value)

        val run = card("""{"type":"schedule_run","title":"Morning brief","status":{"label":"Succeeded"},
            "startedAt":"2026-12-16T08:00:00Z","summary":"3 emails need replies","scheduleId":"s"}""")!!
        assertEquals("schedule-run", run.type)
        assertEquals("Succeeded", run.status)
        assertEquals(listOf("Started at", "Summary"), run.fields.map { it.label })
        assertFalse("2026-12-16T" in run.fields.first().value)

        val bug = card("""{"type":"bugReport","title":"Composer hides behind keyboard","severity":"High",
            "steps":["Open chat","Tap the composer"],"expected":"Composer stays above the keyboard",
            "actual":"The keyboard covers the composer and the last message bubble in the list"}""")!!
        assertEquals("High", bug.status)
        assertEquals(listOf(CardRow("Steps", "1. Open chat\n2. Tap the composer")), bug.columns)
        assertEquals(CardRow("Expected", value = "Composer stays above the keyboard"), bug.fields.first())
        assertEquals("", bug.fields.last().value)
        assertTrue(bug.fields.last().detail.startsWith("The keyboard covers"))
    }

    @Test fun diagramsBecomeTextLists() {
        val graph = card("""{"type":"diagram","title":"Flow","nodes":[{"id":"a","label":"Ask"},{"id":"b","label":"Approve"},
            {"id":"c","label":"Archive"}],"edges":[{"from":"a","to":"b","label":"needs nod"}]}""")!!
        assertEquals(listOf(CardRow("Ask → Approve", "needs nod"), CardRow("Archive")), graph.columns)

        val mermaid = card("""{"type":"diagram","title":"Flow","mermaid":"graph TD; A[Ask] -->|yes| B[Approve]; B --> C"}""")!!
        assertEquals(listOf(CardRow("Ask → Approve", "yes"), CardRow("Approve → C")), mermaid.columns)
        assertNull(mermaid.body)
        assertEquals(listOf(CardRow("Alice → Bob", "Hello")), mermaidEdges("sequenceDiagram\nAlice->>Bob: Hello"))
        assertEquals(listOf(CardRow("A → B", "maybe")), mermaidEdges("flowchart LR\nA -- maybe --> B"))

        val odd = card("""{"type":"diagram","title":"Odd","source":"just some words"}""")!!
        assertEquals("just some words", odd.body)
        assertTrue(odd.bodyMono)
    }

    @Test fun linksOnlyOpenOverHttpsOrTheServer() {
        assertTrue(linkable("https://example.com"))
        assertTrue(linkable("/settings/models"))
        assertFalse(linkable("http://example.com"))
        assertFalse(linkable("//example.com"))
        assertFalse(linkable("javascript:alert(1)"))
        val card = card("""{"type":"x","title":"Links","url":"javascript:alert(1)",
            "actions":[{"label":"Docs","url":"/settings/apps"},{"label":"Bad","url":"intent://x"}]}""")!!
        assertEquals(listOf(CardLink("Docs", "/settings/apps")), card.links)
        // A v1 facts action keeps its row when it can't be a link, and becomes a button when it can.
        val facts = card("""{"version":1,"type":"facts","title":"Order","stats":[{"label":"Total","value":"$9"}],
            "action":{"label":"Track","url":"https://example.com/t"}}""")!!
        assertEquals(listOf(CardLink("Track", "https://example.com/t")), facts.links)
        assertEquals(listOf("Total"), facts.columns.map { it.label })
    }

    @Test fun typesNormalise() {
        assertEquals("bug-report", presentationType("bugReport"))
        assertEquals("schedule-run", presentationType("schedule_run"))
        assertEquals("seat-map", presentationType("Seat Map"))
        assertEquals("", presentationType(null))
    }
}
