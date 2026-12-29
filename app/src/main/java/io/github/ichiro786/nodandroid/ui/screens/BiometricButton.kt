package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** One foreground challenge per vault operation. Never resume a pending write after recreation. */
@Composable
internal fun BiometricButton(
    label: String, enabled: Boolean, cancelledText: String = "Verification cancelled. Nothing was saved.", submit: () -> Unit,
) {
    val activity = LocalActivity.current as? FragmentActivity ?: return
    val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
    if (BiometricManager.from(activity).canAuthenticate(strong) != BiometricManager.BIOMETRIC_SUCCESS) {
        Text("Set up strong biometrics on this phone or finish on your computer.")
        return
    }
    var waiting by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(submit)
    val available by rememberUpdatedState(enabled)
    val prompt = remember(activity) {
        BiometricPrompt(activity, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!waiting) return
                waiting = false
                if (available && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) latest()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                cancelled = waiting
                waiting = false
            }
        })
    }
    fun cancel() {
        if (waiting) {
            waiting = false
            prompt.cancelAuthentication()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancel() }
    DisposableEffect(prompt) { onDispose { cancel() } }
    Button({
        cancelled = false
        waiting = true
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(label)
            .setAllowedAuthenticators(strong).setNegativeButtonText("Cancel").build())
    }, enabled = enabled && !waiting) { Text(label) }
    if (cancelled) Text(cancelledText)
}
