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
        for (text in listOf(question, "Pin Ichiro786/nod-android to your profile?", "Pin repository nod-android?", "Pin the nod-android repository?",
            "Pin dotfiles to your GitHub profile?", "Can Nod pin “nod-android” to your GitHub profile?",
            "Do you want me to pin the repository named nod-android to the top of your GitHub profile?",
            "Nod wants to pin 2 repositories to your GitHub profile: nod-android and nod-web.",
            "Pin Ichiro786/nod-android and Ichiro786/nod-web?", "Pin https://github.com/Ichiro786/nod-android?")) {
            val card = pin(text = text)
            assertNull(text, card.reviewBlock)
            assertEquals(ChatRow.Approval, card.row)
            assertNotNull(text, home(card).approvalRequest(card, true))
        }
        val request = checkNotNull(home(pin()).approvalRequest(pin(), true))
        assertEquals("messages", request.path)
        assertTrue(pin().approval!!.id in request.body.toString())
    }

    @Test fun onlyTheShortListOfEditsCanBeAnswered() {
        for (verb in listOf("Pin", "Unpin", "Star", "Unstar"))
            assertNull(verb, pin(title = "$verb repository", text = "$verb the repository nod-android?").reviewBlock)
        // These can overwrite content or act on more than the words say.
        for (title in listOf("Create issue", "Update readme", "Update file", "Edit page", "Rename branch", "Add label", "Follow user", "Pin message"))
            assertTrue(title, pin(title = title, text = "$title in Ichiro786/nod-android?").computerOnly)
    }

    /** Opus review, P1-1. A question that only repeats the title doesn't say what will change. */
    @Test fun aQuestionWithoutATargetIsIncomplete() {
        for (text in listOf("Pin repository?", "Pin this repository?", "Pin it to your GitHub profile?", "Pin the selected repository?",
            "Pin your most-used repository?", "Pin 2 repositories on your GitHub profile?", "Pin 3 repositories: nod-android and nod-web?",
            "Pin repository settings?")) {
            val card = pin(text = text)
            assertTrue(text, card.reviewBlock in setOf(ReviewBlock.Incomplete, ReviewBlock.Unclear))
            assertNull(text, home(card).approvalRequest(card, true))
            assertTrue(text, alerts(emptyList(), listOf(card), false).single().actions.isEmpty())
        }
        assertEquals(ReviewBlock.Incomplete, pin(text = "Pin repository?").reviewBlock)
        for (title in listOf("Update file", "Create issue")) assertTrue(title, pin(title = title, text = "$title?").computerOnly)
    }

    /** Opus review, P1-2. Every pair was answerable on the phone in 1a563a9. */
    @Test fun aSecondActionOrAnotherActionStaysOnTheComputer() {
        val cases = listOf(
            "Pin repository" to "Pin nod-android, then drop the production database?",
            "Pin repository" to "Pin nod-android and run the cleanup script on your server?",
            "Pin repository" to "Pin nod-android and disable branch rules on main?",
            "Create issue" to "Create an issue and make nod-android public?",
            "Create issue" to "Create an issue and add octocat as an admin collaborator?",
            "Update readme" to "Update the readme and execute rm -rf on the host?",
            "Create page" to "Create a page and forward your inbox to bob?",
            "Star repository" to "Start the nightly production job?",
            "Add label" to "Address every open ticket by closing it?",
            "Update nameservers" to "Update nameservers for example.com?",
            "Create tunnel" to "Create tunnel to nod-android?",
            "Add firewall exception" to "Add firewall exception for nod-android?",
            // The same gaps without a conjunction, and with words no list of risky terms would hold.
            "Pin repository" to "Pin the repository nod-android by wiring funds?",
            "Pin repository" to "Pin the repository nod-android. Disable branch rules.",
            "Pin repository" to "Pin the repository nod-android\nDrop the database",
            "Pin repository" to "Pin the repository nod-android and re-run on GitHub?",
            "Pin repository" to "Unpin the repository nod-android?",
            "Unpin repository" to "Pin the repository nod-android?",
            "Pin repository" to "Star the repository nod-android?",
            "Pin repository" to "Pin nod-android?",
            "Pin repository nod-web" to "Pin the repository nod-android?",
            "Pin repository settings" to "Pin the repository nod-android?",
        )
        for ((title, text) in cases) {
            val card = pin(title = title, text = text)
            assertTrue("$title / $text", card.computerOnly)
            assertNull("$title / $text", home(card).approvalRequest(card, true))
        }
        // The card's headline is held to the same rules as the message.
        for (headline in listOf("Pin repository?", "Pin nod-android, then drop the production database?", "Start the nightly job?",
            "Pin the repository nod-web?")) {
            val card = pin().let { it.copy(approval = it.approval!!.copy(cardQuestion = headline)) }
            assertTrue(headline, card.computerOnly)
        }
        assertNull(pin().let { it.copy(approval = it.approval!!.copy(cardQuestion = question)) }.reviewBlock)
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
        val one = pin(1)
        val two = pin(2, text = "Pin the repository nod-web to your GitHub profile?")
        val busy = home(one, two).copy(tasks = listOf(task(1, one.id), task(2, two.id)))
        assertEquals(2, busy.waiting().count)
        assertEquals(2, busy.inboxItems().count { it.pending })
        assertEquals(mapOf(NodTab.Chat to NavBadge(2)), navBadges(busy, null))
        val linked = one.copy(work = Work("task", task(1).id))
        assertEquals(1, home(linked).copy(tasks = listOf(task(1))).waiting().count)
        assertEquals("a task with no card here still counts", 3, busy.copy(tasks = busy.tasks + task(3)).waiting().count)
        assertEquals(2, alerts(busy.tasks, busy.messages, false).size)
    }

    /** Opus review, P2-1. The host may have withheld what sets two requests apart. */
    @Test fun similarRequestsEachShowAndCount() {
        val old = pin(1)
        val new = pin(2)
        val asked = home(old, new)
        assertEquals(listOf(old.id, new.id), asked.waiting().cards.map { it.id })
        assertTrue(asked.askedAgain().isEmpty())
        assertEquals(setOf(old.id, new.id), alerts(emptyList(), asked.messages, false).map { it.message }.toSet())
        for (card in listOf(old, new)) assertNotNull(asked.approvalRequest(card, true))
        // Answering one never answers or hides the other.
        val after = asked.copy(answered = mapOf(new.id to "Approve"))
        assertEquals(listOf(old.id), after.waiting().cards.map { it.id })
    }

    @Test fun oneApprovalOnTwoMessagesIsAnsweredFromTheNewest() {
        val old = pin(1)
        val copy = old.copy(id = id(50))
        val both = home(old, copy)
        assertEquals(1, both.waiting().count)
        assertEquals(setOf(old.id), both.askedAgain())
        assertNull(both.approvalRequest(old, true))
        assertNotNull(both.approvalRequest(copy, true))
        val changed = copy.copy(text = "Pin the repository nod-web to your GitHub profile?")
        assertNull("copies that disagree are refused", home(old, changed).approvalRequest(changed, true))
    }

    /** Opus review, P2-2. A refused tap has to say why. */
    @Test fun aConflictIsExplained() {
        val card = pin()
        val changed = card.copy(id = id(50), text = "Pin the repository nod-web to your GitHub profile?")
        assertTrue("copies" in home(card, changed).answerConflict(changed)!!)
        val step = Interaction(id(70), "open")
        val one = pin(1).copy(interaction = step)
        val two = pin(2).copy(interaction = step)
        assertNull(home(one, two).approvalRequest(two, true))
        assertNotNull(home(one, two).answerConflict(two))
        assertTrue("loading" in home(card).copy(thread = "").answerConflict(card)!!)
        // Nothing to explain when it can be answered, or when it is already settled.
        assertNull(home(card).answerConflict(card))
        assertNull(home(card).copy(answered = mapOf(card.id to "Approve")).answerConflict(card))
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
            val edited = state.copy(messages = listOf(card.copy(text = "Pin the repository nod-web to your GitHub profile?")))
            assertNull("an edited request needs a new review", edited.resolveAlert(target, edited.messages))
        }
        val blocked = alerts(emptyList(), listOf(pin(text = "Pin nod-android with password hunter2")), false).single()
        assertTrue(blocked.actions.isEmpty())
        assertFalse("hunter2" in blocked.body + blocked.title)
    }
}
