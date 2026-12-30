package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.ProfilePreferences
import io.github.ichiro786.nodandroid.data.profileScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileShots : ScreenRig() {
    @Test fun localProfileAndMachine() {
        launch(dark = true)
        val key = requireNotNull(profileScope(repository.home.value.origin))
        val store = ProfilePreferences(rule.activity, key)
        val before = runBlocking { store.records.first() }
        try {
            rule.onNodeWithContentDescription("Open Settings").performClick()
            await("Apps and channels")
            rule.onNodeWithContentDescription("Edit profile").performClick()
            await("Your profile")
            rule.onNodeWithText("Sign in with Google").assertHasNoClickAction()
            rule.onNodeWithText("Add photo").assertHasClickAction()
            fun rename(field: String, value: String) {
                rule.onNodeWithText(field).performClick()
                await("Leave blank")
                rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(value)
                rule.onNodeWithText("Save").performClick()
                pump { rule.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty() }
                await(value)
            }
            rename("Display name", "Avery")
            rename("Machine name", "Studio Mac")
            shot("local-profile")
            val saved = runBlocking { ProfilePreferences(rule.activity, key).records.first() }
            assertEquals("Avery", saved.name)
            assertEquals("Studio Mac", saved.alias)
        } finally {
            runBlocking {
                store.rename(false, before.name.orEmpty())
                store.rename(true, before.alias.orEmpty())
            }
        }
    }
}
