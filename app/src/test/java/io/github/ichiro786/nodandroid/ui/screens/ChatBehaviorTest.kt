package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatBehaviorTest {
    @Test fun activityExcludesPayloadsAndReasoning() {
        assertEquals("Read calendar", activityLabel("Read calendar"))
        assertEquals(null, activityLabel("  {\"tool\":42}"))
        assertEquals(null, activityLabel("<thought>private</thought>"))
        assertEquals(null, activityLabel("step\nprivate"))
    }

    @Test fun headerAndTimelineNeverDisplayThoughtsOrRawPayloads() {
        val tool = wire.decodeFromString<Step>("""{
            "turnId":"turn","since":"now","step":"private speculation","doing":"tool","tool":"Reading files",
            "recent":[{"id":"3","summary":"Read files"},{"id":"2","summary":"<thought>private</thought>"},
                      {"id":"1","summary":"Opened browser"}]
        }""")
        val home = Home().withActivity(listOf(tool))
        assertEquals("Reading files", home.step)
        assertEquals(listOf("Opened browser", "Read files", "Reading files"), home.chatTimeline())
        val model = tool.copy(doing = "model", tool = null, recent = emptyList(), title = "{private}")
        val next = home.withActivity(listOf(model))
        assertEquals("Thinking", next.step)
        assertEquals(listOf("Thinking"), next.chatTimeline())
    }

    @Test fun timelineExcludesOtherBotsBackgroundWorkAndCompletedTurns() {
        val chatting = Step("active", "now", "Looking up flights", botId = "a")
        val home = Home(botId = "a", inactiveTurns = setOf("late")).withActivity(listOf(
            chatting, chatting.copy(turnId = "late", title = "Old"),
            chatting.copy(turnId = "task", taskId = "t", title = "Task"),
            chatting.copy(turnId = "other", botId = "b", title = "Other")
        ))
        assertEquals(listOf("Looking up flights"), home.chatTimeline())
        assertTrue(home.withActivity(emptyList()).chatTimeline().isEmpty())
    }

    @Test fun quotedDelegatedMessageNamesItsSpeaker() {
        val bot = Message("a", "assistant", "8 pm", speakerName = "Calendar")
        val reply = Message("b", "user", "Thanks", replyToMessageId = "a")
        assertEquals("Calendar", reply.replyQuote(listOf(bot), "Nod")?.author)
        assertEquals("Nod", reply.replyQuote(listOf(bot.copy(speakerName = "")), "Nod")?.author)
    }

    @Test fun mediaProgressHandlesUnknownDurationAndBounds() {
        assertEquals(null, playbackProgress(0, -1))
        assertEquals(null, playbackProgress(0, 0))
        assertEquals(0f, playbackProgress(-1, 100))
        assertEquals(.5f, playbackProgress(50, 100))
        assertEquals(1f, playbackProgress(101, 100))
    }

    @Test fun emojiSearchGroupsOnlyToneVariantsAndFindsByName() {
        val data = sequenceOf("👍 thumbs up", "👍🏼 thumbs up: medium-light skin tone", "🎵 musical note", "🇮🇳 flag: India")
        val groups = emojiGroups(data)
        assertEquals(listOf("👍", "👍🏼"), groups["thumbs up"])
        assertEquals(listOf("🇮🇳"), groups["flag: India"])
        assertEquals(3, groups.size)
    }

    @Test fun historyAndRefreshAreNotNewMessages() {
        val messages = listOf("newest", "new", "seen", "old")
        assertEquals("new", firstUnseen(messages, "seen"))
        assertEquals(null, firstUnseen(messages, "newest"))
        assertEquals(null, firstUnseen(messages, "cleared"))
        assertEquals(null, firstUnseen(messages, null))
    }

    @Test fun replyGestureIsReversibleAndBounded() {
        assertEquals(0f, replyDrag(0f, 10f, 64f))
        assertEquals(63f, replyDrag(0f, -63f, 64f))
        assertEquals(64f, replyDrag(63f, -1f, 64f))
        assertEquals(96f, replyDrag(64f, -200f, 64f))
        assertEquals(46f, replyDrag(96f, 50f, 64f))
    }

    @Test fun copiesOnlyClosedFencesAndPreservesIndentedContent() {
        assertEquals(listOf("    println(1)", "a\n```\nb"), fencedCode(
            "Start\n```kotlin\n    println(1)\n```\n~~~~\na\n```\nb\n~~~~\n```\nstill streaming"
        ))
        assertEquals(listOf("a\n```\nb"), fencedCode("````\na\n```\nb\n````"))
        assertTrue(fencedCode("plain ```inline```").isEmpty())
    }
}
