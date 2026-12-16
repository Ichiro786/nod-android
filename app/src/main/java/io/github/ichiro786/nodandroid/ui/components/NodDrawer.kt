package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Bot
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.ui.GrowSpot

/**
 * Navigation drawer sheet. Passing [drawerState] to [ModalDrawerSheet] gives the system
 * predictive-back preview when the drawer is closed with a back gesture.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodDrawerSheet(
    drawerState: DrawerState,
    home: Home,
    /** The chat's id and the tapped row's centre, so the chat can grow out of it (null when off screen). */
    onSelectChat: (String?, TransformOrigin?) -> Unit,
    onEditBot: (Bot) -> Unit,
    onNewBot: () -> Unit,
    onSearch: () -> Unit,
    onOpen: (DrawerPlace) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val chats = drawerChats(home)
    val itemPadding = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    ModalDrawerSheet(drawerState = drawerState, drawerContainerColor = colors.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Row(
                Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(56.dp).background(colors.primaryContainer, MaterialShapes.Sunny.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(serverInitial(home.origin), style = MaterialTheme.typography.titleLarge,
                        color = colors.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text("Nod", style = MaterialTheme.typography.titleLarge)
                    Text(pairedLine(home.origin, home.connection), style = MaterialTheme.typography.bodyMedium,
                        color = if (home.online) colors.tertiary else colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            Text("Chats", Modifier.padding(horizontal = 28.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            chats.forEach { chat -> key(chat.id) {
                val spot = remember { GrowSpot() }
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(chat.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (chat.summary.isNotBlank()) {
                                Text(chat.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (chat.status == ChatStatus.NeedsYou) colors.error else colors.onSurfaceVariant)
                            }
                        }
                    },
                    selected = chat.active,
                    onClick = { onSelectChat(chat.id, spot.origin()) },
                    icon = { ChatInitial(chat.initial, chat.status, chat.active) },
                    badge = {
                        val bot = chat.bot
                        if (bot != null) IconButton({ onEditBot(bot) }, enabled = home.online) {
                            Icon(Icons.Default.Edit, "Edit ${chat.name}")
                        }
                    },
                    modifier = itemPadding.heightIn(min = 64.dp).onPlaced(spot::place),
                )
            } }
            FilledTonalButton(onNewBot, Modifier.padding(horizontal = 28.dp, vertical = 8.dp).fillMaxWidth()
                .heightIn(min = 48.dp), enabled = home.online) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.size(8.dp))
                Text(if (home.online) "New bot" else "New bot (offline)")
            }
            HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            // The drawer only opens on top-level screens, so none of these are ever the current place.
            @Composable fun item(label: String, icon: ImageVector, onClick: () -> Unit) =
                NavigationDrawerItem(label = { Text(label) }, selected = false, onClick = onClick,
                    icon = { Icon(icon, null) }, modifier = itemPadding)
            item("Search chat", NodIcons.Search, onSearch)
            item("Apps and channels", NodIcons.Apps) { onOpen(DrawerPlace.Apps) }
            item("Artifacts", NodIcons.Document) { onOpen(DrawerPlace.Artifacts) }
            item("Settings", NodIcons.Sliders) { onOpen(DrawerPlace.Settings) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatInitial(initial: String, status: ChatStatus, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    val description = when (status) {
        ChatStatus.NeedsYou -> "Needs your nod"
        ChatStatus.Working -> "Working"
        ChatStatus.Idle -> "Idle"
    }
    Box(Modifier.size(36.dp).semantics { stateDescription = description }) {
        Box(
            Modifier.size(32.dp).align(Alignment.Center)
                .background(colors.primaryContainer, MaterialShapes.Sunny.toShape())
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(initial, color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
        }
        Box(
            Modifier.align(Alignment.BottomEnd).size(12.dp)
                // Ring matches the item behind it so the dot reads as cut out of the mark.
                .background(if (active) colors.secondaryContainer else colors.surfaceContainerLow, CircleShape)
                .padding(2.dp)
                .background(
                    when (status) {
                        ChatStatus.NeedsYou -> colors.error
                        ChatStatus.Working -> colors.primary
                        ChatStatus.Idle -> colors.outlineVariant
                    },
                    CircleShape,
                ),
        )
    }
}
