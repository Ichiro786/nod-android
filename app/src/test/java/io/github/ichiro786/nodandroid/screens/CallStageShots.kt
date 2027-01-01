package io.github.ichiro786.nodandroid.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.screens.*
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w700dp-h1200dp-xhdpi", application = android.app.Application::class)
class CallStageShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun sheet(name: String, appearance: Appearance, dark: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NodTheme(appearance, dark) {
                Row(Modifier.testTag("sheet").background(MaterialTheme.colorScheme.surface)) {
                    for (width in listOf(364, 320)) Column(Modifier.width(width.dp)) {
                        CallPose.entries.forEach { pose ->
                            CallPanel(pose, "What’s on my calendar today?", width == 364, {}, {}, { .78f })
                        }
                        EndedCard(42, null, true, {}, {}, {})
                        EndedCard(null, "Microphone unavailable", false, {}, {}, {})
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_300)
        rule.onNodeWithTag("sheet").captureRoboImage("${System.getProperty("nod.screens")}/calls-$name.png")
    }

    @Test fun light() = sheet("light", Appearance(), false)
    @Test fun dark() = sheet("dark", Appearance(), true)
    @Test fun amoled() = sheet("amoled", Appearance(amoled = true), true)
}
