package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.ProfilePreferences
import io.github.ichiro786.nodandroid.data.cameraTarget
import io.github.ichiro786.nodandroid.data.profileScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileShots : ScreenRig() {
    @Test fun photoImportKeepsOnlyABoundedSquareOnThisMachine() = runBlocking {
        val context = rule.activity
        val uri = cameraTarget(context, video = false)
        val source = android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888)
        source.eraseColor(android.graphics.Color.BLUE)
        checkNotNull(context.contentResolver.openOutputStream(uri)).use {
            check(source.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        val machine = "https://photo.example:443"
        val local = ProfilePreferences(context, machine)
        local.changePhoto(uri)
        val bytes = checkNotNull(ProfilePreferences(context, machine).records.first().photo)
        val stored = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(320, stored.width)
        assertEquals(320, stored.height)
        assertEquals(null, ProfilePreferences(context, "https://other.example:443").records.first().photo)
        local.changePhoto(null)
        assertEquals(null, local.records.first().photo)
    }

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
