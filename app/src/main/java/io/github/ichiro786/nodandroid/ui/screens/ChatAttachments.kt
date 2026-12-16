package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.ensureActive

/**
 * A message's attachments: image thumbnails, a play button for audio and a chip for other files. Images and
 * file chips open [open] (the artifact preview and Save a copy). Ids Nod can't serve stay plain labels.
 */
@Composable
internal fun ChatAttachments(
    attachments: List<Attachment>, repository: NodRepository, audio: NodAudio, open: (Attachment) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (attachments.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        attachments.forEach { attachment ->
            when (attachment.kind()) {
                AttachmentKind.Image -> AttachmentImage(attachment, repository) { open(attachment) }
                AttachmentKind.Audio -> AttachmentAudio(attachment, repository, audio)
                AttachmentKind.File -> AssistChip(
                    onClick = { open(attachment) }, enabled = attachment.openable,
                    label = { Text(attachment.name.ifBlank { "Attachment" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = MaterialTheme.shapes.extraLarge,
                )
            }
        }
    }
}

@Composable
private fun AttachmentImage(attachment: Attachment, repository: NodRepository, open: () -> Unit) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, attachment.id) {
        try {
            value = repository.picture(attachment.id)
        } catch (_: Exception) {
            coroutineContext.ensureActive()
        }
    }
    val shape = MaterialTheme.shapes.large
    bitmap?.let {
        Image(it.asImageBitmap(), attachment.name.ifBlank { "Image" },
            Modifier.widthIn(max = 280.dp).heightIn(max = 220.dp).clip(shape)
                .clickable(role = Role.Image, onClickLabel = "Open image", onClick = open),
            contentScale = ContentScale.Fit)
    } ?: AssistChip(onClick = open, label = { Text(attachment.name.ifBlank { "Image" }, maxLines = 1,
        overflow = TextOverflow.Ellipsis) }, shape = MaterialTheme.shapes.extraLarge)
}

@Composable
private fun AttachmentAudio(attachment: Attachment, repository: NodRepository, audio: NodAudio) {
    val playing = audio.active == attachment.id
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalIconButton({ audio.toggle(attachment.id) { repository.attachmentBytes(attachment.id) } }) {
            Icon(if (playing) Icons.Default.Close else Icons.Default.PlayArrow,
                if (playing) "Stop ${attachment.name}" else "Play ${attachment.name}")
        }
        Text(attachment.name.ifBlank { "Voice message" }, Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (audio.errorFor == attachment.id) {
        Text("Couldn’t play this audio.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}
