package io.github.ichiro786.nodandroid.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.screens.*
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Test

/** Another client can change the host while this phone stays connected. */
class ProactiveEntryTest : ScreenRig() {
    private fun hostSays(paused: Boolean) {
        host.overrides["preferences"] = """{"proactivePaused":$paused,"quietStart":"22:00","quietEnd":"07:00"}"""
    }
    private fun openSettings() { rule.onNodeWithContentDescription("Open Settings").performClick(); await("Approval rules") }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun reads() = host.requests.count { it.first == "GET preferences" }

    @Test fun reenteringSettingsAndNotificationsReadsTheChangedHostValue() {
        hostSays(paused = true)
        launch(); openSettings(); await("Paused · Quiet hours")
        back()
        hostSays(paused = false)
        // The remembered value stays on screen until the host answers.
        val answer = CountDownLatch(1)
        host.gate = Regex("preferences") to answer
        openSettings()
        rule.onNodeWithText("Paused · Quiet hours", substring = true).assertExists()
        answer.countDown()
        host.gate = null
        await("On · Quiet hours")
        hostSays(paused = true)
        rule.onNodeWithText("Notifications").performClick()
        await("Notification instructions")
        await("Paused · Quiet hours")
        hostSays(paused = false)
        back()
        await("On · Quiet hours")
    }

    @Test fun returningFromTheBackgroundReloadsButExtraRowsDoNot() {
        hostSays(paused = true)
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner.registry.currentState = Lifecycle.State.RESUMED
        val companion = CompanionRepository(NodApi(checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48))), host))
        rule.setContent {
            val phone = rememberPhoneSettings(companion, online = true)
            CompositionLocalProvider(LocalPhoneSettings provides phone, LocalLifecycleOwner provides owner) {
                phonePreferences()
                Column { ProactiveWork(true, null); ProactiveWork(true, null) }
            }
        }
        await("Paused · Quiet hours")
        assertEquals(1, reads())
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        hostSays(paused = false)
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        await("On · Quiet hours")
        assertEquals(2, reads())
    }

    @Test fun aBotStatusChangeDoesNotRescanPreparedHistory() {
        host.overrides["messages/search"] = "[]"
        launch()
        rule.onNodeWithContentDescription("Activity").performClick(); await("18.40")
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction())
            .onFirst().performScrollToNode(hasText("Open digest center", substring = true))
        rule.onNodeWithText("Open digest center", substring = true).performClick(); settle()
        rule.onNodeWithText("Prepared").performClick()
        await("Includes links from host search results")
        fun scans() = host.requests.count { it.first == "GET messages/search" }
        assertEquals(4, scans())
        // Scout finishes, which changes the bot list but not which chats exist.
        host.overrides["state"] = Fixtures.state(host.messages, host.turns, host.activity).replace("\"working\"", "\"idle\"")
        host.emit("""{"type":"refresh"}""")
        pump({ "Bot status never changed" }) { repository.home.value.bots.first { it.id == uuid(51) }.status == "idle" }
        assertEquals(4, scans())
    }

    @Test fun eachSearchAttemptClearsTheLastJumpError() {
        host.overrides["messages/search"] = "[" + Fixtures.reply(300, "An older invoice note", 9_000) + "]"
        host.failing["messages/around/.*"] = 500
        launch()
        rule.onNodeWithContentDescription("Open menu").performClick(); settle()
        rule.onNodeWithText("Search chats and bots").performTextInput("older"); settle()
        rule.onNodeWithText("Search messages in Nod").performClick()
        await("An older invoice note")
        rule.onNodeWithText("An older invoice note").performClick()
        await("Message unavailable")
        val answer = CountDownLatch(1)
        host.gate = Regex("messages/around/.*") to answer
        rule.onNodeWithText("An older invoice note").performClick(); settle()
        rule.onNodeWithText("Message unavailable").assertDoesNotExist()
        answer.countDown()
        await("Message unavailable")
    }
}
