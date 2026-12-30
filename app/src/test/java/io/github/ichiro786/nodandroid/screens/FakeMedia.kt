package io.github.ichiro786.nodandroid.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import io.github.ichiro786.nodandroid.data.*

/** A small photo library: drawn landscapes, so nothing real is needed to see the picker at work. */
internal class FakeMedia : PhoneMedia {
    var allowed = MediaAccess.Full
    var count = 75
    var duplicateRow = false
    var unreadable = false
    override val permissions = arrayOf("android.permission.READ_MEDIA_IMAGES")
    override fun access(video: Boolean) = allowed

    private fun all(video: Boolean) = List(if (video) minOf(count, 6) else count) { n ->
        MediaItem(Uri.parse("content://media/${if (video) "video" else "image"}/$n"), if (video) "Clip $n.mp4" else "IMG_${2000 + n}.jpg",
            if (video) "video/mp4" else "image/jpeg", System.currentTimeMillis() - n * 7_200_000L, 2_400_000, if (video) 9_000L + n * 13_000 else 0,
            if (n % 3 == 0) "Screenshots" else "Camera")
    }

    override suspend fun albums(video: Boolean) = all(video).let { items ->
        listOf(MediaAlbum(null, "Recent", items.size)) + items.groupBy { it.album }.map { (name, list) -> MediaAlbum(name, checkNotNull(name), list.size) }
    }

    override suspend fun page(video: Boolean, album: String?, query: String, offset: Int, limit: Int) =
        all(video).let { if (duplicateRow) it.take(1) + it else it }.filter { (album == null || it.album == album) && it.name.contains(query, true) }.drop(offset).take(limit)

    override suspend fun thumbnail(item: MediaItem) = draw(item, 240, 240)
    override suspend fun picture(item: MediaItem, side: Int) = draw(item, 900, 1200)
    override suspend fun describe(uris: List<Uri>) = uris.map {
        if (unreadable && it.lastPathSegment == "1") throw SecurityException("Grant expired")
        MediaItem(it, "File.pdf", "application/pdf", size = 1000)
    }

    private fun draw(item: MediaItem, w: Int, h: Int): Bitmap {
        val n = item.uri.lastPathSegment!!.toInt()
        val hue = (n * 47f) % 360
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).run {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.HSVToColor(floatArrayOf(hue, .35f, .95f)), Color.HSVToColor(floatArrayOf((hue + 40) % 360, .5f, .7f)), Shader.TileMode.CLAMP)
            drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
            paint.color = Color.argb(220, 255, 244, 220)
            drawCircle(w * (.25f + (n % 5) * .12f), h * .3f, w * .1f, paint)
            paint.color = Color.HSVToColor(floatArrayOf((hue + 160) % 360, .4f, .4f))
            drawOval(-w * .3f, h * .62f, w * .8f, h * 1.4f, paint)
            paint.color = Color.HSVToColor(floatArrayOf((hue + 170) % 360, .45f, .3f))
            drawOval(w * .3f, h * .7f, w * 1.4f, h * 1.5f, paint)
        }
        return bitmap
    }
}
