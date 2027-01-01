package io.github.ichiro786.nodandroid.data

import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class AlertTargetTest {
    private val turn = Turn(optionUuid(9), "succeeded")
    private val reply = Message(messageUuid, "assistant", "The report is ready.", "2026-12-31T05:00:00Z", turnId = turn.id)
    private val state = Snapshot(optionUuid(8), listOf(reply), listOf(turn))
    private val session = optionUuid(7)

    private fun Snapshot.alert() = completedReply(null, messages)
    private fun target(from: Snapshot = state) =
        checkNotNull(checkNotNull(from.alert()).target(from, session, AlertAction.Reply))

    private fun api(now: Snapshot, posts: MutableList<JsonObject>) = NodApi(
        checkNotNull(Pairing.create("https://nod.example.com", "x".repeat(48))), Interceptor { chain ->
            val request = chain.request()
            val body = if (request.method == "POST") {
                val sent = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                posts += Json.parseToJsonElement(sent).jsonObject
                "{}"
            } else wire.encodeToString(Snapshot.serializer(), now)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        })

    @Test fun completedReplyShowsTheMessageAndOffersReply() {
        val item = checkNotNull(state.alert())
        assertEquals("The report is ready.", item.body)
        assertTrue(item.messaging)
        assertEquals(listOf(AlertAction.Reply), item.actions)
        assertNull(state.completedReply(null, state.messages, Instant.parse("2026-12-31T06:00:00Z")))
    }

    @Test fun sensitiveReplyStaysGenericWithoutActions() {
        val item = checkNotNull(state.copy(messages = listOf(reply.copy(text = "Your code is 482913"))).alert())
        assertEquals("Your code is ••••••", item.body)
        assertTrue(item.actions.isEmpty())
    }

    @Test fun taskAndReplyForTheSameMessageShareAKey() {
        val task = Task(optionUuid(1), "Report", "done", "", "", finishMessageId = reply.id)
        val finished = alerts(listOf(task), state.messages, false).single()
        assertTrue(finished.keys.intersect(checkNotNull(state.alert()).keys).isNotEmpty())
    }

    @Test fun targetsRoundTripAndRejectTampering() {
        val target = target()
        assertEquals(target, AlertTarget.parse(target.intentAction))
        assertNull(AlertTarget.parse(target.intentAction + "/x"))
        assertNull(AlertTarget.parse(target.intentAction.replace("/Reply/", "/Approve/")))
        assertNull(AlertTarget.parse(target.intentAction.replace("reply:$messageUuid", "reply:$approvalUuid")))
    }

    @Test fun replySendsOnceVerifiedAndReusesItsClientId() = runBlocking {
        val posts = mutableListOf<JsonObject>()
        repeat(2) { api(state, posts).submitAlert(target(), "Thanks") { true } }
        assertEquals("Thanks", posts[0].getValue("text").jsonPrimitive.content)
        assertEquals(posts[0]["clientMessageId"], posts[1]["clientMessageId"])
    }

    @Test fun changedChatVerificationOrSessionNeverSends() {
        val posts = mutableListOf<JsonObject>()
        val changed = listOf(
            state.copy(messages = listOf(reply.copy(text = "Edited"))),
            state.copy(messages = listOf(reply, Message(approvalUuid, "user", "New question"))),
            state.copy(hiddenMessageIds = listOf(reply.id)),
            state.copy(verificationRequests = listOf(Verification(turn.id))),
            state.copy(threadId = optionUuid(6)),
            state.copy(chatClearedAt = "2026-12-31T05:10:00Z"),
        )
        for (now in changed) assertTrue(runCatching {
            runBlocking { api(now, posts).submitAlert(target(), "Thanks") { true } }
        }.isFailure)
        assertTrue(runCatching { runBlocking { api(state, posts).submitAlert(target(), "Thanks") { false } } }.isFailure)
        assertTrue(runCatching { runBlocking { api(state, posts).submitAlert(target(), "/clear") { true } } }.isFailure)
        assertTrue(posts.isEmpty())
    }
}
