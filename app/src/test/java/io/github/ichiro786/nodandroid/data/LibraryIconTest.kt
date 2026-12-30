package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.appInitial
import io.github.ichiro786.nodandroid.ui.screens.bundledAppIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class LibraryIconTest {
    private val catalog = "apps/catalog/custom/icon"
    private val account = "apps/01234567-89ab-cdef-0123-456789abcdef/icon"

    @Test fun host0114ServicesDirectPluginsAndChannelAssetsHaveOfflineMarks() {
        val inventory = listOf("gmail", "googlecalendar", "googledrive", "googlesheets", "googledocs",
            "slack", "notion", "linear", "n8n", "outlook", "qontext", "telegram", "whatsapp",
            "composio", "discord", "server")
        for (slug in inventory) {
            val icon = bundledAppIcon(slug)
            assertNotNull(slug, icon)
            assertEquals(icon, bundledAppIcon("${slug}_mcp"))
        }
        assertEquals(bundledAppIcon("googlecalendar"), bundledAppIcon("Google Calendar"))
        assertNull(bundledAppIcon("unknown"))
        assertEquals("C", appInitial("  Custom account", "other"))
        assertEquals("?", appInitial("", ""))
    }

    @Test fun cacheCoalescesAndRetriesMissBeforeExpiringSuccess() = runBlocking {
        var now = 0L
        val calls = mutableListOf<String>()
        val cache = LibraryIconCache<String>({ now }) { path ->
            calls += path
            yield()
            path.takeUnless { it == catalog && now == 0L }
        }
        val paths = listOf("https://tracker.example/pixel", "apps/catalog/../secret/icon", catalog, catalog, account)
        val results = List(10) { async { cache.load(paths) } }.awaitAll()
        assertEquals(List(10) { account }, results)
        assertEquals(listOf(catalog, account), calls)
        assertEquals(account, cache.peek(paths))
        now = 15_001L
        assertEquals(catalog, cache.load(paths))
        assertEquals(listOf(catalog, account, catalog), calls)
        now += 300_000L
        assertNull(cache.peek(paths))
        assertNull(catalogIconPath("other", "/api/$catalog"))
        assertEquals(catalog, catalogIconPath("custom_mcp", "/api/$catalog"))
    }

    @Test fun cancellationAndTransportFailuresNeverPoisonCache() = runBlocking {
        var count = 0
        val cache = LibraryIconCache<String> {
            when (++count) {
                1 -> throw CancellationException()
                2 -> throw IOException()
                else -> "recovered"
            }
        }
        val paths = listOf(catalog)
        assertTrue(runCatching { cache.load(paths) }.exceptionOrNull() is CancellationException)
        assertNull(cache.load(paths))
        assertEquals(1_500L, cache.retryDelayMs(paths))
        assertEquals("recovered", cache.load(paths))
        assertNull(LibraryIconCache<String> { null }.peek(paths))
        repeat(64) { cache.load(listOf("apps/catalog/a$it/icon")) }
        assertNull(cache.peek(paths))
    }
}
