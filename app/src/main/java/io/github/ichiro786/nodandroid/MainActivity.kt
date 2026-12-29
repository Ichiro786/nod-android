package io.github.ichiro786.nodandroid

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import io.github.ichiro786.nodandroid.data.NodApplication
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.isPairLinkIntent
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.ichiro786.nodandroid.data.settings.AppearanceRepository
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.data.settings.appearanceDataStore
import io.github.ichiro786.nodandroid.ui.NodApp
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import java.io.IOException
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val nod get() = (application as NodApplication).repository

    private var alertIntent by androidx.compose.runtime.mutableStateOf<android.content.Intent?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (!offerPairLink(intent)) alertIntent = intent
    }

    override fun onStart() {
        super.onStart()
        if (started++ == 0) nod.visible(true)
    }

    override fun onStop() {
        if (--started == 0) nod.visible(false)
        super.onStop()
    }

    private val repository by lazy { AppearanceRepository(applicationContext.appearanceDataStore) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val alerts = io.github.ichiro786.nodandroid.data.PhoneAlerts(applicationContext)
        if (alerts.enabled && alerts.allowed && getSystemService(android.app.job.JobScheduler::class.java)?.getPendingJob(734) == null) alerts.enable()
        if (savedInstanceState == null && !offerPairLink(intent)) alertIntent = intent
        splash.setKeepOnScreenCondition { nod.home.value.connection == Connection.Loading }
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
                // auto() asks Android to paint a contrast slab behind three-button navigation; these styles do not.
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            NodTheme(appearance, dark) {
                NodApp(
                    repository = nod,
                    alertIntent = alertIntent,
                    consumeAlert = { alertIntent = null },
                    appearance = appearance,
                    onThemeModeChange = { mode -> saveAppearance { repository.setThemeMode(mode) } },
                    onAmoledChange = { enabled -> saveAppearance { repository.setAmoled(enabled) } },
                    onDynamicColorChange = { enabled -> saveAppearance { repository.setDynamicColor(enabled) } },
                    onShowMessageInfoChange = { enabled -> saveAppearance { repository.setShowMessageInfo(enabled) } },
                )
            }
        }
    }

    private fun offerPairLink(intent: Intent?): Boolean {
        val link = intent?.data ?: return false
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!isPairLinkIntent(intent.action, link.scheme, fromHistory)) return false
        nod.offerPairLink(link.toString())
        setIntent(Intent(intent).setData(null))
        return true
    }

    private companion object {
        var started = 0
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
