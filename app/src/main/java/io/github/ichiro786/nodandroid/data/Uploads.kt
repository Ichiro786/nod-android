package io.github.ichiro786.nodandroid.data

import android.content.ContentResolver
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** One file on its way to Nod. [item] is null for a file that is already there. */
internal data class Upload(
    val id: String, val item: MediaItem?, val smaller: Boolean = false,
    val progress: Float = 0f, val done: Attachment? = null, val error: String? = null,
) {
    val name get() = done?.name ?: item?.name.orEmpty()
    val running get() = done == null && error == null
}

/** Files one message may carry. */
internal const val MaxFiles = 10

/**
 * The composer's files, kept outside the screen so leaving Chat or turning the phone doesn't stop an upload.
 * Every file has its own progress and its own failure; one that fails never takes the others with it.
 */
internal class UploadTray(private val scope: CoroutineScope, private val send: suspend (MediaItem, Boolean, (Float) -> Unit) -> Attachment) {
    private val state = MutableStateFlow<List<Upload>>(emptyList())
    val files = state.asStateFlow()
    private val pending = MutableStateFlow(false)
    /** The owner already pressed Send: the message goes as soon as every file is there. */
    val sending = pending.asStateFlow()
    private val jobs = mutableMapOf<String, Job>()
    private val slots = Semaphore(2)

    fun add(items: List<MediaItem>, smaller: Boolean) {
        val fresh = items.filter { item -> state.value.none { it.item?.uri == item.uri } }.take(MaxFiles - state.value.size)
            .map { Upload(UUID.randomUUID().toString(), it, smaller && it.picture) }
        state.update { it + fresh }
        fresh.forEach(::start)
    }

    fun add(file: Attachment) {
        if (state.value.size < MaxFiles && state.value.none { it.done?.id == file.id }) state.update { it + Upload(file.id, null, progress = 1f, done = file) }
    }

    fun retry(id: String) {
        val upload = state.value.find { it.id == id && it.error != null } ?: return
        change(id) { it.copy(error = null, progress = 0f) }
        start(upload)
    }

    fun remove(id: String) {
        jobs.remove(id)?.cancel()
        state.update { list -> list.filterNot { it.id == id } }
    }

    fun sendWhenReady(value: Boolean) { pending.value = value }

    fun fail(id: String, message: String) = change(id) { it.copy(done = null, error = message) }

    fun clear() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        state.value = emptyList()
        pending.value = false
    }

    private fun change(id: String, next: (Upload) -> Upload) = state.update { list -> list.map { if (it.id == id) next(it) else it } }

    private fun start(upload: Upload) {
        val item = upload.item ?: return
        jobs[upload.id] = scope.launch {
            try {
                val file = slots.withPermit { send(item, upload.smaller) { part -> change(upload.id) { it.copy(progress = part) } } }
                change(upload.id) { it.copy(done = file, progress = 1f) }
            } catch (e: Exception) {
                ensureActive()
                change(upload.id) { it.copy(error = uploadProblem(e)) }
            }
        }
    }
}

/** Why one file didn't go, in the owner's terms. The host's own reason wins when it gave one. */
internal fun uploadProblem(e: Exception): String = when {
    e is HttpFailure && e.code == 413 -> "Too large. Nod takes files up to 90 MB."
    e is HttpFailure && e.code in 400..499 && e.serverMessage() != null -> checkNotNull(e.serverMessage())
    e is HttpFailure && e.code == 415 -> "Nod doesn’t take this kind of file."
    e is SecurityException || e is java.io.FileNotFoundException -> "This file can’t be read any more. Choose it again."
    e is HttpFailure -> "Your Nod couldn’t save this file."
    else -> "Upload stopped. Check your connection."
}

/** A photo at up to 2048 px, re-encoded. Location and camera details don't survive that, which is the point of Smaller. */
internal fun ContentResolver.shrink(item: MediaItem): ByteArray {
    val picture = decode(item.uri, 2048)
    return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}
