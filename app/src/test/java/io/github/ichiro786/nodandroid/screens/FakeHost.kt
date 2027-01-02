package io.github.ichiro786.nodandroid.screens

import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer

/**
 * A scripted Nod host. It answers the client's real requests in place of the network, using fixtures shaped like the
 * host's contracts (src/shared/contracts.ts), so screens run through the production repositories and parsers.
 */
internal class FakeHost : Interceptor {
    val requests = CopyOnWriteArrayList<Pair<String, String>>()
    private val events = LinkedBlockingQueue<String>()
    var messages = Fixtures.messages()
    var turns = "[]"
    var activity = "[]"
    /** Paths answered with this status instead of a fixture. */
    val failing = mutableMapOf<String, Int>()
    var failureText = "Unavailable"
    var overrides = mutableMapOf<String, String>()
    var audioResponseGate: java.util.concurrent.CountDownLatch? = null
    /** Holds requests for paths matching the first value until the latch opens. */
    @Volatile var gate: Pair<Regex, java.util.concurrent.CountDownLatch>? = null

    /** Paths that answer with a picture instead of JSON. */
    val pictures = mutableMapOf<String, ByteArray>()

    fun emit(event: String) { events.put(event) }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath.removePrefix("/api/")
        val sent = request.body?.let { body -> Buffer().also(body::writeTo).readUtf8() }.orEmpty()
        requests += "${request.method} $path" to sent
        if (path == "messages/audio") audioResponseGate?.await(20, TimeUnit.SECONDS)
        gate?.let { (match, latch) -> if (path.matches(match)) latch.await(20, TimeUnit.SECONDS) }
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        if (path == "events") return builder.code(200).message("OK").body(stream()).build()
        pictures[path]?.let { return builder.code(200).message("OK").body(it.toResponseBody("image/png".toMediaType())).build() }
        val failure = failing.entries.firstOrNull { path.matches(Regex(it.key)) }?.value
        // As the host does: a confirmed stop cancels the running turns before it answers.
        if (path == "thread/stop" && failure == null) turns = turns.replace("\"running\"", "\"cancelled\"")
        val body = if (failure != null) """{"error":"$failureText"}""" else overrides[path] ?: answer(path)
        return builder.code(failure ?: if (body == null) 404 else 200).message("Answer")
            .body((body ?: """{"error":"Not found"}""").toResponseBody("application/json".toMediaType())).build()
    }

    private fun answer(path: String): String? = when {
        path == "session" -> """{"user":{"name":"Owner"},"settings":{"usageData":false,"traces":false}}"""
        path == "state" -> Fixtures.state(messages, turns, activity)
        path == "tasks" -> Fixtures.tasks
        path == "schedules" -> Fixtures.schedules
        path == "schedule-runs" -> Fixtures.runs
        path == "models" || path.startsWith("models/") -> Fixtures.models
        path == "apps" -> Fixtures.apps
        path == "apps/catalog" -> Fixtures.catalog
        path == "channel-settings" -> Fixtures.channels
        path == "artifacts" -> Fixtures.artifacts
        path == "memory" -> Fixtures.memory
        path == "vault" -> Fixtures.vault
        path == "vault/activity" -> Fixtures.vaultActivity
        path == "vault/${uuid(83)}/details" -> """{"kind":"card","id":"${uuid(83)}","label":"Everyday card","brand":"Visa","last4":"4242","expiryMonth":1,"expiryYear":2020,"updatedAt":"${Fixtures.ago(60)}","cardholder":"Sam Example"}"""
        path.matches(Regex("vault/[^/]+/details")) -> """{"kind":"login","id":"${uuid(81)}","label":"parksidedental.com","origin":"https://parksidedental.com","usernameHint":"s•••","username":"sam@example.com","hasPassword":true,"hasAuthenticator":true,"updatedAt":"2024-01-05T10:00:00Z"}"""
        path == "local-files/keep-out" -> """{"available":true,"paths":["/Users/sam/Taxes"]}"""
        path.matches(Regex("trust/entries/[^/]+/steps.*")) -> """{"steps":[{"at":"${Fixtures.ago(44)}","kind":"model","title":"Planned the reply","costUsd":0.02},{"at":"${Fixtures.ago(44)}","kind":"action","title":"Posted to #pricing"}],"total":2}"""
        path == "trust" -> Fixtures.trust
        path == "usage/work" -> """{"tasks":{"${uuid(32)}":{"agentUsd":0.21,"otherUsd":0}}}"""
        path == "browser" -> """{"currentBrowser":null}"""
        path == "schedules/ideas" -> """{"ideas":[{"title":"Track Ostseewind booking confirmation","when":"when mail arrives","app":"Gmail"},{"title":"Water the plants reminder","when":"every Saturday"}]}"""
        path == "preferences" -> """{"locale":"en","timeZone":"UTC","rules":"Ask before anything is sent or paid","quietStart":"22:00","quietEnd":"07:00"}"""
        path == "speech" -> """{"transcription":true,"synthesis":true,"voices":[]}"""
        path == "privacy" -> "{}"
        path.startsWith("messages") || path.startsWith("thread") -> "{}"
        path.startsWith("bots/") -> """{"messages":[],"hasMore":false}"""
        path.matches(Regex("tasks/[^/]+")) -> Fixtures.taskRecord
        path.endsWith("/commands") -> """{"commands":[]}"""
        else -> null
    }

    private fun stream() = object : ResponseBody() {
        override fun contentType() = "text/event-stream".toMediaType()
        override fun contentLength() = -1L
        override fun source() = object : Source {
            private val pending = Buffer().writeUtf8(": open\n\n")
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (pending.size == 0L) {
                    val next = events.poll(1, TimeUnit.SECONDS)
                    pending.writeUtf8(if (next == null) ": ping\n\n" else "data: $next\n\n")
                }
                return pending.read(sink, byteCount)
            }
            override fun timeout() = Timeout.NONE
            override fun close() {}
        }.buffer()
    }
}

