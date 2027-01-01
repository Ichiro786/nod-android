package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class AgentCardShots : ScreenRig() {
    private fun actions() = host.requests.filter { (path, _) ->
        path == "POST messages" || path.startsWith("POST interactions/")
    }

    @Test fun customAnswerKeepsHostChoicesInDisplayOrder() {
        host.messages = listOf(Fixtures.reply(22, "Which updates should I include?", 0, """,
            "interaction":{"id":"${uuid(91)}","status":"open"},"answerChoicesPending":true,
            "answerChoices":{"multiple":true,"options":[
                {"id":"${uuid(92)}","label":"Mail"},{"id":"${uuid(93)}","label":"Chat"},
                {"id":"${uuid(94)}","label":"Tasks"}]}"""))
        launch()
        await("Which updates should I include?")
        await("Submit")
        val submit = rule.onNodeWithText("Submit")
        submit.assertIsNotEnabled()
        rule.onNodeWithText("Tasks").performClick().assertIsOn()
        rule.onNodeWithText("Mail").performClick().assertIsOn()
        rule.onNode(hasSetTextAction() and hasText("Write your own answer")).performTextInput("Only urgent items")
        submit.assertIsEnabled()
        shot("agent-custom-answer")
        assertTrue(actions().isEmpty())
        submit.performClick()
        pump { actions().isNotEmpty() }
        val (path, body) = actions().single()
        assertEquals("POST messages", path)
        val sent = Json.parseToJsonElement(body).jsonObject
        assertEquals(JsonPrimitive(uuid(22)), sent["replyToMessageId"])
        assertEquals(JsonPrimitive(uuid(70)), sent["threadId"])
        assertEquals(JsonPrimitive("Mail\nTasks\nOnly urgent items"), sent["text"])
        assertEquals(Json.parseToJsonElement("""{"choiceIds":["${uuid(92)}","${uuid(94)}"],"custom":true}"""),
            sent["questionAnswer"])
        assertFalse("approvalAnswer" in sent)
    }

    @Test fun incompleteMcpRequiresWeb() {
        host.messages = listOf(Fixtures.reply(20, "", 0, ""","approval":{
            "id":"${uuid(90)}","state":"pending","title":"Check Monid","app":"Monid","slug":"mcp-monid",
            "fields":[{"label":"Tool","value":"check_status"}],"cardQuestion":"Check for new posts?"}"""))
        launch()
        await("Open Nod on the web")
        shot("agent-mcp-incomplete")
        assertReadOnly()
    }

    @Test fun unknownPresentationIsOnlyAPreview() {
        host.messages = listOf(Fixtures.reply(21, "Here is the workspace summary.", 0, """,
            "presentation":{"version":2,"type":"future","title":"Workspace activity",
            "caption":"Three new posts","actions":[{"label":"Approve"}]}"""))
        launch()
        await("Workspace activity")
        await("Three new posts")
        shot("agent-presentation-preview")
        assertReadOnly()
    }

    private fun assertReadOnly() {
        listOf("Approve", "Decline", "Edit", "Submit").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        assertTrue(actions().isEmpty())
    }
}
