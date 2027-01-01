package io.github.ichiro786.nodandroid.screens

import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.test.*
import androidx.core.app.ActivityOptionsCompat
import io.github.ichiro786.nodandroid.data.ProfilePreferences
import io.github.ichiro786.nodandroid.data.cameraTarget
import io.github.ichiro786.nodandroid.data.profileScope
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

class ProfileShots : ScreenRig() {
    @Test fun photoPickerLaunchFailureFallsBackInsteadOfCrashing() {
        var fallback = false
        assertTrue(io.github.ichiro786.nodandroid.ui.screens.launchProfilePhotoPicker(
            primary = { throw IllegalStateException("late registration") },
            fallback = { fallback = true },
        ))
        assertTrue(fallback)
        assertFalse(io.github.ichiro786.nodandroid.ui.screens.launchProfilePhotoPicker(
            primary = { throw SecurityException("blocked") },
            fallback = { throw android.content.ActivityNotFoundException() },
        ))
    }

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

    @Test fun settingsShowsImagesWithoutLaunchingAnActivityAndSurvivesBlockedFiles() {
        var launches = 0
        resultOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    launches++
                    throw SecurityException("Files disabled")
                }
            }
        }
        media.count = 2
        launch()
        val store = ProfilePreferences(rule.activity, requireNotNull(profileScope(repository.home.value.origin)))
        runBlocking { store.changePhoto(null) }
        rule.onNodeWithContentDescription("Open Settings").performClick()
        await("Apps and channels")
        rule.onNodeWithContentDescription("Edit profile").performClick()
        await("Add photo")
        rule.onNodeWithText("Add photo").performClick()
        await("Choose photo")
        pump({ "Recent photo missing" }) {
            rule.onAllNodesWithContentDescription("IMG_2000.jpg").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Clip 0.mp4").assertDoesNotExist()
        assertEquals(0, launches)
        rule.onNodeWithText("Browse files").performClick()
        await("Couldn’t open Files. Try again.")
        assertEquals(1, launches)
        rule.onNodeWithText("Cancel").performClick()
        await("Add photo")
        assertNull(runBlocking { store.records.first() }.photo)
    }

    @Test fun closingTheSheetMidImportStillSavesThePhoto() {
        val source = File(rule.activity.cacheDir, "slow-photo.png")
        val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        source.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        media.allowed = io.github.ichiro786.nodandroid.data.MediaAccess.None
        SlowPhotos.file = source
        SlowPhotos.opened = CountDownLatch(1)
        SlowPhotos.release = CountDownLatch(1)
        Robolectric.buildContentProvider(SlowPhotos::class.java)
            .create(ProviderInfo().apply { authority = "slow.photos"; grantUriPermissions = true })
        resultOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    assertEquals(ActivityResultContracts.OpenDocument::class.java, contract.javaClass)
                    assertEquals(listOf("image/*"), (input as Array<*>).toList())
                    @Suppress("UNCHECKED_CAST")
                    dispatchResult(requestCode, Uri.parse("content://slow.photos/one") as O)
                }
            }
        }
        launch()
        val store = ProfilePreferences(rule.activity, requireNotNull(profileScope(repository.home.value.origin)))
        runBlocking { store.changePhoto(null) }
        try {
            rule.onNodeWithContentDescription("Open Settings").performClick()
            await("Apps and channels")
            rule.onNodeWithContentDescription("Edit profile").performClick()
            await("Your profile")
            rule.onNodeWithText("Add photo").performClick()
            await("Choose photo")
            rule.onNodeWithText("Browse files").performClick()
            pump({ "Photo never opened" }) { SlowPhotos.opened.count == 0L }
            // Back on the activity leaves Settings as well, so this covers both ways a sheet can go away.
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            pump({ "Sheet stayed open" }) { rule.onAllNodesWithText("Your profile").fetchSemanticsNodes().isEmpty() }
            assertNull(runBlocking { store.records.first() }.photo)
            SlowPhotos.release.countDown()
            pump({ "Closing the sheet lost the photo" }) { runBlocking { store.records.first() }.photo != null }
        } finally {
            SlowPhotos.release.countDown()
            runBlocking { store.changePhoto(null) }
        }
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
                rule.onNode(hasSetTextAction() and hasText(field)).performTextReplacement(value)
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

/** Holds a read open until the test lets it finish, like a photo still downloading from the cloud. */
class SlowPhotos : android.content.ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) = null
    override fun insert(uri: Uri, values: android.content.ContentValues?) = null
    override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        opened.countDown()
        release.await(20, TimeUnit.SECONDS)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    companion object {
        lateinit var file: File
        @Volatile var opened = CountDownLatch(1)
        @Volatile var release = CountDownLatch(1)
    }
}
