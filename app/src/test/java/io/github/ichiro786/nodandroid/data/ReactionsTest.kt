package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReactionsTest {
    private val message = Message("m", "assistant", "Hi", reaction = "👍",
        reactions = listOf(Reaction("user", "👍"), Reaction("assistant", "👍"), Reaction("assistant", "🎉")))
    private val home = Home(Connection.Connected, messages = listOf(message))

    @Test fun groupsByEmojiAndSaysWho() {
        val (thumbs, party) = home.reactionGroups(message)
        assertEquals("You and Nod", thumbs.who)
        assertTrue(thumbs.mine)
        assertEquals("Nod", party.who)
        assertFalse(party.mine)
    }

    @Test fun aPendingChangeShowsBeforeTheServerConfirms() {
        val changing = home.copy(reacting = mapOf("m" to "❤️"))
        assertEquals("❤️", changing.ownReaction(message))
        assertTrue(changing.reactionGroups(message).single { it.emoji == "❤️" }.waiting)
        assertFalse(changing.reactionGroups(message).single { it.emoji == "👍" }.mine)
        val removing = home.copy(reacting = mapOf("m" to ""))
        assertNull(removing.ownReaction(message))
        assertTrue(removing.reactionGroups(message).none { it.mine })
    }

    @Test fun settlesOnceTheServerShowsIt() {
        val saved = home.copy(reacting = mapOf("m" to "❤️"), failures = mapOf("react:m" to "Lost response"),
            messages = listOf(message.reacted("❤️"))).settleReactions()
        assertTrue(saved.reacting.isEmpty())
        assertTrue(saved.failures.isEmpty())
        assertEquals(mapOf("m" to "❤️"), home.copy(reacting = mapOf("m" to "❤️")).settleReactions().reacting)
    }

    @Test fun neverReactsWhileAQuestionIsOpenBecauseItWouldAnswerIt() {
        assertTrue(home.canReact(message))
        val open = Message("q", "assistant", "Which?", answerChoices = Choices(emptyList(), false), answerChoicesPending = true)
        val asking = home.copy(messages = listOf(message, open))
        assertFalse(asking.canReact(message))
        assertTrue(asking.copy(answered = mapOf("q" to "Closed")).canReact(message))
        assertFalse(home.copy(connection = Connection.Offline).canReact(message))
        assertFalse(home.copy(verification = setOf("t")).canReact(message))
        assertFalse(home.canReact(Message("u", "user", "Hi")))
    }

    @Test fun theCatalogSplitsIntoUnicodeSections() {
        val catalog = emojiGroups(File("src/main/assets/emoji.txt").useLines { it.toList() }.asSequence())
        val sections = emojiSections(catalog)
        assertEquals(listOf("Smileys", "People", "Animals and nature", "Food and drink", "Travel and places", "Activities",
            "Objects", "Symbols", "Flags"), sections.map { it.title })
        assertEquals(catalog.size, sections.sumOf { it.entries.size })
        assertEquals("👋", sections[1].entries.first().second.first())
        assertTrue(searchEmoji(catalog, "red heart").any { it.first == "red heart" })
        assertTrue(searchEmoji(catalog, "heart red").any { it.first == "red heart" })
        assertEquals("grapes", searchEmoji(catalog, "🍇").single().first)
    }
}
