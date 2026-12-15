package io.github.ichiro786.nodandroid

import android.graphics.Color
import android.os.Bundle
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
    private val repository by lazy { AppearanceRepository(applicationContext.appearanceDataStore) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
                    appearance = appearance,
                    onThemeModeChange = { mode -> saveAppearance { repository.setThemeMode(mode) } },
                    onAmoledChange = { enabled -> saveAppearance { repository.setAmoled(enabled) } },
                    onDynamicColorChange = { enabled -> saveAppearance { repository.setDynamicColor(enabled) } },
                )
            }
        }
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
}
