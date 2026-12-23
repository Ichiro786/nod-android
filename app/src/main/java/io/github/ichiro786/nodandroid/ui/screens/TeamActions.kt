package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*

@Composable
internal fun MentionPicker(bots: List<Bot>, draft: TextFieldValue, select: (BotMention, TextFieldValue) -> Unit) {
    if (bots.isEmpty() || !draft.selection.collapsed) return
    val end = draft.selection.end
    val start = remember(draft) { mentionStart(draft.text, end) } ?: return
    val query = draft.text.substring(start + 1, end)
    val matches = bots.filter { "${it.name} ${it.job}".contains(query, true) && it.name.isNotBlank() }
    if (matches.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(matches, key = { it.id }) { bot ->
            InputChip(false, {
                val label = "@${bot.name} "
                select(BotMention(bot.id, bot.name, start),
                    TextFieldValue(draft.text.replaceRange(start, end, label), TextRange(start + label.length)))
            }, { Text("@${bot.name}", maxLines = 1) }, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
}

@Composable
internal fun PhoneOfferCard(offer: PhoneOffer, repository: NodRepository, open: (String) -> Unit) {
    val action = rememberWorkAction()
    val choices = offer.channels.distinct().filter { offer.answer(it) != null }
    if (choices.isEmpty()) return
    Panel {
        Text(if (offer.trigger == "schedule") "Get schedule updates" else "Stay in touch",
            style = MaterialTheme.typography.titleLarge)
        Text("Connect a channel for updates when this app is closed.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(choices + "not_now", key = { it }) { choice ->
                FilledTonalButton({
                    action.perform("Couldn’t update your channel choice.") {
                        checkNotNull(repository.remote).request("phone-offer", checkNotNull(offer.answer(choice)))
                        repository.refresh()
                        if (choice != "not_now") open(choice)
                    }
                }, enabled = !action.busy) {
                    Text(when (choice) { "telegram" -> "Telegram"; "whatsapp" -> "WhatsApp"; else -> "Not now" })
                }
            }
        }
        WorkError(action.error)
    }
}