internal fun uuid(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

internal object Fixtures {
    /** The two failures from the owner's recording, as the host's thread.ts writes them. */
    val accessDenied = "I couldn't finish this. The model request failed: openai / gpt-6-luna: OpenAI API error (403): 403 " +
        "{\"detail\":{\"error_code\":\"access_denied\"}} (HTTP 403) [request phase: response] Your Anthropic · Work connection " +
        "is also set up: you can switch to it in Settings > Models.\n\n[Change the model or check its connection in Settings > Models](/settings/models)."
    val usageLimit = "I couldn't finish this. The model request failed: openai / gpt-6-luna: The ChatGPT user has reached their " +
        "Subscription Sharing usage limit. Ask the user to try again after their usage limit resets or use an API key instead. " +
        "(HTTP 200) [request phase: stream] Your Anthropic · Work connection is also set up: you can switch to it in Settings > Models." +
        "\n\n[Change the model or check its connection in Settings > Models](/settings/models)."

    /** A turn that ended with [text], posted by the host as a `model-failure:` message. */
    fun failed(n: Int, text: String, minutes: Long, turn: Int = n + 500, stream: String = "model-failure") = reply(n,
        kotlinx.serialization.json.JsonPrimitive(text).toString().drop(1).dropLast(1), minutes,
        ""","turnId":"${uuid(turn)}","streamId":"$stream:${uuid(turn)}"""")
    fun turn(n: Int, status: String, minutes: Long = 0, error: String? = null, createdAt: String = ago(minutes)) =
        """{"id":"${uuid(n)}","status":"$status","source":"user","createdAt":"$createdAt"${error?.let { ""","error":${kotlinx.serialization.json.JsonPrimitive(it)}""" }.orEmpty()}}"""

    private val now: Instant = Instant.now().truncatedTo(ChronoUnit.SECONDS)
    fun ago(minutes: Long): String = now.minus(minutes, ChronoUnit.MINUTES).toString()

    fun user(n: Int, text: String, minutes: Long, extra: String = "") =
        """{"id":"${uuid(n)}","role":"user","text":"$text","createdAt":"${ago(minutes)}"$extra}"""
    fun reply(n: Int, text: String, minutes: Long, extra: String = "") =
        """{"id":"${uuid(n)}","role":"assistant","text":"$text","createdAt":"${ago(minutes)}"$extra}"""

    fun messages(): List<String> = listOf(
        user(1, "Morning! What needs me today?", 64),
        reply(2, "Two things need you, and the rest is on track.\\n\\n- **Brightline invoice** is 6 days late\\n- **Dana** asked about 2027 pricing", 63,
            ""","reactions":[{"actor":"user","reaction":"👍"}],"reaction":"👍""""),
        user(3, "Find a dentist for Saturday that takes my insurance", 41),
        reply(4, "On it. I’ll check clinics nearby and hold the best time.", 40),
        reply(5, "Parkside Dental has 9:30 open and takes your plan. Lakeview is full until noon, so Parkside is the better fit.", 22),
        user(6, "9:30 is perfect, thank you", 21),
        reply(7, "Booked for 9:30. I added it to your calendar with the address.", 20,
            ""","reactions":[{"actor":"user","reaction":"❤️"}],"reaction":"❤️""""),
        user(8, "Can you answer Dana on Slack about pricing? Use the 2027 sheet.", 2),
        reply(9, "On it. I’ll pull the numbers and show you the reply before it goes.", 1),
    )

    val approval = reply(20, "", 0, ""","approval":{"id":"${uuid(90)}","state":"pending","title":"Reply in thread","app":"Slack","slug":"slack","fields":[{"label":"Channel","value":"#pricing"}],"body":"Hi Dana, the 2027 Team plan is ${'$'}24 a seat per month, or ${'$'}20 billed yearly.","cardQuestion":"Reply to Dana on Slack?"}""")

    fun state(messages: List<String>, turns: String, activity: String) = """{"threadId":"${uuid(70)}","messages":[${messages.joinToString(",")}],
        "turns":$turns,"activity":$activity,"hasEarlierMessages":false,"bots":[
        {"id":"${uuid(51)}","name":"Scout","job":"Research and price watching","status":"working"},
        {"id":"${uuid(52)}","name":"Ledger","job":"Invoices and receipts","status":"needs_you"},
        {"id":"${uuid(53)}","name":"Poppy","job":"Family calendar","status":"idle"}]}"""

    private fun task(n: Int, title: String, status: String, now: String, minutes: Long) =
        """{"id":"${uuid(n)}","title":"$title","status":"$status","now":"$now","createdAt":"${ago(minutes + 30)}","updatedAt":"${ago(minutes)}"}"""
    val tasks = listOf(
        task(31, "Chase the Brightline invoice", "needs_you", "Reminder drafted, due today", 4),
        task(32, "Book the dentist for Saturday", "working", "3 clinics · step 4 of 7", 6),
        task(33, "Prep the Harbor Health call", "working", "Reading recent mail", 9),
        task(34, "Renew the parking permit", "cancelled", "You stopped this task.", 50),
        task(35, "Compare standing desks", "done", "Three picks under budget", 90),
    ).joinToString(",", "[", "]")
    val taskRecord = """{"task":{"id":"${uuid(32)}","title":"Book the dentist for Saturday","status":"working","now":"Compare times with your calendar",
        "createdAt":"${ago(36)}","updatedAt":"${ago(6)}","steps":["Find clinics open on Saturdays","Check which take your insurance","Read Saturday times","Compare times with your calendar","Pick a time with you","Book after your nod"],"stepIndex":3},
        "events":[{"id":"e1","type":"step","summary":"Three clinics near you open on Saturdays","createdAt":"${ago(20)}"},
        {"id":"e2","type":"tool_complete","summary":"Read a page","site":"smiles-on-main.com","createdAt":"${ago(12)}"},
        {"id":"e3","type":"tool_complete","summary":"Read a page","site":"parksidedental.com","createdAt":"${ago(8)}"}]}"""
    val browsing = """{"currentBrowser":{"browserId":"b1","title":"Book the dentist for Saturday","status":"running","lastActivityAt":"${ago(0)}"}}"""

    private fun schedule(n: Int, title: String, cron: String, usd: Double) =
        """{"id":"${uuid(n)}","title":"$title","enabled":true,"nextRun":"${now.plus(5, ChronoUnit.HOURS)}","prompt":"$title","cron":"$cron","revision":1,"monthlyUsd":$usd}"""
    val schedules = listOf(schedule(41, "Weekday calendar check", "0 8 * * 1-5", 1.2),
        schedule(42, "Desk lamp price watch", "0 9 * * *", 0.6), schedule(43, "Friday invoice sweep", "0 16 * * 5", 0.4))
        .joinToString(",", "[", "]")
    val runs = """{"runs":[{"scheduleId":"${uuid(42)}","status":"succeeded","createdAt":"${ago(200)}","title":"Desk lamp price watch","id":"${uuid(44)}"}]}"""

    private fun model(id: String, name: String, input: Double, output: Double) =
        """{"id":"$id","name":"$name","efforts":["low","medium","high"],"pricing":{"input":$input,"output":$output}}"""
    val models = """{"connections":[
        {"id":"${uuid(61)}","provider":"openai","method":"subscription","label":"Personal plan","status":"connected","managed":false,"models":[${model("gpt-main", "GPT main", 1.25, 10.0)},${model("gpt-mini", "GPT mini", 0.25, 2.0)}]},
        {"id":"${uuid(62)}","provider":"anthropic","method":"key","label":"Work","keyEnding":"9f2c","status":"connected","managed":false,"models":[${model("claude-sonnet", "Claude Sonnet", 3.0, 15.0)}]},
        {"id":"${uuid(63)}","provider":"openrouter","method":"oauth","label":"","status":"reconnect","managed":false,"models":[]}],
        "selection":{"connectionId":"${uuid(62)}","modelId":"claude-sonnet","effort":"medium"},"routes":{"schedule":"light"},
        "light":{"connectionId":"${uuid(61)}","modelId":"gpt-mini","effort":"low"},
        "backups":[{"connectionId":"${uuid(61)}","modelId":"gpt-main","effort":"medium"}]}"""

    private fun app(slug: String, name: String, category: String, n: Int? = null, reconnect: Boolean = false) =
        """{"slug":"$slug","name":"$name","status":"${if (n == null) "available" else "connected"}","categories":["$category"],"description":"$name for Nod"""" +
            (if (n == null) "}" else ""","connectionId":"c$n","accountEmail":"owner@example.com","reconnectRequired":$reconnect,"canReconnect":true}""")
    val apps = listOf(app("gmail", "Gmail", "Communication", 1), app("googlecalendar", "Google Calendar", "Productivity", 2),
        app("slack", "Slack", "Communication", 3), app("notion", "Notion", "Productivity", 4, reconnect = true)).joinToString(",", "[", "]")
    val catalog = listOf(app("gmail", "Gmail", "Communication"), app("googlecalendar", "Google Calendar", "Productivity"),
        app("slack", "Slack", "Communication"), app("notion", "Notion", "Productivity"), app("googledrive", "Google Drive", "Files"),
        app("linear", "Linear", "Productivity"), app("outlook", "Outlook", "Communication"), app("googlesheets", "Google Sheets", "Files"),
        app("n8n", "n8n", "Automation"), app("airtable", "Airtable", "Files"), app("hubspot", "HubSpot", "Sales")).joinToString(",", "[", "]")
    val channels = """{"ready":true,"channels":[{"provider":"telegram","enabled":true,"allowedUserId":"1","accountName":"Nod bot"}]}"""

    private fun artifact(n: Int, title: String, type: String, name: String, mime: String) =
        """{"id":"${uuid(n)}","title":"$title","type":"$type","version":1,"createdAt":"${ago(n * 20L)}","artifact":{"id":"${uuid(n + 100)}","name":"$name","mimeType":"$mime","size":24576}}"""
    val artifacts = """{"artifacts":[${listOf(artifact(81, "Pricing 2027", "data", "pricing-2027.csv", "text/csv"),
        artifact(82, "Harbor Health brief", "docs", "harbor.md", "text/markdown"), artifact(83, "Desk shortlist", "docs", "desks.md", "text/markdown"),
        artifact(84, "Clinic map", "images", "map.png", "image/png")).joinToString(",")}]}"""

    private fun note(area: String, slug: String, text: String, status: String = "stated") =
        """{"path":"$area/$slug","area":"$area","text":"$text","status":"$status","updated":"${ago(3000)}"}"""
    val memory = """{"saving":true,"sensitive":false,"notes":[${listOf(note("about", "calls", "No calls before 10 AM"),
        note("preferences", "aisle", "Prefers aisle seats on flights"), note("preferences", "slack", "Short Slack replies, no greeting"),
        note("people", "dana", "Dana Ortiz runs pricing"), note("routines", "sweep", "Invoices get a Friday sweep"),
        note("routines", "gym", "Goes to the gym on Tuesday mornings", "tentative")).joinToString(",")}],
        "archive":[],"skills":[],"addedSkills":[],"skillArchive":[]}"""
    val vault = """[{"kind":"login","id":"${uuid(81)}","label":"parksidedental.com","origin":"https://parksidedental.com"},
        {"kind":"login","id":"${uuid(82)}","label":"Brightline billing portal","origin":"https://billing.example.com"},
        {"kind":"card","id":"${uuid(83)}","label":"Visa","brand":"Visa","last4":"4242"}]"""
    val vaultActivity = """{"entries":[{"id":"${uuid(71)}","at":"${ago(30)}","action":"sign_in","origin":"parksidedental.com","task":"Dentist","reason":"owner"},
        {"id":"${uuid(76)}","at":"${ago(1460)}","action":"card","origin":"Lumen Lighting","task":"Desk lamp","reason":"said_yes","itemKind":"card","amount":{"minor":8640,"currency":"usd"}}]}"""
    private fun entry(n: Int, title: String, usd: Double, minutes: Long, source: String = "task", because: String? = null) =
        """{"id":"${uuid(n)}","at":"${ago(minutes)}","title":"$title","source":"$source","costUsd":$usd,"messageId":"${uuid(n + 500)}",
            "models":[{"provider":"anthropic","model":"claude-sonnet","billing":"api"}],"actions":[${because?.let { """{"label":"$title","because":{"kind":"$it"}}""" } ?: ""}]}"""
    private val monthStart = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).withDayOfMonth(1).truncatedTo(java.time.temporal.ChronoUnit.DAYS).toInstant()
    val trust = """{"month":{"start":"$monthStart","timeZone":"UTC","spentUsd":18.4,"proactiveUsd":3.1,"forecastUsd":24.1},"limit":{"monthlyUsd":40},"taskUsd":5,
        "entries":[${listOf(entry(72, "Read Saturday times on 2 clinic sites", 0.12, 12), entry(73, "Read 3 emails in Gmail", 0.04, 25),
        entry(74, "Posted a reply in Slack #pricing", 0.02, 44, "chat", "approved"), entry(75, "Desk lamp price watch ran", 0.01, 1500, "schedule")).joinToString(",")}]}"""
}

/** A drawn stand-in for the page in Nod's browser. */
internal fun clinicPage(): ByteArray {
    val bitmap = android.graphics.Bitmap.createBitmap(1280, 800, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    fun box(x: Float, y: Float, w: Float, h: Float, color: Int) { paint.color = color; canvas.drawRoundRect(x, y, x + w, y + h, 16f, 16f, paint) }
    canvas.drawColor(0xFFFFFFFF.toInt())
    box(0f, 0f, 1280f, 110f, 0xFFDCEBF5.toInt())
    paint.color = 0xFF1D3B4F.toInt(); paint.textSize = 48f; paint.isFakeBoldText = true
    canvas.drawText("Parkside Dental", 48f, 72f, paint)
    canvas.drawText("Saturday, January 9", 48f, 210f, paint)
    listOf("9:00", "9:40", "10:20", "11:00", "11:40", "12:20").forEachIndexed { i, time ->
        val x = 48f + (i % 3) * 400; val y = 270f + (i / 3) * 190
        box(x, y, 370f, 150f, if (i == 2) 0xFF1D3B4F.toInt() else 0xFFEFF4F7.toInt())
        paint.color = if (i == 2) 0xFFFFFFFF.toInt() else 0xFF1D3B4F.toInt(); canvas.drawText(time, x + 120, y + 92, paint)
    }
    return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
