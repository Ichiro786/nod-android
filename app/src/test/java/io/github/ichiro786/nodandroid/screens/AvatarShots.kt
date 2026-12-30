package io.github.ichiro786.nodandroid.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.components.*
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** All nine states of the mark, at rest and in motion, and every other place the mark is drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w480dp-h1180dp-xhdpi", application = android.app.Application::class)
class AvatarShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun sheet(name: String, appearance: Appearance, dark: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NodTheme(appearance, dark) {
                val colors = MaterialTheme.colorScheme
                Column(Modifier.testTag("sheet").background(colors.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (moving in listOf(false, true)) NodState.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { state ->
                                Column(Modifier.width(140.dp).background(colors.surfaceContainer, MaterialTheme.shapes.extraLarge).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    NodAvatar(state, Modifier.size(104.dp), animated = moving)
                                    Text(state.name, color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.nod_mark), null, Modifier.size(96.dp))
                        Image(painterResource(R.drawable.nod_status), null, Modifier.background(colors.scrim).padding(8.dp).size(48.dp))
                        NodLoading(Modifier.size(64.dp))
                        listOf(24, 30, 40).forEach { NodAvatar(NodState.Idle, Modifier.size(it.dp), animated = false) }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_300)
        rule.onNodeWithTag("sheet").captureRoboImage("${System.getProperty("nod.screens")}/avatar-$name.png")
    }

    @Test fun light() = sheet("light", Appearance(), false)
    @Test fun dark() = sheet("dark", Appearance(), true)
    @Test fun amoled() = sheet("amoled", Appearance(amoled = true), true)
}
