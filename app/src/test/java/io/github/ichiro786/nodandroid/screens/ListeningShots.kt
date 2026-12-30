package io.github.ichiro786.nodandroid.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.components.VoiceMeter
import io.github.ichiro786.nodandroid.ui.screens.ComposerAction
import io.github.ichiro786.nodandroid.ui.screens.ComposerIcon
import io.github.ichiro786.nodandroid.ui.screens.RecordingPill
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi", application = android.app.Application::class)
class ListeningShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun listening() {
        val live = VoiceMeter(true)
        val still = VoiceMeter(false)
        val peaks = intArrayOf(0, 0, 480, 5200, 22000, 11000, 3300, 820)
        repeat(40) { i -> live.frame(i * 64L) { peaks[i % peaks.size] } }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NodTheme(Appearance(), false) {
                Column(Modifier.testTag("listening").background(MaterialTheme.colorScheme.surface)) {
                    for (meter in listOf(live, still)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RecordingPill(meter, rememberHazeState(), Modifier.weight(1f)) {}
                            FilledIconButton({}, Modifier.size(60.dp), shape = RoundedCornerShape(12.dp)) {
                                ComposerIcon(ComposerAction.Record, meter)
                            }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(300)
        rule.onAllNodesWithContentDescription("Send voice message").assertCountEquals(2)
        rule.onAllNodesWithText("Cancel").assertCountEquals(2)
        rule.onNodeWithText("Send to transcribe and post").assertIsDisplayed()
        rule.onNodeWithTag("listening").captureRoboImage("${System.getProperty("nod.screens")}/listening.png")
    }
}
