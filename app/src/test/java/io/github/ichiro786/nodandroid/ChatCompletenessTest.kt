package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatCompletenessTest {
    private val fileId = "0b7d3f2a-1c4e-4f6a-9b8d-2e5f7a9c1d3e"

    @Test fun attachmentsRenderByTypeAndOnlyNodFilesOpen() {
        assertEquals(AttachmentKind.Image, Attachment(fileId, "photo.jpg", "image/jpeg").kind())
        assertEquals(AttachmentKind.Image, Attachment(fileId, "shot.png", "IMAGE/PNG; charset=binary").kind())
        assertEquals(AttachmentKind.Audio, Attachment(fileId, "voice.m4a", "audio/mp4").kind())
        // SVG and unknown types open in the preview sheet, which offers Save a copy.
        assertEquals(AttachmentKind.File, Attachment(fileId, "logo.svg", "image/svg+xml").kind())
        assertEquals(AttachmentKind.File, Attachment(fileId, "report.pdf", "application/pdf").kind())
        assertEquals(AttachmentKind.File, Attachment(fileId, "notes").kind())
        assertTrue(Attachment(fileId, "x").openable)
        // A non-UUID id can't be fetched from /api/artifacts/:id: a label, never an inline image or player.
        val local = Attachment("local-1", "photo.jpg", "image/jpeg")
        assertFalse(local.openable)
        assertEquals(AttachmentKind.File, local.kind())
        assertEquals(ArtifactFile(fileId, "a.txt", "text/plain", -1L), Attachment(fileId, "a.txt", "text/plain").file())
        assertEquals("", Attachment(fileId, "a").file().mimeType)
    }

    @Test fun replyQuotesTheLoadedMessageOrSaysItIsEarlier() {
        val answer = Message("a", "assistant", "\n  Here is the plan for Tuesday.\nSecond line", botId = null)
        val mine = Message("u", "user", "Book it", replyToMessageId = "a")
        assertEquals(ReplyQuote("a", "Nod", "Here is the plan for Tuesday."), mine.replyQuote(listOf(answer, mine), "Nod"))
        val ownQuote = Message("u2", "user", "and this", replyToMessageId = "u")
        assertEquals("You", ownQuote.replyQuote(listOf(mine), "Nod")?.author)
        // Not on the phone: still marked as a reply, never an invented excerpt.
        assertEquals(ReplyQuote("gone", null, null), Message("x", "user", "hi", replyToMessageId = "gone").replyQuote(emptyList(), "Nod"))
        assertNull(Message("y", "user", "hi").replyQuote(listOf(answer), "Nod"))
        val long = Message("l", "assistant", "w".repeat(300))
        val excerpt = Message("r", "user", "ok", replyToMessageId = "l").replyQuote(listOf(long), "Ada")!!.excerpt!!
        assertEquals(140, excerpt.length)
        assertTrue(excerpt.endsWith("…"))
        val approval = Message("p", "assistant", "", approval = Approval("ap", "done", "Send email", "Gmail", "gmail"))
        assertEquals("Send email", Message("q", "user", "Send", replyToMessageId = "p").replyQuote(listOf(approval), "Nod")?.excerpt)
    }

    @Test fun tryAgainResendsOnlyTheMessageThatStartedTheFailedTurn() {
        val failed = Turn("t2", "failed", error = "Model request failed", createdAt = "2026-12-15T10:00:00Z")
        val earlier = Message("u1", "user", "First", turnId = "t1")
        val reply = Message("a1", "assistant", "Done", turnId = "t1")
        val started = Message("u2", "user", "Plan my day", turnId = "t2")
        assertEquals(started, retryMessage(failed, listOf(earlier, reply, started)))
        // Without a turn id, only the chat's last message counts, and only when it's the user's.
        val untagged = Message("u3", "user", "Plan my day")
        assertEquals(untagged, retryMessage(failed, listOf(earlier, reply, untagged)))
        assertNull(retryMessage(failed, listOf(earlier, reply)))
        assertNull(retryMessage(null, listOf(started)))
        // Approval and question answers carry structured fields a plain resend would drop.
        val ask = Message("a2", "assistant", "Send it?", approval = Approval("ap", "pending", "Send email", "Gmail", "gmail"))
        assertNull(retryMessage(failed, listOf(ask, Message("u4", "user", "Send", turnId = "t2", replyToMessageId = "a2"))))
        val question = Message("a3", "assistant", "Which?", answerChoices = Choices(listOf(Option("o", "One")), false))
        assertNull(retryMessage(failed, listOf(question, Message("u5", "user", "One", turnId = "t2", replyToMessageId = "a3"))))
        // An ordinary reply to an ordinary message is resent with its reply target.
        val plain = Message("u6", "user", "More?", turnId = "t2", replyToMessageId = "a1")
        assertEquals(plain, retryMessage(failed, listOf(reply, plain)))
        assertNull(retryMessage(failed, listOf(Message("u7", "user", "  ", turnId = "t2"))))
        val voice = Message("u8", "user", "", turnId = "t2", attachments = listOf(Attachment(fileId, "voice.m4a", "audio/mp4")))
        assertEquals(voice, retryMessage(failed, listOf(voice)))
    }

    @Test fun onlySettledAssistantRepliesCanBeDismissed() {
        assertTrue(Message("a", "assistant", "Here you go").dismissible)
        assertFalse(Message("u", "user", "Hi").dismissible)
        assertFalse(Message("k", "assistant", "x", kind = "system").dismissible)
        assertFalse(Message("p", "assistant", "", approval = Approval("ap", "done", "Send email")).dismissible)
        val open = Message("q", "assistant", "Which?", answerChoices = Choices(listOf(Option("o", "One")), false),
            answerChoicesPending = true)
        assertFalse(open.dismissible)
        assertTrue(open.copy(answerChoicesPending = false).dismissible)
    }

    @Test fun aroundAcceptsAWrappedOrBareMessageList() {
        val wrapped = """{"messages":[{"id":"m1","role":"user","text":"hi"},{"id":"m2","role":"assistant","text":"hey","extra":1}],"hasMore":true}"""
        assertEquals(listOf("m1", "m2"), aroundMessages(wrapped).map { it.id })
        assertEquals(listOf("m3"), aroundMessages("""[{"id":"m3","role":"assistant"}]""").map { it.id })
        assertTrue(runCatching { aroundMessages("""{"error":"nope"}""") }.isFailure)
    }

    @Test fun messageIdsAreSingleEncodedPathSegments() {
        assertEquals(fileId, messageSegment(fileId))
        assertEquals("a%2Fb%20c%3F", messageSegment("a/b c?"))
        assertTrue(runCatching { messageSegment("") }.isFailure)
        assertTrue(runCatching { messageSegment("x".repeat(201)) }.isFailure)
    }

    @Test fun aNewChatStateHasNoJumpOrDismissals() {
        val home = Home(Connection.Connected)
        assertNull(home.jumpTarget)
        assertNull(home.jumpWindow)
        assertTrue(home.dismissed.isEmpty())
    }
}
