package io.github.ichiro786.nodandroid.data

import android.graphics.Color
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ProviderLogosTest {
    private val url = "https://logos.composio.dev/api/notes"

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
