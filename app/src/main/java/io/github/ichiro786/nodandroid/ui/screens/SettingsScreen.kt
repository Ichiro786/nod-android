package io.github.ichiro786.nodandroid.ui.screens

import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.material3.*
import io.github.ichiro786.nodandroid.data.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode

@Composable
internal fun SettingsScreen(
    home: Home,
    repository: NodRepository,
    appearance: Appearance,
    padding: PaddingValues,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var editing by remember(home.origin) { mutableStateOf(false) }
    var address by remember(home.origin) { mutableStateOf(home.origin.orEmpty()) }
    val colors = MaterialTheme.colorScheme
    val cardColors = CardDefaults.cardColors(
        containerColor = colors.surfaceContainer,
        contentColor = colors.onSurface,
    )
    val cardShape = MaterialTheme.shapes.extraLarge
    val dynamicAvailable = Build.VERSION.SDK_INT >= 31

    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.onBackground)
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }
        }
        item {
            Card(shape = cardShape, colors = cardColors) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nod server", style = MaterialTheme.typography.titleLarge)
                    Text(home.origin.orEmpty())
                    if (editing) {
                        ServerAddress(address, !home.pairing) { address = it }
                        Text("Only use a trusted server. This sends your existing token to the new address.")
                        Button({ repository.pair(address) }, enabled = !home.pairing) { Text("Check and save") }
                    }
                    TextButton({ editing = !editing }, enabled = !home.pairing) {
                        Text(if (editing) "Cancel" else "Change server URL")
                    }
                    home.pairError?.let { Text(it, color = colors.error) }
                    OutlinedButton(repository::disconnect, enabled = !home.pairing) { Text("Disconnect", color = colors.error) }
                }
            }
        }
        item {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
                modifier = Modifier.semantics { heading() },
            )
        }
        item {
            Card(shape = cardShape, colors = cardColors) {
                Column(Modifier.fillMaxWidth().padding(16.dp).selectableGroup()) {
                    Text("Theme mode", style = MaterialTheme.typography.titleMedium)
                    ThemeMode.entries.forEach { mode ->
                        val selected = appearance.themeMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    onThemeModeChange(mode)
                                },
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(mode.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
        item {
            Card(shape = cardShape, colors = cardColors) {
                SwitchRow(
                    title = "AMOLED",
                    detail = "Use a true-black background in dark mode.",
                    checked = appearance.amoled,
                    onChange = onAmoledChange,
                )
            }
        }
        item {
            Card(shape = cardShape, colors = cardColors) {
                SwitchRow(
                    title = "Material You",
                    detail = if (dynamicAvailable) "Use colors from your wallpaper." else "Requires Android 12 or later.",
                    checked = dynamicAvailable && appearance.dynamicColor,
                    onChange = onDynamicColorChange,
                    enabled = dynamicAvailable,
                )
            }
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}
