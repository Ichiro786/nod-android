package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

/** The raw 403 and usage-limit walls of text from the owner's recording. */
class FailureCardTest : ScreenRig() {
    private fun fail(text: String, dark: Boolean = false) {
        host.messages += Fixtures.user(30, "Hi", 1, ""","turnId":"${uuid(530)}"""")
        host.messages += Fixtures.failed(31, text, 1, turn = 530)
        host.turns = "[${Fixtures.turn(530, "failed")}]"
        launch(dark = dark)
    }

    @Test fun accessDeniedIsACardWithAWayOut() {
        fail(Fixtures.accessDenied.replace("gpt-6-luna", "claude-sonnet").replace("openai /", "anthropic /"))
        await("This model isn’t available to you"); shot("failure-access")
        rule.onAllNodesWithText("403", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("request phase", substring = true).assertCountEquals(0)
        rule.onNodeWithText("Details").performClick(); settle(600); shot("failure-details")
        rule.onAllNodesWithText("access_denied", substring = true).assertCountEquals(1)
        rule.onNodeWithText("Switch model").performClick(); settle(1200); shot("failure-switch")
        rule.onNodeWithText("Suggested").assertExists()
        rule.onNodeWithText("Send my message again").assertExists()
        rule.onNodeWithText("Use this model").performScrollTo().performClick()
        pump { host.requests.any { it.first == "PUT models/selection" } }
        pump { host.requests.any { it.first == "POST messages" && "Hi" in it.second } }
    }

    @Test fun usageLimitNamesTheLimitOnly() {
        fail(Fixtures.usageLimit, dark = true)
        await("Usage limit reached"); shot("failure-usage")
        rule.onAllNodesWithText("subscription sharing", substring = true, ignoreCase = true).assertCountEquals(0)
    }
}
