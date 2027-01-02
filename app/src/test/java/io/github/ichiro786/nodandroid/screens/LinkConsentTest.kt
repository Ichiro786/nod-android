package io.github.ichiro786.nodandroid.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.screens.LinkConsent
import io.github.ichiro786.nodandroid.ui.screens.LinkSharingReset
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkConsentTest : ScreenRig() {
    @Test fun declineSkipsOnlyThatOriginUntilReset() {
        val api = NodApi(checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48))), host)
        val site = mutableStateOf<String?>("https://one.example")
        rule.setContent {
            val origin = site.value
            if (origin == null) LinkSharingReset()
            else LinkConsent(api, origin, LinkSource.ChatText) { site.value = null }
        }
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
