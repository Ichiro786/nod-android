@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.screens.pressMorph
import io.github.ichiro786.nodandroid.ui.theme.NodMono

/** Notice is neutral, Failure is red (kept for stops and failures). */
internal enum class CardTone { Notice, Failure }

/** What happened, in one card: an icon, a title, one line of cause, then the next moves. */
@Composable
internal fun StatusCard(
    icon: ImageVector, title: String, body: String?, modifier: Modifier = Modifier, tone: CardTone = CardTone.Notice,
    trailing: String? = null, extra: @Composable ColumnScope.() -> Unit = {}, actions: @Composable FlowRowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val failure = tone == CardTone.Failure
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(if (failure) colors.errorContainer else colors.secondaryContainer,
                    MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(22.dp), tint = if (failure) colors.onErrorContainer else colors.onSecondaryContainer)
                }
                Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        trailing?.let { Text(it, Modifier.padding(start = 8.dp), color = colors.onSurfaceVariant, style = NodMono) }
                    }
                    body?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            extra()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = actions)
        }
    }
}

@Composable
internal fun CardAction(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    if (primary) Button(onClick, enabled = enabled, shapes = pressMorph(), modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
    else FilledTonalButton(onClick, enabled = enabled, shapes = pressMorph(), modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
}
