package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class NodAvatarColorsTest {
    private val primary = Color(0xFF8E3B57)
    private val container = Color(0xFFFFD9E2)
    private val onContainer = Color(0xFF3B0A1E)

    @Test fun lightThemeDrawsNodInThePrimaryContainer() {
        val colors = lightColorScheme(primary = primary, primaryContainer = container, onPrimaryContainer = onContainer,
            error = Color.Red).nodAvatarColors(dark = false)
        assertEquals(container, colors.body)
        assertEquals(onContainer, colors.ink)
        assertEquals(Color.Red, colors.alert)
    }

    @Test fun darkThemeKeepsNodBrightWhileContainersStayDark() {
        val light = Color(0xFFFFB1C7)
        val onLight = Color(0xFF56162F)
        val colors = darkColorScheme(primary = light, onPrimary = onLight, primaryContainer = Color(0xFF72243F))
            .nodAvatarColors(dark = true)
        assertEquals(light, colors.body)
        assertEquals(onLight, colors.ink)
    }
}
