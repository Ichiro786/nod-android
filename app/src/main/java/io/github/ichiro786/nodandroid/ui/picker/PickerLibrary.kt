package io.github.ichiro786.nodandroid.ui.picker

import android.net.Uri
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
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
    var offset = 0
    var complete by mutableStateOf(false)
    val total get() = albums.firstOrNull()?.count ?: 0
}

@Stable
internal class PickerLibrary(val media: PhoneMedia) {
    private fun readAccess(video: Boolean) = try { media.access(video) } catch (_: SecurityException) { MediaAccess.None }
    private var photos by mutableStateOf(readAccess(false))
    private var videos by mutableStateOf(readAccess(true))
    fun access(video: Boolean) = if (video) videos else photos
    var problem by mutableStateOf<String?>(null)

    /** Permission activities and OEM pickers may be missing, blocked, or already in flight. */
    fun launchExternal(fallback: String, launch: () -> Unit) {
        problem = null
        try { launch() } catch (e: CancellationException) { throw e }
        catch (_: RuntimeException) { problem = fallback }
    }

    /** A cloud provider can revoke one grant between delivery and getType(). Keep the others. */
    suspend fun readSelection(uris: List<Uri>): List<MediaItem> {
        val results = mutableListOf<MediaItem>()
        val unique = uris.distinct()
        for (uri in unique.take(MaxFiles)) {
            try {
                if (uri.scheme == "content") results += media.describe(listOf(uri))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Report below, without revealing a provider path. */ }
        }
        problem = when {
            results.size < minOf(unique.size, MaxFiles) -> "Some files couldn’t be read. Choose them again or try Files."
            unique.size > MaxFiles -> "Only the first $MaxFiles files were added."
            else -> null
        }
        return results
    }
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
        val nextPhotos = readAccess(false)
        val nextVideos = readAccess(true)
        if (photos != nextPhotos || videos != nextVideos || nextPhotos == MediaAccess.Partial || nextVideos == MediaAccess.Partial) {
            job?.cancel()
            photos = nextPhotos
            videos = nextVideos
            shelves.forEach { (video, shelf) ->
                if (access(video) != MediaAccess.Full) {
                    shelf.items = emptyList()
                    shelf.albums = emptyList()
                    shelf.album = null
                }
            }
            version++
        }
    }

    fun choose(video: Boolean, album: MediaAlbum) { shelf(video).album = album.takeIf { it.id != null }; version++ }

    fun search(text: String) { if (text != query) { query = text; version++ } }

    fun reload() { version++ }

    /** Restarts whenever access, album or search changes. */
    @Composable
    fun Load(video: Boolean) {
        val shelf = shelf(video)
        val access = access(video)
        LaunchedEffect(video, version, access) {
            if (access == MediaAccess.None) return@LaunchedEffect
            job?.cancel()
            if (query.isNotEmpty()) delay(180)
            shelf.loading = true
            shelf.failed = false
            try {
                val page = media.page(video, shelf.album?.id, query, 0, MediaPage)
                shelf.offset = page.size
                shelf.complete = page.size < MediaPage
                shelf.items = page.distinctBy { it.uri }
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
                val before = shelf.items.size
                val next = media.page(video, shelf.album?.id, query, shelf.offset, MediaPage)
                shelf.offset += next.size
                shelf.items = (shelf.items + next).distinctBy { it.uri }
                shelf.complete = next.size < MediaPage || shelf.items.size == before
            } catch (_: Exception) {
                ensureActive()
                shelf.complete = true
            }
        }
    }
}
