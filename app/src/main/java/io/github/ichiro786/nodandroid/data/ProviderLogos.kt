package io.github.ichiro786.nodandroid.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.Xml
import androidx.core.graphics.PathParser
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

// v0.11.4 src/providers/composio/integrations.ts catalogLogo. No URL resolution, queries,
// fragments, userinfo, ports, escapes, subdomains, or arbitrary per-account tracking URLs.
private val providerLogo = Regex(
    """https://(?:logos\.composio\.dev/api/([a-z0-9_-]+)|assets\.composio\.dev/logos/([a-z0-9][a-z0-9_.-]*)\.(?:svg|png|webp|jpe?g|ico))""",
    RegexOption.IGNORE_CASE,
)

internal fun providerLogoName(url: String): String? {
    if (url.length > 2048) return null
    val match = providerLogo.matchEntire(url) ?: return null
    return match.groupValues[1].ifEmpty { match.groupValues[2] }.lowercase()
}

internal fun catalogMark(slug: String, url: String?): String? {
    catalogIconPath(slug, url)?.let { return it }
    val name = providerLogoName(url ?: return null) ?: return null
    return url.takeIf { name == slug || name == slug.removeSuffix("_mcp") }
}

/** Deliberately not derived from NodApi.client. No pairing key, cookies, referrer or redirects. */
internal class ProviderLogos(transport: Interceptor? = null) {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(6, TimeUnit.SECONDS).apply { transport?.let(::addInterceptor) }.build()

    suspend fun fetch(url: String): Bitmap? = withContext(Dispatchers.IO) {
        require(providerLogoName(url) != null)
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code >= 500) throw IOException("Logo temporarily unavailable")
            if (response.code != 200) return@use null
            val body = response.body ?: return@use null
            val type = body.contentType() ?: return@use null
            if (type.type != "image") return@use null
            val source = body.source()
            if (source.request(256L * 1024 + 1)) return@use null
            val bytes = source.readByteArray()
            if (type.subtype == "svg+xml") staticLogo(bytes.decodeToString())
            else rasterLogo(bytes, type.subtype)
        }
    }
}

internal fun rasterLogo(bytes: ByteArray, subtype: String): Bitmap? {
    if (bytes.isEmpty() || subtype !in setOf("png", "jpeg", "webp", "gif", "bmp", "x-icon", "vnd.microsoft.icon")) return null
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val edge = maxOf(options.outWidth, options.outHeight)
    if (options.outWidth <= 0 || options.outHeight <= 0 || edge > 2048) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (edge / options.inSampleSize > 256) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

// Only decode errors are authoritative misses. Network reads happen outside this boundary.
internal fun staticLogo(text: String): Bitmap? = try {
    if (text.length > 128 * 1024 || '&' in text || '[' in text || "<!ENTITY" in text) null
    else drawStaticLogo(text)
} catch (_: Exception) {
    null
}

private fun parser(text: String) = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    setInput(text.reader())
}

private fun logoColor(value: String): Int = Color.parseColor(
    if (value.length == 4 && value.startsWith('#')) "#" + value.drop(1).map { "$it$it" }.joinToString("")
    else value
)

// Read local paint servers first: Composio often puts defs after the paths that use them.
private fun gradients(text: String): Map<String, Shader> {
    if ("linearGradient" !in text) return emptyMap()
    val xml = parser(text)
    fun attr(name: String) = xml.getAttributeValue(null, name)
    fun coordinate(name: String) = attr(name)?.toFloat() ?: 0f
    val result = mutableMapOf<String, Shader>()
    var count = 0
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType != XmlPullParser.START_TAG) continue
        require(++count <= 512 && xml.depth <= 24)
        if (xml.name != "linearGradient" || attr("gradientUnits") != "userSpaceOnUse") continue
        val id = attr("id") ?: continue
        val x1 = coordinate("x1")
        val y1 = coordinate("y1")
        val x2 = coordinate("x2")
        val y2 = coordinate("y2")
        require(listOf(x1, y1, x2, y2).all { it.isFinite() })
        val colors = mutableListOf<Int>()
        val offsets = mutableListOf<Float>()
        while (xml.nextTag() == XmlPullParser.START_TAG) {
            require(xml.name == "stop" && colors.size < 32 && ++count <= 512)
            colors += logoColor(attr("stop-color") ?: "black")
            val offset = coordinate("offset")
            require(offset in (offsets.lastOrNull() ?: 0f)..1f)
            offsets += offset
            require(xml.nextTag() == XmlPullParser.END_TAG)
        }
        require(colors.size >= 2)
        result["url(#$id)"] = LinearGradient(x1, y1, x2, y2, colors.toIntArray(), offsets.toFloatArray(), Shader.TileMode.CLAMP)
    }
    return result
}

