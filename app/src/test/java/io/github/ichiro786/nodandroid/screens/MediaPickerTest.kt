package io.github.ichiro786.nodandroid.screens

import androidx.activity.BackEventCompat
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class MediaPickerTest : ScreenRig() {
    private fun frame(name: String) = captureScreenRoboImage("${System.getProperty("nod.screens")}/$name.png")
    private fun plus() = rule.onNodeWithContentDescription("Attachments and chat options").performClick()
    private fun choose(n: Int) = rule.onNodeWithContentDescription("Select IMG_${2000 + n}.jpg").performClick()
    private fun open(appearance: Appearance = Appearance(), dark: Boolean = false) {
        launch(appearance, dark); await("On it."); plus(); await("Today"); settle()
    }

    @Test fun modelRowOpensReasoningSheet() {
        open()
        rule.onNodeWithText("Model and reasoning").performClick()
        await("Claude Sonnet")
        settle()
        rule.onNodeWithText("Photos").assertDoesNotExist()
        rule.onNodeWithText("Model and reasoning").assertExists()
    }

    @Test fun plusOpensIntoGlassAndBackFoldsIt() {
        launch(); await("On it.")
        plus()
        for (at in 1..4) { step(3); frame("picker-open-$at") }
        settle(); shot("picker-light")
        rule.onNodeWithText("Message Nod").assertDoesNotExist()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.run {
            dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT))
            dispatchOnBackProgressed(BackEventCompat(400f, 900f, .6f, BackEventCompat.EDGE_LEFT))
        } }
        step(3); frame("picker-back")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settle(); rule.onNodeWithText("Photos").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        step(4); frame("picker-close"); settle()
        rule.onNodeWithText("Photos").assertDoesNotExist()
        rule.onNodeWithText("Message Nod").assertExists()
    }

    @Test fun choosingNumbersThemAndSendGoesThroughTheComposer() {
        host.overrides["uploads"] = """{"id":"${uuid(900)}","name":"IMG_2001.jpg","mimeType":"image/jpeg"}"""
        launch(); await("On it.")
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("These two")
        plus(); await("Today"); settle()
        choose(1); choose(0); settle(); shot("picker-tray")
        rule.onNodeWithContentDescription("Chosen, number 1").assertExists()
        rule.onNodeWithContentDescription("Chosen, number 2").assertExists()
        rule.onAllNodesWithText("These two").onFirst().assertExists()
        rule.onNodeWithContentDescription("Chosen, number 1").performClick(); settle()
        rule.onNodeWithContentDescription("Chosen, number 2").assertDoesNotExist()
        rule.onNodeWithContentDescription("Send 1 file").performClick(); settle()
        // Nothing here can be read, so this file fails on its own and says why; the words are still in the composer.
        await("can’t be read"); shot("picker-upload-failed")
        rule.onNodeWithText("These two").assertExists()
        rule.onNodeWithText("Not sent yet. Retry or remove what failed.").assertExists()
        assertTrue(host.requests.none { it.first == "POST messages" })
        rule.onNodeWithContentDescription("Remove IMG_2000.jpg").performClick(); settle()
        rule.onNodeWithText("Not sent yet. Retry or remove what failed.").assertDoesNotExist()
    }

    @Test fun draggingExpandsAndThrowsAway() {
        open(Appearance(amoled = true), dark = true); shot("picker-amoled")
        rule.onNodeWithContentDescription("Attachment sheet").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Half open"))
        rule.onNodeWithContentDescription("Attachment sheet").performTouchInput { swipe(center, center.copy(y = center.y - 900f), 200) }
        settle(); shot("picker-expanded")
        rule.onNodeWithContentDescription("Attachment sheet").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Expanded"))
        rule.onNodeWithContentDescription("Attachment sheet").performTouchInput { swipe(center, center.copy(y = center.y + 1900f), 200) }
        settle(2_000)
        rule.onNodeWithText("Photos").assertDoesNotExist()
    }

    @Test fun tappingPreviewsAndHoldingPeeks() {
        open(dark = true)
        rule.onNodeWithContentDescription("Photo, IMG_2002.jpg").performTouchInput { down(center.copy(y = height * .8f, x = width * .3f)); advanceEventTime(600) }
        settle(700); frame("picker-peek")
        rule.onNodeWithContentDescription("Photo, IMG_2002.jpg").performTouchInput { up() }
        settle()
        rule.onNodeWithContentDescription("Photo, IMG_2002.jpg").performTouchInput { click(center.copy(y = height * .8f, x = width * .3f)) }
        step(5); frame("picker-preview-opening"); settle(); shot("picker-preview")
        rule.onNodeWithText("IMG_2002.jpg").assertExists()
        rule.onNodeWithText("Select").performClick(); settle()
        rule.onNodeWithText("Selected").assertExists()
        rule.onNodeWithText("Done").performClick(); settle()
        rule.onNodeWithContentDescription("Chosen, number 1").assertExists()
    }

    @Test fun accessIsExplainedFirstAndNeverRequired() {
        media.allowed = MediaAccess.None
        launch(); await("On it."); plus(); await("Pick photos without leaving Nod"); shot("picker-rationale")
        rule.onNodeWithText("Use Android’s picker").assertExists()
        rule.onNodeWithText("Files").performClick(); settle(); shot("picker-files")
        rule.onNodeWithText("Browse this phone").assertHasClickAction()
        rule.onNodeWithText("Camera").performClick(); settle(); shot("picker-camera")
        rule.onNodeWithText("Take a photo").assertHasClickAction()
    }

    @Test fun someAccessAndNoResultsAreSaidPlainly() {
        media.allowed = MediaAccess.Partial
        open(); shot("picker-partial")
        rule.onNodeWithText("Manage").assertHasClickAction()
        rule.onNodeWithContentDescription("Search").performClick(); settle()
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput("passport"); settle()
        await("Nothing called “passport”"); shot("picker-no-results")
    }

    @Test fun tappingContinueOnABlockedPhoneKeepsTheSheetAndDraft() {
        resultOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    throw SecurityException("Permission activity disabled")
                }
            }
        }
        media.allowed = MediaAccess.None
        launch(); await("On it.")
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Keep this draft")
        plus(); await("Pick photos without leaving Nod")
        rule.onNodeWithText("Continue").performClick()
        await("Can’t open photo permissions"); shot("picker-blocked")
        rule.onNodeWithText("Use Android’s picker").performClick(); await("photo picker isn’t available")
        rule.onNodeWithText("Files").performClick(); await("Browse this phone")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle(); rule.onNodeWithText("Keep this draft").assertExists()
    }

    @Test fun duplicateProviderRowsDoNotCrashLazyGrid() {
        media.duplicateRow = true
        open()
        choose(0); settle()
        rule.onNodeWithContentDescription("Chosen, number 1").assertExists()
    }

    @Test fun aRevokedGrantAndBrokenPermissionActivityLeaveAlternatives() {
        val library = io.github.ichiro786.nodandroid.ui.picker.PickerLibrary(media)
        library.launchExternal("Use Files") { throw android.content.ActivityNotFoundException() }
        assertEquals("Use Files", library.problem)
        media.unreadable = true
        val uris = (0..2).map { android.net.Uri.parse("content://media/image/$it") }
        val files = kotlinx.coroutines.runBlocking { library.readSelection(uris) }
        assertEquals(listOf(uris[0], uris[2]), files.map { it.uri })
        assertTrue(library.problem?.contains("couldn’t be read") == true)
    }

    @Test fun anEmptyLibrarySaysSo() {
        media.count = 0
        launch(); await("On it."); plus(); await("No photos on this phone"); shot("picker-empty")
    }
}
