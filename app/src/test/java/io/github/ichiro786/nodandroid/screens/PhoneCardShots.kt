package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.Choices
import io.github.ichiro786.nodandroid.data.Interaction
import io.github.ichiro786.nodandroid.data.Option
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp-xhdpi")
class PhoneCardShots : ScreenRig() {
    private val interactionId = uuid(201)
    private val select = "interactions/$interactionId/select"
    private fun answers() = host.requests.filter { it.first in setOf("POST messages", "POST $select") }
    private fun submit() = rule.onNodeWithText("Submit")
    private fun state(label: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label)

    private fun ask(vararg labels: String, multiple: Boolean = false, detail: String? = null, expired: Boolean = false) {
        val options = labels.mapIndexed { i, label -> Option(uuid(210 + i), label, if (i == 0) detail else null) }
        val choices = Choices(options, multiple)
        val interaction = Interaction(interactionId, "open", validUntil = if (expired) Fixtures.ago(5) else null)
        host.messages = listOf(Fixtures.reply(200, "Which would you prefer?", 10,
            """, "answerChoicesPending":true, "answerChoices":${Json.encodeToString(choices)},
                "interaction":${Json.encodeToString(interaction)}"""))
        host.overrides[select] = "{}"
        launch()
        await(if (expired) "Expired" else "Submit")
    }

    @Test fun offIsNotAnAnswerUntilChosen() {
        ask("Yes", "No")
        val toggle = rule.onNodeWithContentDescription("No or Yes")
        toggle.assertIsOff().assert(state("Not selected"))
        submit().assertIsNotEnabled()
        rule.onNodeWithText("No").performClick().assertIsSelected()
        toggle.assertIsOff().assert(state("No"))
        submit().assertIsEnabled()
        toggle.performClick().assertIsOn().assert(state("Yes"))
        rule.onNodeWithText("No").assertIsNotSelected()
        shot("phone-ask-switch")
        assertTrue(answers().isEmpty())
        submit().performClick()
        pump { answers().isNotEmpty() }
        val (path, body) = answers().single()
        assertEquals("POST $select", path)
        assertEquals(buildJsonArray { add(uuid(210)) }, Json.parseToJsonElement(body).jsonObject["optionIds"])
        await("Question")
        rule.onNodeWithText("Yes").assertIsDisplayed()
        submit().assertDoesNotExist()
    }

    @Test fun sliderUsesDiscreteOptionsAndCanClearBackToUnanswered() {
        ask("5", "10", "25", "50")
        val slider = rule.onNodeWithContentDescription("Answer")
        slider.assert(state("Not selected"))
        val range = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..4f, range.range)
        assertEquals(3, range.steps)
        submit().assertIsNotEnabled()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        slider.assert(state("25"))
        submit().assertIsEnabled()
        shot("phone-ask-slider")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        slider.assert(state("Not selected"))
        submit().assertIsNotEnabled()
        assertTrue(answers().isEmpty())
    }

    @Test fun chipsKeepIndependentSelections() {
        ask("Mail", "Chat", "Notes", multiple = true)
        rule.onNodeWithText("Mail").performClick()
        rule.onNodeWithText("Chat").performClick().assertIsOn()
        rule.onNodeWithText("Mail").assertIsOn().performClick().assertIsOff()
        rule.onNodeWithText("Chat").assertIsOn()
        submit().assertIsEnabled()
        assertTrue(answers().isEmpty())
    }

    @Test fun segmentsReplaceThePreviousChoice() {
        ask("AM", "PM")
        rule.onNodeWithText("AM").performClick().assertIsSelected()
        rule.onNodeWithText("PM").performClick().assertIsSelected()
        rule.onNodeWithText("AM").assertIsNotSelected()
        assertTrue(answers().isEmpty())
    }

    @Test fun expiredRowsKeepContextWithoutAnswerActions() {
        ask("Digest", "Summary", detail = "Include the full list of updates", expired = true)
        rule.onNodeWithText("Digest: Include the full list of updates").assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithText("Summary").assertIsNotEnabled()
        submit().assertDoesNotExist()
        rule.onNodeWithText("Write your own answer").assertDoesNotExist()
    }

    private fun monid() {
        host.messages = listOf(Fixtures.reply(220, "", 1, """,
            "approval":{"id":"${uuid(221)}","state":"pending","title":"Check Monid",
            "app":"Monid","slug":"monid","fields":[{"label":"Tool","value":"check_status"},
            {"label":"App","value":"Monid"}],"body":"Check the workspace for new posts."}"""))
        launch()
        await("Check Monid?")
    }

    @Test fun reviewMonidBeforeApproving() {
        monid()
        rule.onNodeWithText("check_status").assertIsDisplayed()
        rule.onNodeWithText("Check the workspace for new posts.").assertIsDisplayed()
        rule.onNodeWithText("Decline").assertIsEnabled()
        shot("phone-check-monid")
        rule.onNodeWithText("Edit").performClick()
        await("Your version")
        rule.onNodeWithText("Give Nod this version").assertIsNotEnabled()
        rule.onNodeWithText("Approve").assertDoesNotExist()
        rule.onNodeWithText("Keep the original").performClick()
        await("Check the workspace for new posts.")
        assertTrue(answers().isEmpty())
        decide("Approve", true)
    }

    @Test fun realMcpQuestionShowsItsTextAndDecides() {
        host.messages = listOf(Fixtures.reply(220, "Can Nod check Monid for new posts?", 1, """,
            "approval":{"id":"${uuid(221)}","state":"pending","title":"Check Monid","app":"","slug":"","reason":"unrequested"}"""))
        launch()
        await("Check Monid?")
        rule.onNodeWithText("Can Nod check Monid for new posts?").assertIsDisplayed()
        rule.onNodeWithText("Edit").assertDoesNotExist()
        shot("phone-mcp-question")
        decide("Approve", true)
    }

    @Test fun declineMonid() {
        monid()
        decide("Decline", false)
    }

    private fun decide(label: String, approved: Boolean) {
        rule.onNodeWithText(label).assertIsEnabled().performClick()
        await("Answered · $label")
        val (path, body) = answers().single()
        assertEquals("POST messages", path)
        val answer = Json.parseToJsonElement(body).jsonObject.getValue("approvalAnswer").jsonObject
        assertEquals(JsonPrimitive(uuid(221)), answer["approvalId"])
        assertEquals(JsonPrimitive(approved), answer["approved"])
        rule.onNodeWithText("Approve").assertDoesNotExist()
        rule.onNodeWithText("Decline").assertDoesNotExist()
    }
}