private val transformOp = Regex("""(translate|scale|rotate)\(([^()]*)\)""")
private val separators = Regex("""[\s,]+""")

private fun Canvas.applyTransforms(value: String) {
    require(value.length <= 512)
    var remaining = value.trim()
    while (remaining.isNotEmpty()) {
        val op = transformOp.matchAt(remaining, 0) ?: error("Unsupported transform")
        val args = op.groupValues[2].trim().split(separators).map { it.toFloat() }
        require(args.all { it in -10000f..10000f })
        when (op.groupValues[1]) {
            "translate" -> translate(args[0], args.getOrElse(1) { 0f })
            "scale" -> scale(args[0], args.getOrElse(1) { args[0] })
            "rotate" -> if (args.size == 1) rotate(args[0]) else rotate(args[0], args[1], args[2])
        }
        remaining = remaining.drop(op.value.length).trimStart(' ', ',')
    }
}

/** Static geometry only. No WebView, resource resolution, scripts, CSS engine or entity expansion. */
private fun drawStaticLogo(text: String): Bitmap? {
    val gradients = gradients(text)
    val xml = parser(text)
    val side = 160
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val fills = mutableListOf("black")
    fun attr(name: String) = xml.getAttributeValue(null, name)
    fun number(name: String) = attr(name)?.toFloat() ?: 0f
    var defs = false
    var count = 0
    var drawn = false
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType == XmlPullParser.END_TAG) {
            if (xml.name == "defs") defs = false
            canvas.restore()
            fills.removeAt(fills.lastIndex)
            continue
        }
        if (xml.eventType != XmlPullParser.START_TAG) continue
        if (++count > 512 || xml.depth > 24) return null
        canvas.save()
        val style = attr("style")?.split(';')?.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }.orEmpty()
        fills.add(style["fill"] ?: attr("fill") ?: fills.last())
        if (xml.name == "defs") defs = true
        if (defs) continue
        attr("transform")?.let { canvas.applyTransforms(it) }
        if (xml.depth == 1) {
            if (xml.name != "svg") return null
            val box = attr("viewBox")?.trim()?.split(Regex("[ ,\\s]+"))?.map { it.toFloat() } ?: return null
            if (box.size != 4 || !box.all { it.isFinite() } || box[2] <= 0 || box[3] <= 0) return null
            val scale = side / maxOf(box[2], box[3])
            canvas.translate((side - box[2] * scale) / 2, (side - box[3] * scale) / 2)
            canvas.scale(scale, scale)
            canvas.translate(-box[0], -box[1])
            continue
        }
        if (xml.name == "g" || xml.name == "title" || xml.name == "desc") continue
        val fill = fills.last()
        if (fill == "none") continue
        paint.shader = gradients[fill]
        paint.color = if (paint.shader == null) logoColor(fill) else Color.BLACK
        when (xml.name) {
            "path" -> {
                val path = PathParser.createPathFromPathData(attr("d") ?: return null)
                if ((style["fill-rule"] ?: attr("fill-rule")) == "evenodd") path.fillType = Path.FillType.EVEN_ODD
                canvas.drawPath(path, paint)
            }
            "rect" -> {
                val x = number("x")
                val y = number("y")
                canvas.drawRoundRect(x, y, x + number("width"), y + number("height"), number("rx"), number("rx"), paint)
            }
            "circle" -> canvas.drawCircle(number("cx"), number("cy"), number("r"), paint)
            else -> return null
        }
        drawn = true
    }
    return bitmap.takeIf { drawn }
}
