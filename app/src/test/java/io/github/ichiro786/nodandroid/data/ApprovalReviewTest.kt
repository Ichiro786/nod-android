package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.NodTab
import io.github.ichiro786.nodandroid.ui.components.NavBadge
import io.github.ichiro786.nodandroid.ui.components.navBadges
import io.github.ichiro786.nodandroid.ui.screens.approvalNotice
import io.github.ichiro786.nodandroid.ui.screens.inboxItems
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class ApprovalReviewTest {
    private fun id(n: Int) = UUID.nameUUIDFromBytes("id$n".encodeToByteArray()).toString()
    private val question = "Pin the repository nod-android to your GitHub profile?"
    // The live host sent a title and a question, and no app, slug, fields or body.
    private fun pin(n: Int = 1, title: String = "Pin repository", text: String = question, work: Work? = null) =
        Message(id(n), "assistant", text, turnId = id(n + 100), approval = Approval(id(n + 200), "pending", title), work = work)
    private fun home(vararg messages: Message) = Home(Connection.Connected, thread = id(900), messages = messages.toList())
    private fun task(n: Int, question: String? = null, status: String = "needs_you") =
        Task(id(n + 300), "Pin repos", status, "2027-01-02T10:00:00Z", "2027-01-02T10:00:00Z", questionMessageId = question)

    @Test fun pinRepositoryCanBeAnsweredInChat() {
        for (text in listOf(question, "Pin repository?", "Nod wants to pin 2 repositories on your GitHub profile.",
            "Pin Ichiro786/nod-android to your profile?")) {
            val card = pin(text = text)
            assertNull(text, card.reviewBlock)
            assertEquals(ChatRow.Approval, card.row)
            assertNotNull(text, home(card).approvalRequest(card, true))
        }
        val request = checkNotNull(home(pin()).approvalRequest(pin(), true))
        assertEquals("messages", request.path)
        assertTrue(pin().approval!!.id in request.body.toString())
    }

    @Test fun otherPlainEditsCanBeAnswered() {
        for (title in listOf("Create issue", "Update readme", "Star repository", "Rename branch", "Add label"))
            assertNull(title, pin(title = title, text = "$title in nod-android?").reviewBlock)
    }

    @Test fun riskyTitlesStayOnTheComputer() {
        for (title in listOf("Delete repository", "Merge pull request", "Send message", "Publish release", "Run workflow",
            "Pay invoice", "Use a saved sign-in", "Create access token", "Update password", "Create a schedule", "Create a bot",
            "Add a skill", "Change a Nod setting", "Change spending limits", "Add collaborator", "Grant access", "Revoke access",
            "Update repository visibility", "Create deploy key", "Add webhook", "Create order", "Create post", "Run an action",
            "Pin repository and delete branch", "Pin repository, star repository", "Create issue then merge", "Enter your PIN"))
            assertTrue(title, pin(title = title).computerOnly)
    }

    @Test fun riskyOrIncompleteQuestionsStayOnTheComputer() {
        val cases = mapOf(
            "Pin nod-android, then delete the old repository?" to ReviewBlock.Risky,
            "Pin nod-android and replace your current pins?" to ReviewBlock.Risky,
            "Pin nod-android and email your team?" to ReviewBlock.Risky,
            "Pin nod-android with your access token?" to ReviewBlock.Sensitive,
            "Enter your PIN to pin nod-android" to ReviewBlock.Sensitive,
            "Sign in to pin nod-android" to ReviewBlock.Sensitive,
            "Pin nod-android for \$5?" to ReviewBlock.Money,
            "Pin nod-android [truncated]" to ReviewBlock.Withheld,
            "Pin nod-android and 3 more" to ReviewBlock.Withheld,
            "Pin nod-android [redacted]" to ReviewBlock.Withheld,
            "Pin nod-android and…" to ReviewBlock.Incomplete,
            "Pin nod-android and..." to ReviewBlock.Incomplete,
            "" to ReviewBlock.Incomplete,
            "Can Nod check your profile?" to ReviewBlock.Mismatch,
            "Pin nod-android?" + " x".repeat(2_000) to ReviewBlock.Incomplete,
            "Pin n\u0435w-repo?" to ReviewBlock.Malformed,
            "Pin nod\u202Eandroid?" to ReviewBlock.Malformed,
        )
        for ((text, block) in cases) assertEquals(text.take(60), block, pin(text = text).reviewBlock)
        val request = pin().approval!!
        for (bad in listOf(request.copy(bodyCut = true), request.copy(cardQuestion = "Delete the repository?"),
            request.copy(decline = "Don't pay"), request.copy(app = "Github"), request.copy(slug = "github")))
            assertTrue(bad.toString(), pin().copy(approval = bad).computerOnly)
        assertTrue(pin().copy(role = "user").computerOnly)
    }

    @Test fun aPinCodeIsStillASecret() {
        for (text in listOf("Enter your PIN", "pin 1234", "pin code for the repository", "Your pin is 1234", "card pin", "Type the pin for this profile"))
            assertFalse(text, safeApprovalText(text))
        assertTrue(safeApprovalText("Pin repository"))
    }

    @Test fun theNoticeNamesTheRuleAndNotTheContent() {
        val blocked = pin(text = "Pin nod-android with password hunter2")
        val reason = checkNotNull(approvalNotice("", blocked.reviewBlock).reason)
        assertTrue("sensitive" in reason)
        assertFalse("hunter2" in reason || "password" in reason)
        val reasons = ReviewBlock.entries.map { approvalNotice("", it).reason }
        assertEquals(reasons.size, reasons.toSet().size)
    }

    @Test fun aWaitingTaskAndItsCardAreOneItem() {
        // Two approvals and the two tasks that wait on them read as "4 need you".
        val one = pin(1, text = "Pin nod-android?")
        val two = pin(2, text = "Pin nod-web?")
        val busy = home(one, two).copy(tasks = listOf(task(1, one.id), task(2, two.id)))
        assertEquals(2, busy.waiting().count)
        assertEquals(2, busy.inboxItems().count { it.pending })
        assertEquals(mapOf(NodTab.Chat to NavBadge(2)), navBadges(busy, null))
        val linked = one.copy(work = Work("task", task(1).id))
        assertEquals(1, home(linked).copy(tasks = listOf(task(1))).waiting().count)
        assertEquals("a task with no card here still counts", 3, busy.copy(tasks = busy.tasks + task(3)).waiting().count)
        assertEquals(2, alerts(busy.tasks, busy.messages, false).size)
    }

    @Test fun repeatedRequestsShowOnceAndKeepTheirOwnAnswers() {
        val old = pin(1)
        val new = pin(2)
        val asked = home(old, new)
        assertEquals(listOf(new.id), asked.waiting().cards.map { it.id })
        assertEquals(setOf(old.id), asked.askedAgain())
        assertEquals(listOf(new.id), alerts(emptyList(), asked.messages, false).map { it.message })
        // Answering the newer request never answers the older one.
        val after = asked.copy(answered = mapOf(new.id to "Approve"))
        assertEquals(listOf(old.id), after.waiting().cards.map { it.id })
        assertTrue(after.askedAgain().isEmpty())
        assertEquals("different words are different requests", 2, home(old, pin(2, text = "Pin nod-web?")).waiting().count)
    }

    @Test fun oneApprovalOnTwoMessagesIsAnsweredFromTheNewest() {
        val old = pin(1)
        val copy = old.copy(id = id(50))
        val both = home(old, copy)
        assertEquals(1, both.waiting().count)
        assertNull(both.approvalRequest(old, true))
        assertNotNull(both.approvalRequest(copy, true))
        val changed = copy.copy(text = "Pin nod-web?")
        assertNull("copies that disagree are refused", home(old, changed).approvalRequest(changed, true))
    }

    @Test fun settledCardsStopCounting() {
        val card = pin()
        val waits = home(card).copy(tasks = listOf(task(1, card.id)))
        assertEquals(0, waits.copy(answered = mapOf(card.id to "Approve")).waiting().count)
        for (state in listOf("working", "done", "declined"))
            assertEquals(state, 0, waits.copy(messages = listOf(card.copy(approval = card.approval!!.copy(state = state)))).waiting().count)
        // The approval lapsed but the task still waits on the owner.
        val expired = waits.copy(messages = listOf(card.copy(approval = card.approval!!.copy(state = "expired"))))
        assertEquals(1, expired.waiting().tasks.size)
        val closed = card.copy(interaction = Interaction(id(70), "expired"))
        assertEquals(ReviewBlock.Closed, closed.reviewBlock)
        assertEquals(0, home(closed).waiting().count)
    }

    @Test fun theNotificationApprovesTheSameRequestAsChat() {
        val card = pin()
        val state = Snapshot(id(900), listOf(card), emptyList())
        val alert = alerts(emptyList(), state.messages, false).single()
        assertEquals(listOf(AlertAction.Approve, AlertAction.Decline), alert.actions)
        assertEquals("Pin repository", alert.title)
        assertEquals(question, alert.body)
        for (action in listOf(AlertAction.Approve, AlertAction.Decline)) {
            val target = checkNotNull(alert.target(state, id(901), action))
            val review = checkNotNull(state.resolveAlert(target, state.messages))
            assertEquals(home(card).approvalRequest(card, action == AlertAction.Approve)?.path, review.request()?.path)
            val edited = state.copy(messages = listOf(card.copy(text = "Pin nod-web?")))
            assertNull("an edited request needs a new review", edited.resolveAlert(target, edited.messages))
        }
        val blocked = alerts(emptyList(), listOf(pin(text = "Pin nod-android with password hunter2")), false).single()
        assertTrue(blocked.actions.isEmpty())
        assertFalse("hunter2" in blocked.body + blocked.title)
    }
}
