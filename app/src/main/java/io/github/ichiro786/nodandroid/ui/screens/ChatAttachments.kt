package io.github.ichiro786.nodandroid.ui.screens

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
            key(attachment.id) {
            when (attachment.kind()) {
                AttachmentKind.Image -> AttachmentImage(attachment, repository) { open(attachment) }
                AttachmentKind.Audio -> AttachmentMedia(attachment, repository, audio, video = false)
                AttachmentKind.File -> {
                    if (attachment.openable && attachment.mimeType?.startsWith("video/", true) == true) {
                        AttachmentMedia(attachment, repository, audio, video = true)
                    }
                    AssistChip(
                    onClick = { open(attachment) }, enabled = attachment.openable,
                    leadingIcon = { Icon(Icons.Default.List, null) },
                    label = {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val size = attachment.size?.takeIf { it >= 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(attachment.name.ifBlank { "Attachment" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (size != null) Text(size, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    shape = MaterialTheme.shapes.extraLarge,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun AttachmentImage(attachment: Attachment, repository: NodRepository, open: () -> Unit) {
    var loading by remember(repository.library, attachment.id) { mutableStateOf(true) }
    val bitmap by produceState<android.graphics.Bitmap?>(null, repository.library, attachment.id) {
        try {
            value = repository.picture(attachment.id)
        } catch (_: Exception) {
            coroutineContext.ensureActive()
        } finally {
            loading = false
        }
    }
    if (loading) LinearProgressIndicator(Modifier.widthIn(max = 240.dp))
    val shape = MaterialTheme.shapes.large
    bitmap?.let {
        Image(it.asImageBitmap(), attachment.name.ifBlank { "Image" },
            Modifier.widthIn(max = 280.dp).heightIn(max = 220.dp).clip(shape)
                .clickable(onClickLabel = "Open image", onClick = open),
            contentScale = ContentScale.Fit)
    } ?: AssistChip(onClick = open, label = { Text(attachment.name.ifBlank { "Image" }, maxLines = 1,
        overflow = TextOverflow.Ellipsis) }, shape = MaterialTheme.shapes.extraLarge)
}

@Composable
private fun AttachmentMedia(attachment: Attachment, repository: NodRepository, audio: NodAudio, video: Boolean) {
    val playing = audio.active == attachment.id
    if (playing && video) {
        AndroidView(factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = audio.attachVideo(attachment.id, holder)
                    override fun surfaceDestroyed(holder: SurfaceHolder) = audio.detachVideo(holder)
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                })
            }
        }, modifier = Modifier.widthIn(max = 320.dp).heightIn(max = 280.dp).aspectRatio(audio.aspect))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalIconButton({ audio.toggle(attachment.id) { checkNotNull(repository.library).artifactPreview(attachment.file(), range = false) } }) {
            Icon(if (playing) Icons.Default.Close else Icons.Default.PlayArrow,
                if (playing) "Stop ${attachment.name}" else "Play ${attachment.name}")
        }
        Text(attachment.name.ifBlank { if (video) "Video" else "Voice message" }, Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (playing) {
        val progress = audio.progress
        if (progress == null) LinearProgressIndicator(Modifier.widthIn(max = 240.dp))
        else LinearProgressIndicator(progress = { progress }, modifier = Modifier.widthIn(max = 240.dp))
    }
    if (audio.errorFor == attachment.id) {
        Text("Couldn’t play this file inline.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/** The message a user reply answers, quoted inside the bubble. */
@Composable
internal fun ReplyQuoteRow(quote: ReplyQuote, modifier: Modifier, missing: Boolean, open: () -> Unit) {
    val ink = LocalContentColor.current
    Row(modifier.widthIn(max = 420.dp).height(IntrinsicSize.Min).heightIn(min = 48.dp)
        .clickable(onClickLabel = "Go to original message", onClick = open)
        .padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(ink.copy(alpha = .68f), RoundedCornerShape(2.dp)))
        Column {
            Text(if (missing) "Original unavailable" else quote.author?.let { "Replying to $it" } ?: "Earlier message",
                style = MaterialTheme.typography.labelLarge, color = ink)
            quote.excerpt?.let {
                Text(remember(it) { quoteText(it) }, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                    color = ink.copy(alpha = .88f), overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
