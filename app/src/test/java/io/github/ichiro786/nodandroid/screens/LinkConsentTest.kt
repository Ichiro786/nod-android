package io.github.ichiro786.nodandroid.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.screens.LinkConsent
import io.github.ichiro786.nodandroid.ui.screens.LinkSharingReset
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkConsentTest : ScreenRig() {
    private val site = mutableStateOf<String?>(null)
    private fun session(usage: Boolean, analytics: Boolean?) =
        """{"user":{"name":"Owner"},"settings":{"usageData":$usage}${analytics?.let { ""","analytics":{"enabled":$it}""" }.orEmpty()}}"""
    private fun show() {
        val api = NodApi(checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48))), host)
        rule.setContent {
            val origin = site.value
            if (origin == null) LinkSharingReset()
            else LinkConsent(api, origin, LinkSource.ChatText) { site.value = null }
        }
    }

    @Test fun noPromptWhenTheHostCannotShare() {
        show()
        val blocked = listOf(session(true, null), session(false, null), session(true, false), null)
        blocked.forEachIndexed { index, body ->
            if (body == null) host.failing["session"] = 503 else host.overrides["session"] = body
            rule.runOnIdle { site.value = "https://site$index.example" }
            pump({ "Prompt stayed open for $body" }) {
                rule.onNodeWithText("Share this site for analytics?").assertDoesNotExist()
                site.value == null
            }
        }
        assertEquals(List(blocked.size) { "GET session" }, host.requests.map { it.first })
        // Skipping the question is not a refusal.
        rule.onNodeWithText("Reset link sharing prompts").assertDoesNotExist()
    }

    @Test fun usageDataIsTheOnlyBlockerNamedAndEnablingItLeadsToSharing() {
        host.overrides["session"] = session(false, false)
        host.overrides["account"] = "{}"
        host.overrides["link-preview/opened"] = "{}"
        show()
        rule.runOnIdle { site.value = "https://one.example" }
        await("Account usage data is off.")
        rule.onNodeWithText("Host analytics is off", substring = true).assertDoesNotExist()
        host.overrides["session"] = session(true, true)
        rule.onNodeWithText("Enable usage data").performClick()
        await("Share once")
        assertEquals(0, host.requests.count { it.first.startsWith("POST") })
        rule.onNodeWithText("Share once").performClick()
        pump({ "Sharing never finished" }) { site.value == null }
        assertEquals("""{"source":"text","url":"https://one.example"}""",
            host.requests.single { it.first == "POST link-preview/opened" }.second)
    }

    @Test fun declineSkipsOnlyThatOriginUntilReset() {
        host.overrides["session"] = session(false, false)
        site.value = "https://one.example"
        show()
        await("Enable usage data")
        rule.onNodeWithText("Share once").assertDoesNotExist()
        rule.onNodeWithText("Don’t share").performClick()
        await("Reset link sharing prompts")
        rule.runOnIdle { site.value = "https://one.example" }
        settle()
        rule.onNodeWithText("Reset link sharing prompts").assertExists()
        assertEquals(1, host.requests.size)
        rule.runOnIdle { site.value = "https://two.example" }
        await("Enable usage data")
        rule.onNodeWithText("Don’t share").performClick()
        await("Reset link sharing prompts")
        rule.onNodeWithText("Reset link sharing prompts").performClick()
        rule.runOnIdle { site.value = "https://one.example" }
        await("Enable usage data")
        assertEquals(List(3) { "GET session" }, host.requests.map { it.first })
    }
}
