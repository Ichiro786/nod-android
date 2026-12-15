package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.NodTab

@Composable
internal fun PlaceholderScreen(
    tab: NodTab,
    padding: PaddingValues,
    working: Boolean = false,
    onWorkingChange: (Boolean) -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val cardColors = CardDefaults.cardColors(
        containerColor = colors.surfaceContainer,
        contentColor = colors.onSurface,
    )
    val shape = MaterialTheme.shapes.extraLarge

    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    tab.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    if (tab == NodTab.More) "App preferences and previews." else "Sample content",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (tab == NodTab.More) {
            item {
                Card(onClick = onOpenSettings, shape = shape, colors = cardColors) {
                    PreviewCard("Settings", "Theme, AMOLED, and wallpaper colors")
                }
            }
            item {
                Card(shape = shape, colors = cardColors) {
                    SwitchRow(
                        title = "Preview working status",
                        detail = "Show a sample status beneath the Nod avatar.",
                        checked = working,
                        onChange = onWorkingChange,
                    )
                }
            }
        }
        items(previewCards.getValue(tab), key = { it.first }) { (title, detail) ->
            Card(shape = shape, colors = cardColors) {
                PreviewCard(title, detail)
            }
        }
    }
}

@Composable
private fun PreviewCard(title: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val previewCards = mapOf(
    NodTab.Chat to listOf(
        "Planning the week" to "Pull the open questions into one place before Monday.",
        "Pricing 2027" to "Compare the current plans and highlight what needs a decision.",
        "Meeting recap" to "Capture the decisions and next steps from the project meeting.",
        "Notes to revisit" to "Find the ideas worth taking into the next draft.",
        "A first draft" to "Turn the outline into something the team can review.",
        "End-of-week summary" to "Gather what shipped and what carries over.",
        "Open questions" to "Collect the points that still need an answer.",
    ),
    NodTab.Tasks to listOf(
        "Review the pricing outline" to "Gather the comments in a single draft.",
        "Prepare the project brief" to "Pull together the timeline and open decisions.",
        "Update the reading list" to "Group references by topic.",
        "Organize meeting notes" to "Collect notes from the last three sessions.",
        "Draft a team update" to "Summarize the work in progress.",
        "Clean up the checklist" to "Close completed items and flag blockers.",
        "Check the handoff" to "Review the remaining questions for next week.",
    ),
    NodTab.Scheduled to listOf(
        "Morning briefing" to "Weekdays at 8:30 AM",
        "Weekly planning" to "Mondays at 9:00 AM",
        "Project reminder" to "Tuesdays at 2:00 PM",
        "Reading roundup" to "Wednesdays at 4:00 PM",
        "Team check-in" to "Thursdays at 10:00 AM",
        "Weekly review" to "Fridays at 3:00 PM",
        "Month-end notes" to "On the last Friday of the month",
    ),
    NodTab.Activity to listOf(
        "Briefing prepared" to "Today at 8:30 AM",
        "Draft ready for review" to "Yesterday at 4:20 PM",
        "Meeting notes organized" to "Yesterday at 11:45 AM",
        "Checklist updated" to "Monday at 3:10 PM",
        "Reading roundup prepared" to "Monday at 2:00 PM",
        "Project references collected" to "Last Friday at 1:25 PM",
        "Weekly review prepared" to "Last Friday at 11:00 AM",
    ),
    NodTab.More to listOf(
        "App shell" to "Chat, Tasks, Scheduled, and Activity show sample content.",
        "Theme preview" to "Change Appearance to see the new theme across the app.",
        "Working status preview" to "The sample status stays visible as you move between tabs.",
        "Connection" to "Server connectivity is planned for a later step.",
        "About Nod" to "Version 0.1.0",
    ),
)
