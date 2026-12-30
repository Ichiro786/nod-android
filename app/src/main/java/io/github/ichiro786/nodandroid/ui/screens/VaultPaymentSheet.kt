@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.LocalActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun canUseStrongBiometric(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

internal fun decodeSafeVaultIcon(bytes: ByteArray?): Bitmap? {
    if (bytes == null || bytes.isEmpty() || bytes.size > MaxVaultIconBytes) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
        bounds.outWidth > MaxVaultIconDimension || bounds.outHeight > MaxVaultIconDimension) {
        return null
    }
    var sample = 1
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    while (largest / sample > 128) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

@Composable
internal fun rememberVaultIconBitmap(bytes: ByteArray?): Bitmap? {
    var bitmap by remember(bytes) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(bytes) {
        bitmap = if (bytes == null) null else withContext(Dispatchers.IO) { decodeSafeVaultIcon(bytes) }
    }
    return bitmap
}

@Composable
internal fun VaultSiteGlyph(bytes: ByteArray?, fallbackLetter: String?, ink: androidx.compose.ui.graphics.Color) {
    val bitmap = rememberVaultIconBitmap(bytes)
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, Modifier.size(26.dp))
    } else {
        Text(fallbackLetter.orEmpty(), color = ink, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun PaymentApprovalDialog(
    request: Verification,
    api: NodApi,
    onSettled: () -> Unit,
    close: () -> Unit,
) {
    val id = request.id?.takeIf(wireUuid::matches) ?: return
    val client = remember(api.pair) { PaymentClient(api.pair) }
    val online = LocalConnection.current == Connection.Connected
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val codeState = remember(id) { TextFieldState() }
    var session by remember { mutableIntStateOf(0) }
    var confirmed by remember(id) { mutableStateOf(false) }
    var loading by remember(id) { mutableStateOf(true) }
    var loadError by remember(id) { mutableStateOf<String?>(null) }
    var liveVerification by remember(id) { mutableStateOf<Verification?>(null) }
    var currentStatus by remember(id) { mutableStateOf<PaymentStatusResponse?>(null) }
    var currentDetails by remember(id) { mutableStateOf<PaymentDetails?>(null) }
    var submitting by remember(id) { mutableStateOf(false) }
    var lockedOut by remember(id) { mutableStateOf(false) }
    var outcome by remember(id) { mutableStateOf<PaymentSubmitResult?>(null) }
    var reloadKey by remember(id) { mutableIntStateOf(0) }

    var submission by remember(id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun wipeCode() {
        codeState.edit { delete(0, length) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (submitting) {
            submission?.cancel()
            lockedOut = true
            outcome = PaymentSubmitResult.Uncertain("Review the shop before trying again. The request was interrupted.")
        }
        session++
        wipeCode()
        confirmed = false
    }
    DisposableEffect(id) {
        onDispose {
            session++
            wipeCode()
        }
    }

    LaunchedEffect(codeState) {
        snapshotFlow { codeState.text.toString() }.collect { raw ->
            val cleaned = raw.filter { it in '0'..'9' }.take(4)
            if (cleaned != raw) {
                codeState.edit { replace(0, length, cleaned) }
            }
        }
    }

    LaunchedEffect(client, id, reloadKey, online) {
        if (!online) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        confirmed = false
        if (!lockedOut) outcome = null
        try {
            val live = client.liveRequest(id)
            val status = client.status(id)
            val details = if (status.status == "pending" && !status.notEntered && live != null) {
                client.details(id)
            } else null
            liveVerification = live
            currentStatus = status
            currentDetails = details
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = (e as? HttpFailure)?.message ?: "Couldn’t load the latest payment details."
            currentDetails = null
        } finally {
            loading = false
        }
    }

    val live = liveVerification
    val status = currentStatus
    val details = currentDetails
    val snapshot = remember(live, details) {
        if (live != null && details != null) PaymentSnapshot.from(live, details) else null
    }
    val codeValid = isValidSecurityCode(codeState.text.toString())
    val canReview = online && !loading && !submitting && !lockedOut &&
        status?.status == "pending" && status.notEntered == false &&
        snapshot != null && outcome !is PaymentSubmitResult.Submitted && outcome !is PaymentSubmitResult.Uncertain
    val readyToSubmit = canReview && confirmed && codeValid

    fun submitWithBiometric(confirmedSnapshot: PaymentSnapshot, authorizedSession: Int) {
        if (submitting || lockedOut || session != authorizedSession) {
            wipeCode()
            return
        }
        val raw = codeState.text.toString()
        wipeCode()
        if (!isValidSecurityCode(raw)) return
        val secret = VaultSecret(raw)
        submitting = true
        confirmed = false
        outcome = null
        submission = scope.launch {
            try {
                val result = client.verifyAndSubmit(confirmedSnapshot, secret)
                if (session == authorizedSession || result is PaymentSubmitResult.Submitted || result is PaymentSubmitResult.Uncertain) {
                    outcome = result
                    when (result) {
                        PaymentSubmitResult.Submitted -> {
                            lockedOut = true
                            onSettled()
                        }
                        is PaymentSubmitResult.Uncertain -> {
                            lockedOut = true
                            onSettled()
                        }
                        is PaymentSubmitResult.NotEntered -> {
                            lockedOut = true
                            onSettled()
                        }
                        is PaymentSubmitResult.Changed -> {
                            onSettled()
                        }
                        is PaymentSubmitResult.Rejected -> {
                            lockedOut = true
                            onSettled()
                        }
                    }
                }
            } finally {
                submitting = false
            }
        }
    }

    val dismiss = {
        if (!submitting) {
            session++
            wipeCode()
            close()
        }
    }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = SecureFlagPolicy.SecureOn,
            dismissOnBackPress = !submitting,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 520.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(colors.primaryContainer, MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Lock, null, tint = colors.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Approve payment",
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            "Protected window · screenshots blocked",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                when {
                    !online -> Text(
                        "Reconnect to review or approve this payment.",
                        color = colors.onSurfaceVariant,
                    )
                    loading -> WorkLoading()
                    outcome is PaymentSubmitResult.Submitted -> {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Card submitted", style = MaterialTheme.typography.titleMedium)
                                Text("Card submitted does not mean paid. Nod checks the shop’s page and reports the result.")
                            }
                        }
                    }
                    outcome is PaymentSubmitResult.Uncertain -> {
                        val message = (outcome as PaymentSubmitResult.Uncertain).message
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Result unknown", style = MaterialTheme.typography.titleMedium)
                                Text(message)
                            }
                        }
                    }
                    outcome is PaymentSubmitResult.NotEntered -> {
                        val message = (outcome as PaymentSubmitResult.NotEntered).message
                        WorkError(message)
                    }
                    outcome is PaymentSubmitResult.Rejected -> {
                        val message = (outcome as PaymentSubmitResult.Rejected).message
                        WorkError(message)
                    }
                    loadError != null -> WorkError(loadError) { reloadKey++ }
                    status != null && (status.status != "pending" || status.notEntered || live == null) -> {
                        val settled = paymentState(status.status, status.notEntered)
                            ?: ("Payment unavailable" to "This payment request is no longer active. Nothing was sent.")
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = colors.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(settled.first, style = MaterialTheme.typography.titleMedium)
                                Text(settled.second, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (outcome is PaymentSubmitResult.Changed) {
                    WorkError((outcome as PaymentSubmitResult.Changed).message) { reloadKey++ }
                }

                if (canReview && snapshot != null) {
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLowest,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PaymentDetailRow("Amount", snapshot.amount, mono = true)
                            PaymentDetailRow("Website", snapshot.origin, mono = true)
                            PaymentDetailRow("Card", snapshot.card)
                            val crossOrigin = snapshot.crossOriginDestinations()
                            if (crossOrigin.isNotEmpty()) {
                                HorizontalDivider(color = colors.outlineVariant)
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        null,
                                        Modifier.size(18.dp).padding(top = 2.dp),
                                        tint = colors.error,
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "Card fields send to",
                                            color = colors.error,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        crossOrigin.forEach { origin ->
                                            Text(origin, style = NodMono, color = colors.onSurface)
                                        }
                                    }
                                }
                            } else if (snapshot.destinations.isNotEmpty()) {
                                PaymentDetailRow("Card fields", snapshot.origin, mono = true)
                            }
                        }
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = confirmed,
                                enabled = !submitting,
                                role = Role.Checkbox,
                                onValueChange = { confirmed = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = confirmed, onCheckedChange = null, enabled = !submitting)
                        Text(
                            "I checked the website origin, amount, destinations, and card.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    OutlinedSecureTextField(
                        state = codeState,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !submitting,
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        label = { Text("Card security code (3–4 digits)") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            autoCorrectEnabled = false,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        colors = modelFieldColors(),
                        textStyle = NodMono,
                    )

                    Text(
                        "Your code is sent once, never saved, logged, copied, or shown in chat. Your computer verifies the card hasn’t changed before entry.",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )

                    if (submitting) {
                        WorkLoading()
                    } else {
                        PaymentBiometricButton(
                            label = "Confirm & pay ${snapshot.amount}",
                            subtitle = "${snapshot.origin} · ${snapshot.card}",
                            enabled = readyToSubmit,
                            currentSession = session,
                            onAuthenticated = { challengedSession ->
                                submitWithBiometric(snapshot, challengedSession)
                            },
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    if (canReview && !submitting) {
                        TextButton({ reloadKey++ }) { Text("Refresh") }
                    }
                    FilledTonalButton(dismiss, enabled = !submitting) {
                        Text(if (outcome is PaymentSubmitResult.Submitted) "Done" else "Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentDetailRow(label: String, value: String, mono: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            value,
            style = if (mono) NodMono else MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun PaymentBiometricButton(
    label: String,
    subtitle: String,
    enabled: Boolean,
    currentSession: Int,
    onAuthenticated: (Int) -> Unit,
) {
    val activity = LocalActivity.current as? FragmentActivity ?: return
    val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
    if (BiometricManager.from(activity).canAuthenticate(strong) != BiometricManager.BIOMETRIC_SUCCESS) {
        Text(
            "Set up strong biometrics on this phone or finish this payment on your computer.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        return
    }
    var waiting by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var challengedSession by remember { mutableIntStateOf(-1) }
    val latest by rememberUpdatedState(onAuthenticated)
    val available by rememberUpdatedState(enabled)
    val sessionNow by rememberUpdatedState(currentSession)
    val prompt = remember(activity) {
        BiometricPrompt(activity, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!waiting) return
                val bound = challengedSession
                waiting = false
                challengedSession = -1
                if (bound == sessionNow && available && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    latest(bound)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                cancelled = waiting
                waiting = false
                challengedSession = -1
            }
        })
    }
    fun cancel() {
        challengedSession = -1
        if (waiting) {
            waiting = false
            prompt.cancelAuthentication()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancel() }
    DisposableEffect(prompt) { onDispose { cancel() } }
    Button(
        onClick = {
            cancelled = false
            challengedSession = sessionNow
            waiting = true
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(label)
                    .setSubtitle(subtitle)
                    .setDescription("Security code is sent once and never saved.")
                    .setAllowedAuthenticators(strong)
                    .setNegativeButtonText("Cancel")
                    .build(),
            )
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = enabled && !waiting,
    ) {
        Icon(NodIcons.Card, null, Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(label)
    }
    if (cancelled) {
        Text(
            "Verification cancelled. Nothing was sent.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
