package io.github.ichiro786.nodandroid.screens

import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.NodApi
import io.github.ichiro786.nodandroid.data.Pairing
import io.github.ichiro786.nodandroid.data.LibraryIconCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AppImageTest : ScreenRig() {
    @Test fun malformedCatalogIconFallsThroughToARealPairedBitmapAndReusesIt() = runBlocking {
        val api = NodApi(checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48))), host)
        val catalog = "apps/catalog/custom/icon"
        val paired = "apps/" + uuid(66) + "/icon"
        host.pictures[catalog] = byteArrayOf(1, 2, 3)
        host.pictures[paired] = rule.activity.resources.openRawResource(R.drawable.app_qontext).use { it.readBytes() }
        val cache = LibraryIconCache(fetch = api::appIcon)
        val sources = listOf("https://other.example/icon", catalog, paired)
        val mark = checkNotNull(cache.load(sources))
        assertTrue(mark.width in 1..256 && mark.height in 1..256)
        assertSame(mark, cache.peek(sources))
        assertSame(mark, cache.load(sources))
        assertEquals(listOf("GET "+catalog, "GET "+paired), host.requests.map { it.first })
        host.pictures[paired] = ByteArray(256 * 1024 + 1)
        assertNull(api.appIcon(paired))
    }
}
