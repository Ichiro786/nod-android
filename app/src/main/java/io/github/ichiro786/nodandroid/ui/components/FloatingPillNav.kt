package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.NodTab

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingPillNav(
    hazeState: HazeState,
    selectedTab: NodTab?,
    needsYou: Boolean,
    onSelectTab: (NodTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .frosted(hazeState, CircleShape)
            .selectableGroup()
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NodTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val fill by animateColorAsState(
                targetValue = if (selected) colors.primaryContainer else Color.Transparent,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "Tab selection",
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelectTab(tab) }),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(44.dp).background(fill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = if (needsYou && tab == NodTab.Chat) "Chat, needs you" else tab.title,
                        tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                    if (tab == NodTab.Chat && needsYou) {
                        Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(9.dp).background(Color(0xFFBA1A1A), CircleShape))
                    }
                }
            }
        }
    }
}
