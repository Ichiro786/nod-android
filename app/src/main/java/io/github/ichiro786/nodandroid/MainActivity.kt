package io.github.ichiro786.nodandroid

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import io.github.ichiro786.nodandroid.data.NodApplication
import io.github.ichiro786.nodandroid.data.ProfilePreferences
import io.github.ichiro786.nodandroid.data.profileScope
import io.github.ichiro786.nodandroid.ui.screens.ProfileEdits
import io.github.ichiro786.nodandroid.data.isPairLinkIntent
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import android.net.Uri
import androidx.activity.SystemBarStyle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import io.github.ichiro786.nodandroid.ui.screens.launchProfilePhotoPicker
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.ichiro786.nodandroid.data.settings.Appearance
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
    private var profilePhotoResult: ((Uri?) -> Unit)? = null
    private var pendingPhotoScope: String? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingPhotoScope", pendingPhotoScope)
        super.onSaveInstanceState(outState)
    }
    private lateinit var profileDocumentPicker: ActivityResultLauncher<Array<String>>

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
    private var darkSurface = false

    private fun styleBars() {
        // auto() asks Android for a contrast slab behind three-button navigation.
        val bars = if (darkSurface) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Register before STARTED: registering from the profile sheet crashes on ColorOS.
        pendingPhotoScope = savedInstanceState?.getString("pendingPhotoScope")
        profileDocumentPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val callback = profilePhotoResult
            val destination = pendingPhotoScope
            profilePhotoResult = null
            pendingPhotoScope = null
            if (callback != null) callback(uri)
            else if (uri != null && destination != null) {
                // Files outlived the sheet. Write to the original profile even during cold startup.
                ProfileEdits(ProfilePreferences(applicationContext, destination)).changePhoto(uri)
            }
        }
        val alerts = io.github.ichiro786.nodandroid.data.PhoneAlerts(applicationContext)
        if (alerts.enabled && alerts.allowed && getSystemService(android.app.job.JobScheduler::class.java)?.getPendingJob(734) == null) alerts.enable()
        if (savedInstanceState == null && !offerPairLink(intent)) alertIntent = intent
        // The repository can be ready before DataStore or the first NavHost entry.
        // Only the committed destination releases pre-draw, never a network refresh.
        var contentReady = false
        splash.setKeepOnScreenCondition { !contentReady }
        enableEdgeToEdge()
        splash.setOnExitAnimationListener { provider ->
            // Core SplashScreen restores XML bar appearance on attach and removal.
            // Reassert the actual app mode, which may differ from device night mode.
            fun finishExit() {
                provider.remove()
                styleBars()
            }
            if (!ValueAnimator.areAnimatorsEnabled()) {
                finishExit()
            } else {
                styleBars()
                val cover = provider.view
                // Solid-color warm launches need not supply an icon on Android 12+.
                val mark = if (Build.VERSION.SDK_INT >= 31) (cover as android.window.SplashScreenView).iconView
                    else provider.iconView
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 220L
                    interpolator = PathInterpolator(.2f, 0f, 0f, 1f)
                    addUpdateListener {
                        val progress = it.animatedFraction
                        cover.alpha = 1f - progress
                        mark?.scaleX = 1f - .12f * progress
                        mark?.scaleY = 1f - .12f * progress
                    }
                    doOnEnd { finishExit() }
                    start()
                }
            }
        }

        setContent {
            val storedAppearance by repository.appearance.collectAsStateWithLifecycle(initialValue = null)
            val appearance = storedAppearance ?: return@setContent
            val dark = when (appearance.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val nextLaunch = appearance.launchTheme()
                LaunchedEffect(nextLaunch) { splashScreen.setSplashScreenTheme(nextLaunch) }
            }
            NodTheme(appearance, dark) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                DisposableEffect(dark, background) {
                    window.setBackgroundDrawable(ColorDrawable(background))
                    darkSurface = dark
                    styleBars()
                    onDispose { }
                }
                NodApp(
                    onContentReady = { contentReady = true },
                    repository = nod,
                    alertIntent = alertIntent,
                    consumeAlert = { alertIntent = null },
                    appearance = appearance,
                    onThemeModeChange = { mode -> saveAppearance { repository.setThemeMode(mode) } },
                    onAmoledChange = { enabled -> saveAppearance { repository.setAmoled(enabled) } },
                    onDynamicColorChange = { enabled -> saveAppearance { repository.setDynamicColor(enabled) } },
                    onShowMessageInfoChange = { enabled -> saveAppearance { repository.setShowMessageInfo(enabled) } },
                    pickProfilePhoto = { result ->
                        pendingPhotoScope = profileScope(nod.home.value.origin)
                        profilePhotoResult = result
                        launchProfilePhotoPicker(
                            primary = { profileDocumentPicker.launch(arrayOf("image/*")) },
                        ).also { if (!it) { profilePhotoResult = null; pendingPhotoScope = null } }
                    },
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

/** The system draws the next starting window before our process can read DataStore.
 * Persist the policy, not the current night bit: System can change while Nod is dead. */
@androidx.annotation.RequiresApi(31)
@androidx.annotation.StyleRes
internal fun Appearance.launchTheme(): Int = when (themeMode) {
    ThemeMode.System -> when {
        amoled && dynamicColor -> R.style.Theme_Nod_Starting_DynamicAmoled
        amoled -> R.style.Theme_Nod_Starting_SystemAmoled
        dynamicColor -> R.style.Theme_Nod_Starting_Dynamic
        else -> R.style.Theme_Nod_Starting
    }
    ThemeMode.Dark -> when {
        amoled -> R.style.Theme_Nod_Starting_Dark_Amoled
        dynamicColor -> R.style.Theme_Nod_Starting_Dark_Dynamic
        else -> R.style.Theme_Nod_Starting_Dark
    }
    ThemeMode.Light -> if (dynamicColor) R.style.Theme_Nod_Starting_Light_Dynamic else R.style.Theme_Nod_Starting_Light
}
