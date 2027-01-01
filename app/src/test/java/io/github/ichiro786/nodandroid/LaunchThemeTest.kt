package io.github.ichiro786.nodandroid

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.view.ContextThemeWrapper
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Resolve the OS-facing resources without starting Compose or reading preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchThemeTest {
    @Test fun dayDevice() = checkLaunches(false)
    @Test fun nightDevice() = checkLaunches(true)

    private fun checkLaunches(night: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val context = app.createConfigurationContext(Configuration().apply {
            uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        })
        val launcher = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val grid = Bitmap.createBitmap(4 * 320, 3 * 320, Bitmap.Config.ARGB_8888)
        for (mode in ThemeMode.entries) for (flags in 0..3) {
            val appearance = Appearance(mode, amoled = flags and 1 != 0, dynamicColor = flags and 2 != 0)
            val dark = mode == ThemeMode.Dark || mode == ThemeMode.System && night
            val expected = when {
                dark && appearance.amoled -> Color.BLACK
                appearance.dynamicColor -> context.getColor(if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_200)
                dark -> Color.rgb(23, 18, 20)
                else -> context.getColor(R.color.nod_launch_light)
            }
            val theme = ContextThemeWrapper(context, appearance.launchTheme())
            val attrs = theme.obtainStyledAttributes(intArrayOf(
                android.R.attr.windowBackground,
                android.R.attr.windowSplashScreenBackground,
                android.R.attr.windowSplashScreenAnimatedIcon,
            ))
            val mark = try {
                assertEquals("window: $appearance", expected, attrs.getColor(0, Color.MAGENTA))
                assertEquals("splash: $appearance", expected, attrs.getColor(1, Color.MAGENTA))
                requireNotNull(attrs.getDrawable(2))
            } finally {
                attrs.recycle()
            }
            val frame = render(mark, expected)
            assertEquals("ring: $appearance", if (dark) Color.WHITE else context.getColor(R.color.nod_ink), frame.getPixel(107, 164))
            assertEquals("dot: $appearance", context.getColor(R.color.nod_pink), frame.getPixel(202, 118))
            if (appearance == Appearance()) {
                assertTrue("avoid near-white on first install", Color.luminance(expected) < .65f)
                assertEquals(expected, render(launcher.background, 0).getPixel(0, 0))
                assertTrue("launcher mark", frame.sameAs(render(launcher.foreground, expected)))
            }
            Canvas(grid).drawBitmap(frame, flags * 320f, mode.ordinal * 320f, null)
        }
        val name = if (night) "night" else "day"
        File(System.getProperty("nod.screens"), "launch-$name.png").apply {
            parentFile.mkdirs()
            outputStream().use { grid.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun render(drawable: Drawable, background: Int) = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply {
        eraseColor(background)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(this))
    }
}
