package io.github.ichiro786.nodandroid.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.SettingsHeader

@Composable
internal fun SetupScreens(
    stage: PhoneSetup,
    online: Boolean,
    library: LibraryRepository,
    companion: CompanionRepository,
    advance: suspend () -> Unit,
) {
    val action = rememberWorkAction()
    val haze = rememberHazeState()
    var provider by rememberSaveable(stage) { mutableStateOf<String?>(null) }
    val channel = provider
    val apps = stage == PhoneSetup.Apps
    val step = if (apps) 3 else 4
    val signIn by library.signIn.collectAsStateWithLifecycle()
    fun next() = action.perform("Couldn’t save your place in setup. Try again.") { advance() }
    BackHandler {
        if (channel != null) provider = null else if (signIn == null) next()
    }
    val source = if (Build.VERSION.SDK_INT >= 31) Modifier.hazeSource(haze) else Modifier
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().then(source).safeDrawingPadding().imePadding().padding(top = 72.dp)) {
                if (channel != null) ChannelScreen(library, channel, PaddingValues(16.dp))
                else {
                    val padding = PaddingValues(16.dp)
                    val body = Modifier.weight(1f).fillMaxWidth()
                    Box(body, contentAlignment = Alignment.TopCenter) {
                        if (apps) {
                            AppsScreen(library, padding, null) { provider = it }
                        } else Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Stay in the loop", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                            NotificationPreferences(companion, online) { provider = "telegram" }
                        }
                    }
                    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)) {
                        WorkError(action.error)
                        Button(::next, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !action.busy && signIn == null) {
                            Text(if (apps) "Continue to notifications" else "Finish setup")
                        }
                        FilledTonalButton(::next, Modifier.fillMaxWidth(), enabled = !action.busy && signIn == null) {
                            Text("Set up later")
                        }
                    }
                }
            }
            SettingsHeader(haze, onBack = { if (channel != null) provider = null else next() },
                title = if (channel == null) "Step $step of 4" else if (channel == "telegram") "Telegram" else "WhatsApp",
                step = step.takeIf { channel == null }, backEnabled = !action.busy && signIn == null,
                backLabel = if (channel == null) "Skip this step" else "Back")
        }
    }
}
