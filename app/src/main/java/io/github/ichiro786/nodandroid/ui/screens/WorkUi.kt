package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.HttpFailure
import io.github.ichiro786.nodandroid.data.serverMessage
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
internal fun local(value: String) = runCatching {
    dateTime.withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault("Time unavailable")

internal fun dollars(amount: Double) = NumberFormat.getCurrencyInstance(Locale.US).format(amount)
internal fun String.statusLabel() = when (this) {
    "needs_you" -> "Needs your nod"
    "cancelled", "interrupted" -> "Stopped"
    "running" -> "Working"
    "succeeded" -> "Done"
    else -> replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal class WorkAction(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun perform(label: String, block: suspend () -> Unit) {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Schedule saves, preferences and other actions show the server's reason when it gave one.
                error = e.serverMessage() ?: when ((e as? HttpFailure)?.code) {
                    409 -> "Nod’s state changed. Review the latest update and try again."
                    413 -> "This export is too large to share from the phone."
                    else -> label
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable internal fun rememberWorkAction(): WorkAction {
    val scope = rememberCoroutineScope()
    return remember(scope) { WorkAction(scope) }
}

internal class WorkRead<T> {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf(false)
    var retry by mutableIntStateOf(0)
}

@Composable internal fun <T> workRead(source: Any, refresh: Any?, load: suspend () -> T): WorkRead<T> {
    val read = remember(source) { WorkRead<T>() }
    LaunchedEffect(source, refresh, read.retry) {
        try {
            read.value = load()
            read.error = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            read.error = true
        }
    }
    return read
}

@Composable internal fun WorkError(text: String?, retry: (() -> Unit)? = null) {
    if (text == null) return
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
            if (retry != null) TextButton(retry) { Text("Retry") }
        }
    }
}

@Composable internal fun WorkField(
    value: String, change: (String) -> Unit, label: String, enabled: Boolean = true,
    singleLine: Boolean = true, keyboard: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) },
        shape = MaterialTheme.shapes.medium, singleLine = singleLine,
        minLines = if (singleLine) 1 else 3, keyboardOptions = keyboard)
}

@Composable internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable internal fun PaddingValues.workContent(extraBottom: Int = 0): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction), end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + extraBottom.dp,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WorkSheet(
    title: String, close: () -> Unit, secure: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
        shape = NodSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
            content()
        }
    }
}
