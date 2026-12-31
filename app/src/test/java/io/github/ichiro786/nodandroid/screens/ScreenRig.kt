package io.github.ichiro786.nodandroid.screens

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.NodApp
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal const val Phone = "w412dp-h892dp-420dpi"

/** Runs the whole app at phone width against [FakeHost] and saves what it draws. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = Phone, application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
abstract class ScreenRig {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    internal val host = FakeHost()
    internal val media = FakeMedia()
    internal var resultOwner: androidx.activity.result.ActivityResultRegistryOwner? = null
    internal lateinit var repository: NodRepository
    internal val store by lazy { PairingStore(rule.activity) }

    @Before fun keystore() = TestKeystore.install()
    @After fun leave() { if (::repository.isInitialized) repository.visible(false) }

    internal fun launch(appearance: Appearance = Appearance(), dark: Boolean = false, paired: Boolean = true, setup: Boolean = false) {
        val pair = checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48)))
        runBlocking {
            // Tests in one process share the store: an unfinished setup must not follow into the next.
            store.save(null, newPairing = false)
            if (paired) store.save(pair, newPairing = setup)
        }
        var contentReady = false
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        val owner = resultOwner ?: rule.activity
        rule.setContent {
            // Compose the initial Loading state before the main-thread restore can run.
            val repo = remember { NodRepository(store) { NodApi(it, host) }.also { repository = it } }
            NodTheme(appearance, dark) {
                androidx.compose.runtime.CompositionLocalProvider(
                    io.github.ichiro786.nodandroid.ui.picker.LocalPhoneMedia provides media,
                    androidx.activity.compose.LocalActivityResultRegistryOwner provides owner,
                ) {
                    NodApp(null, {}, repo, appearance, {}, {}, {}, onContentReady = {
                        check(repo.home.value.connection != Connection.Loading) { "Content ready while loading" }
                        contentReady = true
                    })
                }
            }
        }
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 105, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 63)).build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets)
            repository.visible(true)
        }
        pump({ "Not connected: ${repository.home.value.connection} ${host.requests.map { it.first }}" }) {
            if (paired) repository.home.value.online && repository.home.value.refreshCount > 0 else repository.home.value.connection == io.github.ichiro786.nodandroid.data.Connection.Unpaired
        }
        rule.runOnIdle {
            check(contentReady) { "No content ready callback for paired=$paired, setup=$setup" }
        }
    }

    internal fun shot(name: String) {
        settle()
        captureScreenRoboImage("${System.getProperty("nod.screens")}/$name.png")
    }

    /** Tool names are accessible while the visual reply pill remains dots only. */
    internal fun assertDots(label: String) {
        val dots = hasContentDescription(label, substring = true)
        pump({ "Missing reply pill: $label" }) {
            rule.onAllNodes(dots, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(dots, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(label, substring = true).assertDoesNotExist()
    }

    internal fun await(text: String) = pump({ "\"$text\" never appeared" }) {
        rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** Runs the main looper and the frame clock together: repositories post to one and Compose draws on the other. */
    internal fun pump(problem: () -> String = { "Timed out" }, done: () -> Boolean) {
        // Wall time, shared with parallel forks on a busy runner. It only bounds a hang, never a passing run.
        val deadline = System.nanoTime() + 45_000_000_000
        while (!done()) {
            if (System.nanoTime() > deadline) throw AssertionError(problem())
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(4)
        }
        settle()
    }

    /** Advances [frames] display frames and no further, to look at a transition while it runs. */
    internal fun step(frames: Int) {
        rule.mainClock.autoAdvance = false
        repeat(frames) {
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeByFrame()
        }
    }

    /** Lets running transitions finish. */
    internal fun settle(millis: Long = 1_200) {
        rule.mainClock.autoAdvance = true
        repeat((millis / 16).toInt()) {
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeByFrame()
        }
        rule.waitForIdle()
    }
}
