package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.components.NodSegments

private enum class TrustSegment { Memory, Vault, Rules }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrustScreen(padding: PaddingValues, openSettings: () -> Unit, openActivity: () -> Unit) {
    var segment by rememberSaveable { mutableStateOf(TrustSegment.Memory) }
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Trust", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
        item { NodSegments(TrustSegment.entries.map { it.name }, segment.ordinal) { segment = TrustSegment.entries[it] } }
        item {
            when (segment) {
                TrustSegment.Memory -> {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Tell it once.", style = MaterialTheme.typography.headlineMedium)
                            Text("Reading, editing and forgetting notes on this phone is planned for Phase 5.", color = colors.onSurfaceVariant)
                        }
                        Box(Modifier.size(64.dp).background(colors.secondaryContainer, MaterialShapes.Sunny.toShape()))
                    }
                }
                TrustSegment.Vault -> {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(56.dp).background(colors.tertiary, MaterialShapes.Clover4Leaf.toShape()), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Lock, null, tint = colors.onTertiary)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("The model only sees names.", style = MaterialTheme.typography.headlineSmall)
                                Text("Logins and cards stay on your computer. Vault status on this phone is planned for Phase 5.")
                            }
                        }
                    }
                }
                TrustSegment.Rules -> Panel {
                    Text("Approval rules", style = MaterialTheme.typography.headlineSmall)
                    Text("Payments, saved sign-ins, vault requests and unclear approvals stay on your computer.")
                    Text("Editing rules on this phone is planned for Phase 5.", color = colors.onSurfaceVariant)
                }
            }
        }
        item {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                Column {
                    SettingsRow("Activity", "Spending, actions and trust statements", Icons.Default.Info, openActivity)
                    HorizontalDivider(color = colors.background, thickness = 2.dp)
                    SettingsRow("Settings", "Server and appearance", Icons.Default.Settings, openSettings)
                }
            }
        }
    }
}
