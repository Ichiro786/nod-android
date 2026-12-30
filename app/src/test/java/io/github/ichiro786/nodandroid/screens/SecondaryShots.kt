package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import org.junit.Test

/** Every screen behind the four tabs, at phone width. */
class SecondaryShots : ScreenRig() {
    private fun settings() { rule.onNodeWithContentDescription("Open Settings").performClick(); await("Approval rules") }
    /** The drawer lists some of the same names off screen. */
    private fun tap(text: String) = rule.onAllNodesWithText(text).onFirst().performClick()
    private fun down(text: String) = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction())
        .onFirst().performScrollToNode(hasText(text, substring = true))

    @Test fun hostControlsWithoutCapabilities() {
        launch(); settings(); down("Host controls"); tap("Host controls"); await("MCP access by bot")
        shot("host-controls-disabled")
    }

    @Test fun conversationOptions() {
        launch(); settings(); down("Conversation"); tap("Conversation"); await("Reset conversation")
        shot("conversation-options")
    }

    @Test fun optionalCampaigns() {
        launch(); settings(); down("Welcome and surveys"); tap("Welcome and surveys")
        shot("campaign-options")
    }

    @Test fun settingsMore() { launch(); settings(); down("Feedback"); shot("settings-more") }

    @Test fun models() {
        launch(); settings(); rule.onNodeWithText("Model").performClick(); await("Your models"); shot("models-overview")
        rule.onNodeWithText("Choose chat model").performClick(); await("GPT main"); shot("models-pick")
    }

    @Test fun providers() {
        launch(); settings(); rule.onNodeWithText("Model").performClick(); await("Your models")
        // The row answers only once the models request is done.
        rule.onNodeWithText("Add a provider").performScrollTo()
        pump({ "Add a provider stayed disabled" }) { runCatching { rule.onNodeWithText("Add a provider").assertIsEnabled() }.isSuccess }
        rule.onNodeWithText("Add a provider").performClick(); await("Featured"); shot("models-providers")
    }

    @Test fun apps() {
        launch(); settings(); tap("Apps and channels"); await("Gmail"); shot("apps")
        down("Where Nod talks to you"); shot("apps-channels")
    }

    @Test fun trust() {
        launch(); rule.onNodeWithContentDescription("Trust").performClick(); await("Tell it once"); shot("trust-memory")
        rule.onNodeWithText("Vault").performClick(); await("parksidedental"); shot("trust-vault")
        rule.onNodeWithText("Rules").performClick(); await("Save rules"); shot("trust-rules")
    }

    /** The swipe shows Forget; only a tap and a yes forget anything. */
    @Test fun forgettingANoteTakesASwipeATapAndAYes() {
        launch(); rule.onNodeWithContentDescription("Trust").performClick(); await("Tell it once")
        val row = rule.onAllNodesWithText("No calls before", substring = true).onFirst()
        row.performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-20.dp.toPx(), 0f)) } }
        step(2); shot("trust-forget"); row.performTouchInput { up() }; settle()
        assert(host.requests.none { it.first.startsWith("DELETE") })
        rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width - 48.dp.toPx(), row.fetchSemanticsNode().boundsInRoot.center.y)) }
        await("Forget this note?"); rule.onAllNodesWithText("Forget").onLast().performClick()
        pump { host.requests.any { it.first.startsWith("DELETE memory/notes/") } }
    }

    @Test fun vaultEntry() {
        launch(dark = true); rule.onNodeWithContentDescription("Trust").performClick(); await("Tell it once")
        rule.onNodeWithText("Vault").performClick(); await("Used once"); shot("trust-vault-dark")
        tap("parksidedental.com"); await("Where it was used"); await("sam@example.com"); shot("trust-vault-entry")
        assert(host.requests.none { it.first.endsWith("/password") }) { "A password is only asked for after a fingerprint" }
    }

    @Test fun vaultCard() {
        launch(); rule.onNodeWithContentDescription("Trust").performClick(); await("Tell it once")
        rule.onNodeWithText("Vault").performClick(); await("ending 4242")
        tap("Visa ending 4242"); await("Sam Example"); await("Expired"); shot("trust-vault-card")
        assert(host.requests.none { it.first.endsWith("/card-number") })
    }

    @Test fun localFiles() {
        launch(); settings()
        val label = "Files on your computer"
        down(label)
        rule.onNodeWithText(label).performScrollTo().performClick()
        await("/Users/sam/Taxes"); shot("local-files")
    }

    @Test fun artifacts() { launch(); settings(); tap("Artifacts"); await("Pricing 2027"); shot("artifacts") }

    @Test fun scheduled() {
        launch(); rule.onNodeWithContentDescription("Tasks").performClick(); await("Brightline")
        rule.onNodeWithText("Scheduled").performClick(); await("Friday invoice sweep"); await("Ideas from your messages"); shot("tasks-scheduled")
        rule.onNodeWithContentDescription("New work").performClick(); shot("tasks-menu")
    }

    @Test fun pausesASchedule() {
        launch(); rule.onNodeWithContentDescription("Tasks").performClick(); await("Brightline")
        rule.onNodeWithText("Scheduled").performClick(); await("Weekday calendar check"); await("Weekdays at")
        rule.onNodeWithContentDescription("Pause Weekday calendar check").performClick()
        rule.waitUntil(5_000) { host.requests.any { it.first.startsWith("PATCH schedules/") && "\"enabled\":false" in it.second } }
    }

    private fun detail() {
        launch(); rule.onNodeWithContentDescription("Tasks").performClick(); await("Brightline")
        tap("Book the dentist for Saturday"); await("Started")
    }

    @Test fun taskDetail() {
        host.overrides["browser"] = Fixtures.browsing; host.pictures["browser/screen"] = clinicPage()
        detail(); await("Live view"); await("So far"); shot("task-detail")
        down("What Nod did"); shot("task-detail-more")
        down("Live view"); rule.onNodeWithText("Live view").performClick(); await("Watching only"); shot("task-live")
    }

    /** Another task's page, or no page at all, is never passed off as this one's. */
    @Test fun noLiveViewWithoutProof() {
        host.overrides["browser"] = Fixtures.browsing.replace("Book the dentist for Saturday", "Prep the Harbor Health call")
        host.pictures["browser/screen"] = clinicPage()
        detail(); await("So far")
        rule.waitUntil(5_000) { host.requests.any { it.first == "GET browser" } }; settle()
        rule.onNodeWithText("Live view").assertDoesNotExist()
        rule.onNodeWithContentDescription("Stop this task").assertExists()
        assert(host.requests.none { it.first == "GET browser/screen" })
    }

    @Test fun skills() { launch(); settings(); down("Skills"); rule.onNodeWithText("Skills").performClick(); settle(); shot("skills") }
    @Test fun notifications() { launch(); settings(); rule.onNodeWithText("Notifications").performClick(); settle(); shot("notifications") }
    @Test fun voice() { launch(); settings(); down("Voice & audio"); rule.onNodeWithText("Voice & audio").performClick(); settle(); shot("voice") }
}
