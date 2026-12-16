package io.github.ichiro786.nodandroid

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import io.github.ichiro786.nodandroid.data.NodApplication
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.isPairLinkIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.ichiro786.nodandroid.data.settings.AppearanceRepository
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.data.settings.appearanceDataStore
import io.github.ichiro786.nodandroid.ui.NodApp
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import java.io.IOException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val nod get() = (application as NodApplication).repository

    override fun onStart() {
        super.onStart()
        started++
        nod.visible(true)
    }

    override fun onStop() {
        // A link opened from another app's task can stack a second instance whose start runs before
        // this stop, so only the last stop means Nod left the screen.
        if (--started == 0) nod.visible(false)
        super.onStop()
    }

    private val repository by lazy { AppearanceRepository(applicationContext.appearanceDataStore) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { nod.home.value.connection == Connection.Loading }
        enableEdgeToEdge()
        // A recreate (rotation, theme) must not offer the same link again.
        if (savedInstanceState == null) offerPairLink(intent)
        addOnNewIntentListener { offerPairLink(it) }

        setContent {
            val storedAppearance by repository.appearance.collectAsStateWithLifecycle(initialValue = null)
            val appearance = storedAppearance ?: return@setContent
            val dark = when (appearance.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            SideEffect {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            NodTheme(appearance, dark) {
                NodApp(
                    repository = nod,
                    appearance = appearance,
                    onThemeModeChange = { mode -> saveAppearance { repository.setThemeMode(mode) } },
                    onAmoledChange = { enabled -> saveAppearance { repository.setAmoled(enabled) } },
                    onDynamicColorChange = { enabled -> saveAppearance { repository.setDynamicColor(enabled) } },
                )
            }
        }
    }

    /** Hands a nodpair: link to the pair confirmation. Nothing connects until the owner taps; the link is never logged. */
    private fun offerPairLink(intent: Intent?) {
        val link = intent?.data ?: return
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!isPairLinkIntent(intent.action, link.scheme, fromHistory)) return
        nod.offerPairLink(link.toString())
        // Drop the token from the intent this activity keeps.
        setIntent(Intent(intent).setData(null))
    }

    private fun saveAppearance(update: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                update()
            } catch (_: IOException) {
                Toast.makeText(this@MainActivity, "Couldn’t save appearance", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private companion object {
        var started = 0
    }
}
