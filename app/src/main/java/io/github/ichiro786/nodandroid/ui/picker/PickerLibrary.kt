package io.github.ichiro786.nodandroid.ui.picker

import androidx.compose.runtime.*
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One tab's worth of the library, loaded a page at a time as the grid reaches the end. */
@Stable
internal class Shelf {
    var album by mutableStateOf<MediaAlbum?>(null)
    var albums by mutableStateOf<List<MediaAlbum>>(emptyList())
    var items by mutableStateOf<List<MediaItem>>(emptyList())
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)
    var complete by mutableStateOf(false)
    val total get() = albums.firstOrNull()?.count ?: 0
}

@Stable
internal class PickerLibrary(val media: PhoneMedia) {
    var access by mutableStateOf(media.access())
        private set
    /** Android was asked and said no, so asking again may do nothing. */
    var refused by mutableStateOf(false)
    var query by mutableStateOf("")
        private set
    private val shelves = mapOf(false to Shelf(), true to Shelf())
    private var version by mutableIntStateOf(0)
    private var job: Job? = null
    var manage: () -> Unit = {}

    fun shelf(video: Boolean) = checkNotNull(shelves[video])

    /** Coming back from Settings or the "select photos" screen can change what is visible. */
    fun recheck() {
        val now = media.access()
        if (now != access || now == MediaAccess.Partial) { access = now; version++ }
    }

    fun choose(video: Boolean, album: MediaAlbum) { shelf(video).album = album.takeIf { it.id != null }; version++ }

    fun search(text: String) { if (text != query) { query = text; version++ } }

    fun reload() { version++ }

    /** Restarts whenever access, album or search changes. */
    @Composable
    fun Load(video: Boolean) {
        val shelf = shelf(video)
        LaunchedEffect(video, version, access) {
            if (access == MediaAccess.None) return@LaunchedEffect
            job?.cancel()
            if (query.isNotEmpty()) delay(180)
            shelf.loading = true
            shelf.failed = false
            try {
                shelf.items = media.page(video, shelf.album?.id, query, 0, MediaPage).also { shelf.complete = it.size < MediaPage }
                shelf.loading = false
                shelf.albums = media.albums(video)
            } catch (_: Exception) {
                ensureActive()
                shelf.failed = true
                shelf.loading = false
            }
        }
    }

    fun more(video: Boolean, scope: CoroutineScope) {
        val shelf = shelf(video)
        if (shelf.complete || shelf.loading || job?.isActive == true) return
        job = scope.launch {
            try {
                val next = media.page(video, shelf.album?.id, query, shelf.items.size, MediaPage)
                shelf.items = (shelf.items + next).distinctBy { it.uri }
                shelf.complete = next.size < MediaPage
            } catch (_: Exception) {
                ensureActive()
                shelf.complete = true
            }
        }
    }
}
