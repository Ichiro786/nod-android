package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import org.junit.Test

/** Every screen behind the four tabs, at phone width. */
class SecondaryShots : ScreenRig() {
    private fun settings() { rule.onNodeWithContentDescription("Open Settings").performClick(); await("Approval rules") }
    /** The drawer lists some of the same names off screen. */
    private fun tap(text: String) = rule.onAllNodesWithText(text).onFirst().performClick()
    private fun down(text: String) = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction())
        .onFirst().performScrollToNode(hasText(text, substring = true))

    @Test fun settingsMore() { launch(); settings(); down("Feedback"); shot("settings-more") }

    @Test fun models() {
        launch(); settings(); rule.onNodeWithText("Model").performClick(); await("Your models"); shot("models-overview")
        rule.onNodeWithText("Choose chat model").performClick(); await("GPT main"); shot("models-pick")
    }

    @Test fun providers() {
        launch(); settings(); rule.onNodeWithText("Model").performClick(); await("Your models")
        rule.onNodeWithText("Add a provider").performScrollTo().performClick(); await("Featured"); shot("models-providers")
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
