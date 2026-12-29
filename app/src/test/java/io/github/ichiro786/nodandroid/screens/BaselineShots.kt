package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import org.junit.Test

/** The screens the owner reviews, drawn at phone width. */
class BaselineShots : ScreenRig() {
    @Test fun chat() { launch(); await("On it."); shot("chat-idle") }

    @Test fun working() {
        host.turns = """[{"id":"${uuid(95)}","status":"running","source":"user"}]"""
        host.activity = """[{"turnId":"${uuid(95)}","since":"${Fixtures.ago(1)}","doing":"tool","tool":"Reading Pricing 2027"}]"""
        launch(); await("Reading Pricing"); shot("chat-working")
    }

    @Test fun drawer() { launch(); rule.onNodeWithContentDescription("Open menu").performClick(); shot("drawer") }

    @Test fun activity() { launch(); rule.onNodeWithContentDescription("Activity").performClick(); await("18.40"); shot("activity") }
    @Test fun tasks() { launch(); rule.onNodeWithContentDescription("Tasks").performClick(); await("Brightline"); shot("tasks") }
    @Test fun settings() { launch(); rule.onNodeWithContentDescription("Open Settings").performClick(); await("Approval rules"); shot("settings") }

    @Test fun models() {
        launch(); rule.onNodeWithContentDescription("Open Settings").performClick()
        rule.onNodeWithText("Model").performClick(); await("Your models"); shot("models")
    }

    @Test fun longPress() {
        launch(); await("Parkside Dental has")
        rule.onNodeWithText("Parkside Dental has", substring = true, useUnmergedTree = true).performTouchInput { longClick() }
        shot("long-press")
    }

    @Test fun reactions() {
        host.overrides["tasks"] = "[]"
        launch(); await("Parkside Dental has")
        rule.onNodeWithText("Parkside Dental has", substring = true, useUnmergedTree = true).performTouchInput { longClick() }
        shot("reactions")
        rule.onNodeWithContentDescription("All emoji").performClick(); await("Hold an emoji"); shot("reaction-picker")
    }
}
