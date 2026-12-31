package io.github.ichiro786.nodandroid.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.components.VoiceMeter
import io.github.ichiro786.nodandroid.ui.screens.BarAction
import io.github.ichiro786.nodandroid.ui.screens.BarState
import io.github.ichiro786.nodandroid.ui.screens.ComposerBar
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w364dp-h800dp-xhdpi", application = android.app.Application::class)
class ListeningShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun listening() = capture(364, false, false)
    @Test fun dark() = capture(364, true, false)
    @Test fun oled() = capture(364, true, true)
    @Test fun compact() = capture(320, false, false)
    @Test fun compactDark() = capture(320, true, false)
    @Test fun compactOled() = capture(320, true, true)

    private fun capture(width: Int, dark: Boolean, oled: Boolean) {
        val live = VoiceMeter(true)
        val still = VoiceMeter(false)
        val peaks = intArrayOf(0, 0, 480, 5200, 22000, 11000, 3300, 820)
        repeat(40) { i -> live.frame(i * 64L) { peaks[i % peaks.size] } }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NodTheme(Appearance(amoled = oled), dark) {
                Column(Modifier.width(width.dp).testTag("listening").background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val haze = rememberHazeState()
                    for ((index, bar) in listOf(BarState(BarAction.Live, true), BarState(BarAction.Send, true),
                        BarState(BarAction.Send, false), BarState(BarAction.Stop, true),
                        BarState(BarAction.EndCall, true), BarState(BarAction.EndCall, false),
                        BarState(BarAction.Confirm, false, true), BarState(BarAction.Confirm, false, true)).withIndex()) {
                        val multi = !bar.mic && bar.action == BarAction.Send
                        val meter = if (!bar.recording) null else if (index == 6) live else still
                        ComposerBar(bar, haze, meter, multi, false, true, true, true, true, Modifier,
                            {}, {}, null, {}, {}, {}, {}) {
                            Text(if (multi) "One\nTwo\nThree\nFour\nFive" else if (!bar.mic || bar.action == BarAction.Send) "Hello" else "Message Nod",
                                Modifier.padding(start = 4.dp, top = 12.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(300)
        rule.onAllNodesWithContentDescription("Send voice message").assertCountEquals(2)
        rule.onAllNodesWithContentDescription("Cancel recording").assertCountEquals(2)
        rule.onNodeWithText("Recording").assertIsDisplayed()
        rule.onNodeWithTag("listening").captureRoboImage("${System.getProperty("nod.screens")}/listening-$width-$dark-$oled.png")
    }
}
