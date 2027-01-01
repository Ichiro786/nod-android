package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Test

/** First run, and the same screens bringing a lost computer back. */
class SetupShots : ScreenRig() {
    @Test fun welcomeAndPair() {
        launch(paired = false); await("no action."); shot("setup-welcome")
        rule.onNodeWithText("Start nodding").performScrollTo().performClick(); await("Pair with your computer"); shot("setup-pair")
        rule.onNodeWithText("Connect to a Nod server instead").performScrollTo().performClick(); await("Server token"); shot("setup-server")
        rule.onNode(hasSetTextAction() and hasText("HTTPS server address")).performTextInput("https://nod.example.com")
        rule.onNode(hasSetTextAction() and hasText("Server token")).performTextInput("t".repeat(48))
        rule.onNodeWithText("Connect").performScrollTo().performClick(); await("Bring your own model")
    }

    @Test fun modelStepSavesTheLimitOnTheHost() {
        host.overrides["models"] = """{"connections":[],"selection":null}"""
        launch(setup = true); await("Bring your own"); await("Monthly limit"); await("$40"); shot("setup-model")
        rule.onNodeWithContentDescription("Monthly model limit").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(9f) }
        pump { host.requests.any { it.first == "PUT trust/limit" && "\"monthlyUsd\":200" in it.second } }
        settle(); shot("setup-limit")
    }

    /** A tunnel that moved: the banner leads to the pair screen, the old address stays put, and backing out changes nothing. */
    @Test fun aLostComputerCanBeFoundAgain() {
        launch(); await("On it.")
        host.failing[".*"] = 530
        rule.runOnUiThread { repository.refresh() }
        await("Find it again"); shot("recover-banner")
        rule.onNodeWithText("Find it again").performClick(); await("Find your computer again"); await("nod.example.com"); shot("recover-pair")
        rule.onNodeWithText("Enter the address and token").performScrollTo().performClick(); await("Server token")
        rule.onNodeWithText("Connect").performScrollTo().performClick(); settle()
        rule.onNodeWithContentDescription("Back").performClick(); settle()
        rule.onNodeWithText("Find your computer again").assertDoesNotExist()
        assertEquals("https://nod.example.com", repository.home.value.origin)
        host.failing.clear()
        rule.onNodeWithText("Find it again").performClick(); await("Find your computer again")
        rule.onNodeWithText("Enter the address and token").performScrollTo().performClick(); await("Server token")
        rule.onNode(hasSetTextAction() and hasText("HTTPS server address")).performTextReplacement("https://new.example.com")
        rule.onNode(hasSetTextAction() and hasText("Server token")).performTextInput("n".repeat(48))
        rule.onNodeWithText("Connect").performScrollTo().performClick()
        pump({ repository.home.value.run { "Not moved: $connection $origin pairing=$pairing $pairErrors" } }) {
            repository.home.value.origin == "https://new.example.com" && repository.home.value.online
        }
        settle(); rule.onNodeWithText("Find your computer again").assertDoesNotExist(); await("On it.")
    }
}
