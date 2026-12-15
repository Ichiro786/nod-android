package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun NodSegments(labels: List<String>, selection: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEachIndexed { index, label ->
            val selected = index == selection
            val inner = 7.dp
            val start = if (index == 0) 28.dp else inner
            val end = if (index == labels.lastIndex) 28.dp else inner
            val shape = if (selected) CircleShape else RoundedCornerShape(start, end, end, start)
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                    .background(if (selected) colors.primary else colors.surfaceContainerHigh)
                    .selectable(selected, role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = colors.onPrimary)
                Text(
                    label, color = if (selected) colors.onPrimary else colors.onSurface,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                )
            }
        }
    }
}
