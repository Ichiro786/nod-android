package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

/** What the owner writes while the computer is away goes out once it is back: once, in order, and even if the app was closed. */
class OfflineSendTest : ScreenRig() {
    private fun drop() {
        host.failing[".*"] = 530
        rule.runOnUiThread { repository.refresh() }
        pump { repository.home.value.connection == Connection.Offline }
    }
    private fun back() { host.failing.clear(); rule.runOnUiThread { repository.retry() } }
    private fun sent(text: String) = host.requests.count { it.first == "POST messages" && "\"$text\"" in it.second }
    private fun say(text: String) { rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput(text); settle(); rule.onNodeWithContentDescription("Send message").performClick() }

    @Test fun heldMessagesGoOutOnceAndInOrder() {
        launch(); await("On it."); drop()
        say("Water the plants"); await("Waiting for your computer"); say("Then lock up")
        assertEquals("still Asleep, not Sending", NodState.Asleep, repository.home.value.state)
        shot("offline-held")
        assertEquals(0, sent("Water the plants"))
        back(); pump { sent("Then lock up") == 1 && repository.home.value.outgoing.isEmpty() }
        assertEquals(1, sent("Water the plants"))
        val order = host.requests.filter { it.first == "POST messages" }.map { it.second }
        assertTrue(order.indexOfFirst { "Water" in it } < order.indexOfFirst { "lock up" in it })
        rule.onNodeWithText("Waiting for your computer").assertDoesNotExist()
        rule.runOnUiThread { repository.refresh() }; settle()
        assertEquals(1, sent("Water the plants"))
    }

    @Test fun closingTheAppKeepsThem() {
        launch(); await("On it."); drop(); say("Water the plants"); await("Waiting for your computer")
        pump { kotlinx.coroutines.runBlocking { store.unsent() }.size == 1 }
        rule.runOnUiThread { repository.visible(false) }
        val again = NodRepository(store) { NodApi(it, host) }
        pump { again.home.value.held.size == 1 }
        host.failing.clear(); rule.runOnUiThread { again.visible(true) }
        pump { sent("Water the plants") == 1 }
        pump { kotlinx.coroutines.runBlocking { store.unsent() }.isEmpty() }
        rule.runOnUiThread { again.visible(false) }
    }

    /** The tunnel moved. Pairing to the new address finds the same chat, so the message still goes, there and only there. */
    @Test fun theyFollowAComputerToItsNewAddress() {
        launch(); await("On it."); drop(); say("Water the plants"); await("Waiting for your computer")
        host.failing.clear()
        rule.runOnUiThread { repository.pair("https://new.example.com", "n".repeat(48)) }
        pump { repository.home.value.origin == "https://new.example.com" && sent("Water the plants") == 1 }
    }

    @Test fun oneThatIsRemovedNeverGoes() {
        launch(); await("On it."); drop(); say("Water the plants"); await("Waiting for your computer")
        val id = repository.home.value.held.single()
        rule.runOnUiThread { repository.discard(id) }; back()
        pump { repository.home.value.online }; settle()
        assertEquals(0, sent("Water the plants"))
    }

    @Test fun aClearedChatAsksBeforeSending() {
        val message = Message("a", "user", "Water the plants")
        val before = Home(connection = Connection.Offline, thread = "t", outgoing = listOf(message), held = setOf("a"))
        val (home, due) = before.copy(connection = Connection.Connected, cleared = "2026-12-29T10:00:00Z").release(before)
        assertTrue(due.isEmpty()); assertEquals(setOf("a"), home.failedSends); assertTrue(home.failures.getValue("a").contains("cleared"))
        assertFalse(before.copy(connection = Connection.Unauthorized).canHold)
    }
}
