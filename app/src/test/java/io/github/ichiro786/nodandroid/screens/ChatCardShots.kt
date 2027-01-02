package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Test

/** The concept's chat cards against the host: the brief, an approval, a payment and the receipts under finished work. */
class ChatCardShots : ScreenRig() {
    private val approvalId = uuid(20)

    private fun posted() = host.requests.filter { it.first == "POST messages" }.map { it.second }

    private fun taskApproval(state: String = "pending") = Fixtures.approval.replace("\"state\":\"pending\"", "\"state\":\"$state\"")
        .replace("\"approval\":", "\"work\":{\"kind\":\"task\",\"id\":\"${uuid(31)}\",\"title\":\"Pricing 2027\"},\"approval\":")

    @Test fun brief() {
        host.messages = listOf(Fixtures.reply(2, "**Morning, Syed.** Two things need you today. The rest is on track.", 63),
            Fixtures.user(8, "Can you answer Dana on Slack about pricing? Use the 2027 sheet.", 2),
            Fixtures.reply(9, "On it. I’ll pull the numbers and show you the reply before it goes.", 1))
        host.overrides["schedules"] = """[{"id":"${uuid(45)}","title":"Morning brief","enabled":true,"prompt":"Send a morning brief","cron":"0 8 * * *","revision":1,
            "lastRun":{"id":"${uuid(46)}","scheduleId":"${uuid(45)}","status":"succeeded","createdAt":"${Fixtures.ago(63)}","title":"Morning brief","messageId":"${uuid(2)}"}}]"""
        launch(); await("Morning brief"); await("Your nod"); shot("cards-brief")
        rule.onNodeWithText("Handle it now").performClick(); await("Let’s deal with “Chase the Brightline invoice” now.")
        rule.onNodeWithText("Chase the Brightline invoice").performClick(); await("What Nod did")
    }

    @Test fun approval() {
        host.messages = Fixtures.messages().takeLast(2) + taskApproval()
        launch(); await("Yes, reply"); await("Skip this step"); await("Stop the task"); shot("cards-approval")
        rule.onNodeWithText("Yes, reply").performClick()
        pump { posted().isNotEmpty() }
        assertTrue(posted().single().contains("\"approved\":true"))
        // Exactly once: the host confirms late, and the card is already a receipt with nothing left to press.
        rule.onNodeWithText("Yes, reply").assertDoesNotExist()
        host.messages = Fixtures.messages().takeLast(2) + taskApproval("done"); host.emit("""{"type":"refresh"}""")
        await("Approved · Done"); shot("cards-approved")
        assertEquals(1, posted().size)
    }

    @Test fun approvalDark() { host.messages = Fixtures.messages().takeLast(2) + taskApproval(); launch(dark = true); await("Yes, reply"); shot("cards-approval-dark") }

    /** Two copies of one approval that disagree: the button is off and the card says why, instead of ignoring the tap. */
    @Test fun conflictingCopiesSayWhyTheyCannotBeApproved() {
        val changed = taskApproval().replace(uuid(20), uuid(21)).replace("Hi Dana, the 2027", "Hello Dana, the 2027")
        host.messages = Fixtures.messages().takeLast(2) + taskApproval() + changed
        launch(); await("Nod sent copies of this request that don’t match"); await("Asked again below")
        rule.onNodeWithText("Yes, reply").assertIsNotEnabled()
        assertTrue(posted().isEmpty())
    }

    /** Editing never approves: the owner's words go back as a reply, which the host reads as a no to the old draft. */
    @Test fun rewordingAsksAgain() {
        host.messages = Fixtures.messages().takeLast(2) + taskApproval()
        launch(); await("Yes, reply"); rule.onNodeWithText("Edit").performClick(); await("Your version")
        rule.onNodeWithText("Give Nod this version").assertIsNotEnabled()
        rule.onNode(hasSetTextAction() and hasText("Hi Dana", substring = true)).performTextReplacement("Hi Dana, let me check and come back to you.")
        settle(); shot("cards-reword")
        rule.onNodeWithText("Give Nod this version").performScrollTo().performClick()
        pump { posted().isNotEmpty() }
        posted().single().let { sent ->
            assertTrue(sent.contains(approvalId)); assertTrue(sent.contains("let me check and come back")); assertFalse(sent.contains("approvalAnswer"))
        }
    }

    private fun payment(status: String) {
        val id = uuid(95)
        host.overrides["state"] = Fixtures.state(Fixtures.messages().takeLast(2), "[]", "[]").dropLast(1) + ""","verificationRequests":[{"turnId":"${uuid(96)}","id":"$id","kind":"payment"}]}"""
        host.overrides["payment-requests/$id/status"] = """{"status":"$status"}"""
        host.overrides["payment-requests/$id"] = """{"origin":"https://www.lumenlighting.com","amount":"${'$'}86.40","card":"Visa ending 4242","destinations":["https://www.lumenlighting.com"]}"""
    }

    @Test fun spendingCheckIn() {
        payment("pending"); launch(dark = true); await("at lumenlighting.com"); await("Model spend this month"); shot("cards-payment")
        rule.onAllNodesWithText("Pay", substring = true).filter(hasClickAction()).assertCountEquals(0)
        rule.onNodeWithText("Skip this step").performClick()
        pump { posted().isNotEmpty() }
        assertTrue(posted().single().contains("Skip this payment"))
    }

    @Test fun uncertainPayment() { payment("uncertain"); launch(); await("The result isn’t known"); rule.onNodeWithText("Skip this step").assertDoesNotExist() }

    @Test fun receipts() {
        host.overrides["trust"] = Fixtures.trust.replace(uuid(572), uuid(9)).replace(uuid(573), uuid(7))
        launch(io.github.ichiro786.nodandroid.data.settings.Appearance(showMessageInfo = true)); await("On it. I’ll pull"); await("Claude Sonnet · ${'$'}0.12"); shot("cards-receipts")
    }
}
