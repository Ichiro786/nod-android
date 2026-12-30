package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.MediaAccess
import io.github.ichiro786.nodandroid.data.settings.Appearance
import org.junit.Test

/** The attachment sheet's five states in each theme family. */
class PickerThemeShots : ScreenRig() {
    private fun tour(name: String, appearance: Appearance = Appearance(), dark: Boolean = false) {
        media.allowed = MediaAccess.None
        launch(appearance, dark); await("On it.")
        rule.onNodeWithContentDescription("Attachments and chat options").performClick()
        await("Pick photos without leaving Nod"); shot("picker-$name-rationale")
        rule.onNodeWithContentDescription("Close").performClick(); settle()
        media.allowed = MediaAccess.Full
        rule.onNodeWithContentDescription("Attachments and chat options").performClick()
        await("Today"); shot("picker-$name-half")
        for (n in listOf(1, 3)) rule.onNodeWithContentDescription("Select IMG_${2000 + n}.jpg").performClick()
        shot("picker-$name-chosen")
        rule.onNodeWithContentDescription("Attachment sheet").performTouchInput { swipe(center, center.copy(y = center.y - 900f), 200) }
        shot("picker-$name-open")
        rule.onNodeWithContentDescription("Photo, IMG_2001.jpg").performTouchInput { click(center.copy(y = height * .8f, x = width * .3f)) }
        shot("picker-$name-preview")
    }

    @Test fun light() = tour("light")
    @Test fun dark() = tour("dark", dark = true)
    @Test fun amoled() = tour("amoled", Appearance(amoled = true), dark = true)
}
