package io.github.ichiro786.nodandroid.data

import android.graphics.BitmapFactory
import android.graphics.Color
import io.github.ichiro786.nodandroid.ui.screens.bundledAppIcon
import io.github.ichiro786.nodandroid.ui.screens.needsLightPlate
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ProviderLogosTest {
    private val url = "https://logos.composio.dev/api/notes"

    @Test fun complexProviderMarksAreAvailableOffline() {
        val resources = RuntimeEnvironment.getApplication().resources
        for (slug in listOf("jira", "asana", "trello", "zoom", "clickup", "supabase", "github")) {
            val id = checkNotNull(bundledAppIcon(slug))
            assertEquals(id, bundledAppIcon("${slug}_mcp"))
            val bitmap = checkNotNull(BitmapFactory.decodeResource(resources, id))
            assertEquals(160, bitmap.width)
            assertTrue(slug, (0 until 160 step 8).any { y ->
                (0 until 160 step 8).any { x -> Color.alpha(bitmap.getPixel(x, y)) > 128 }
            })
            if (slug == "github") assertTrue(needsLightPlate(bitmap))
            if (slug == "asana") assertFalse(needsLightPlate(bitmap))
        }
    }

    @Test fun forwardGradientStylesAndShortColorsRespectGroupTransforms() {
        val mark = checkNotNull(staticLogo("""<svg viewBox="0 0 160 160">
            <g transform="translate(40 40) scale(2)" style="fill: url(#paint)">
              <rect width="40" height="40"/>
            </g>
            <circle cx="10" cy="10" r="6" fill="#fff"/>
            <defs><linearGradient id="paint" gradientUnits="userSpaceOnUse" x2="40">
              <stop stop-color="#f00"/><stop offset="1" stop-color="#00f"/>
            </linearGradient></defs></svg>"""))
        assertEquals(Color.WHITE, mark.getPixel(10, 10))
        assertEquals(Color.TRANSPARENT, mark.getPixel(30, 30))
        assertTrue(Color.red(mark.getPixel(45, 70)) > 200)
        assertTrue(Color.blue(mark.getPixel(115, 70)) > 200)
    }

    @Test fun malformedArtIsCachedUntilTheUiRetry() = runBlocking {
        var now = 0L
        var calls = 0
        val cache = LibraryIconCache({ now }) {
            calls++
            staticLogo("""<svg viewBox="0 0 1 1"><path fill="bad-color" d="M0 0"/></svg>""")
        }
        assertNull(cache.load(listOf(url)))
        assertEquals(ICON_MISS_TTL_MS, cache.retryDelayMs(listOf(url)))
        now = ICON_MISS_TTL_MS - 1
        assertNull(cache.load(listOf(url)))
        assertEquals(1, calls)
        now++
        assertNull(cache.load(listOf(url)))
        assertEquals(2, calls)
    }

    @Test fun onlyTheExactProviderAndMatchingServiceAreAccepted() {
        val asset = "https://assets.composio.dev/logos/notes.svg"
        assertEquals(listOf(url), NodIntegration("notes", "Notes", logoUrl = url).iconPaths())
        assertEquals(asset, catalogMark("notes_mcp", asset))
        assertFalse(isSafeAppIconPath(url))
        for (rejected in listOf("$url?token=x", "$url#fragment", "$url/../notes", "${url}_other",
            url.replace("https://", "https://a:b@"), url.replace(".dev", ".dev.example.org"),
            asset.replace(".svg", ".html"), asset.replace("notes", "%2e%2e/notes"))) {
            assertNull(rejected, catalogMark("notes", rejected))
        }
    }

    @Test fun staticProviderPathsAreRenderedWithoutSendingAPairingKey() = runBlocking {
        val svg = """<svg viewBox="0 0 128 128" fill="none" xmlns="http://www.w3.org/2000/svg">
            <g clip-path="url(#clip)"><path d="M32 32H96V96H32Z" fill="#FF0000"/></g>
            <defs><clipPath id="clip"><rect width="128" height="128" fill="white"/></clipPath></defs></svg>"""
        val loader = ProviderLogos(Interceptor { chain ->
            val request = chain.request()
            assertEquals(url, request.url.toString())
            for (header in listOf("Authorization", "Cookie", "Referer")) assertNull(request.header(header))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(svg.toResponseBody("image/svg+xml".toMediaType())).build()
        })
        val mark = checkNotNull(loader.fetch(url))
        assertEquals(Color.RED, mark.getPixel(80, 80))
        assertEquals(Color.TRANSPARENT, mark.getPixel(0, 0))
        assertNull(staticLogo("<!DOCTYPE svg [<!ENTITY x 'text'>]>$svg"))
        assertNull(staticLogo("<svg viewBox='0 0 1 1'><image href='https://example.org'/></svg>"))
    }
}
