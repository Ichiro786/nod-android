package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import org.junit.Test

/** Nod at work: the reply on its way, and the sheet that grows out of the avatar. */
class AgentShots : ScreenRig() {
    private fun working(tool: String?, task: Boolean = false, site: String? = null, recent: String = "[]") {
        host.turns = """[{"id":"${uuid(95)}","status":"running","source":"user"}]"""
        host.activity = """[{"turnId":"${uuid(95)}","since":"${Fixtures.ago(1)}",${if (task) "\"taskId\":\"${uuid(96)}\"," else ""}
            ${if (tool == null) "\"doing\":\"model\"" else "\"doing\":\"tool\",\"tool\":\"$tool\""}${if (site == null) "" else ",\"site\":\"$site\""},"recent":$recent}]"""
    }

    private val steps = """[{"id":"a","summary":"Nod’s browser: click","site":"parkside.example"},{"id":"b","summary":"Nod’s browser: open","site":"parkside.example"},{"id":"c","summary":"Searched the web"}]"""

    @Test fun replyDots() { working(null); launch(); await("On it."); shot("reply-dots") }

    @Test fun replyDotsForATask() { working("Using Nod’s browser", task = true, site = "parkside.example"); launch(); assertDots("Using Nod’s browser"); shot("reply-dots-task") }

    @Test fun activitySheet() {
        working("Using Nod’s browser", task = true, site = "parkside.example", recent = steps)
        launch(); assertDots("Using Nod’s browser")
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        await("Activity"); rule.onNodeWithText("Activity").performClick()
        await("Model and reasoning"); await("Now"); await("Clicked"); shot("agent-activity")
    }

    @Test fun browserSheet() {
        working("Using Nod’s browser", task = true, site = "parkside.example", recent = steps)
        host.overrides["browser"] = Fixtures.browsing; host.pictures["browser/screen"] = clinicPage()
        launch(); assertDots("Using Nod’s browser")
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        await("Nod is driving"); shot("agent-browser")
    }

    @Test fun workTab() {
        launch(); await("On it.")
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        await("Working on"); rule.onNodeWithText("Work").performClick(); await("All tasks"); shot("agent-work")
    }

    /** A page is only captured while it is being looked at. */
    @Test fun nothingIsCapturedUntilTheBrowserIsOpen() {
        working("Using Nod’s browser", task = true, site = "parkside.example", recent = steps)
        host.overrides["browser"] = Fixtures.browsing; host.pictures["browser/screen"] = clinicPage()
        launch(); await("Watch"); settle()
        org.junit.Assert.assertFalse(host.requests.any { it.first == "GET browser/screen" })
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        await("Nod is driving")
        pump({ "The visible Browser pane never requested a frame" }) {
            host.requests.any { it.first == "GET browser/screen" }
        }
    }

    @Test fun growingOutOfTheAvatar() {
        launch(); await("On it."); rule.mainClock.autoAdvance = false
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        repeat(4) { rule.mainClock.advanceTimeBy(64); com.github.takahirom.roborazzi.captureScreenRoboImage("${System.getProperty("nod.screens")}/agent-grow-$it.png") }
        rule.mainClock.autoAdvance = true
    }

    @Test fun closingIntoTheHeader() {
        launch(); await("On it.")
        rule.onNode(hasClickLabel("See what Nod is doing")).performClick()
        await("Model and reasoning")
        settle()
        rule.mainClock.autoAdvance = false
        try {
            rule.onNodeWithContentDescription("Close").performClick()
            repeat(7) { frame ->
                rule.mainClock.advanceTimeBy(64)
                com.github.takahirom.roborazzi.captureScreenRoboImage("${System.getProperty("nod.screens")}/agent-close-$frame.png")
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        settle()
        rule.onNodeWithText("Model and reasoning").assertDoesNotExist()
        rule.onNode(hasClickLabel("See what Nod is doing")).assertIsDisplayed()
    }

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label is $label") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == label
    }}
