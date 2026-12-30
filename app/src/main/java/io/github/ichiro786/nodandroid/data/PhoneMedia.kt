package io.github.ichiro786.nodandroid.data

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something on this phone the owner can attach. [taken] is epoch milliseconds. */
internal data class MediaItem(
    val uri: Uri, val name: String, val mime: String, val taken: Long = 0, val size: Long = 0, val durationMs: Long = 0,
    val album: String? = null,
) {
    val video get() = mime.startsWith("video/")
    val picture get() = mime.startsWith("image/")
}

/** How much of the photo library Android lets Nod see. */
internal enum class MediaAccess { None, Partial, Full }

internal data class MediaAlbum(val id: String?, val name: String, val count: Int)

/** The phone's own library. Behind an interface so the picker's screens can be tested without a device. */
internal interface PhoneMedia {
    fun access(video: Boolean): MediaAccess
    /** Only what the photo grid needs. Files and Camera work without any of these. */
    val permissions: Array<String>
    suspend fun albums(video: Boolean): List<MediaAlbum>
    suspend fun page(video: Boolean, album: String?, query: String, offset: Int, limit: Int): List<MediaItem>
    suspend fun thumbnail(item: MediaItem): Bitmap?
    suspend fun picture(item: MediaItem, side: Int): Bitmap?
    /** Name, type and size of files chosen in a system screen. */
    suspend fun describe(uris: List<Uri>): List<MediaItem>
}

internal const val MediaPage = 90

internal class DeviceMedia(private val context: Context) : PhoneMedia {
    private val resolver: ContentResolver get() = context.contentResolver
    private val thumbs = object : LruCache<Uri, Bitmap>(24 * 1024) {
        override fun sizeOf(key: Uri, value: Bitmap) = value.byteCount / 1024
    }
    private val decoding: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4)

    override val permissions: Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    override fun access(video: Boolean): MediaAccess {
        fun has(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
        return when {
            has(permissions[if (video && Build.VERSION.SDK_INT >= 33) 1 else 0]) -> MediaAccess.Full
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Partial
            else -> MediaAccess.None
        }
    }

    private fun table(video: Boolean) = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    override suspend fun albums(video: Boolean): List<MediaAlbum> = withContext(Dispatchers.IO) {
        val counts = linkedMapOf<String, Pair<String, Int>>()
        var all = 0
        resolver.query(table(video), arrayOf(MediaStore.MediaColumns.BUCKET_ID, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME), null, null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use {
            while (it.moveToNext()) {
                all++
                val id = it.getString(0) ?: continue
                counts[id] = (it.getString(1) ?: "Phone storage") to (counts[id]?.second ?: 0) + 1
            }
        }
        listOf(MediaAlbum(null, "Recent", all)) + counts.map { (id, value) -> MediaAlbum(id, value.first, value.second) }.sortedByDescending { it.count }
    }

    override suspend fun page(video: Boolean, album: String?, query: String, offset: Int, limit: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val columns = listOfNotNull(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DURATION.takeIf { video }).toTypedArray()
        val where = listOfNotNull("${MediaStore.MediaColumns.BUCKET_ID}=?".takeIf { album != null },
            "(${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.BUCKET_DISPLAY_NAME} LIKE ?)".takeIf { query.isNotBlank() })
            .joinToString(" AND ").ifEmpty { null }
        val values = (listOfNotNull(album) + if (query.isBlank()) emptyList() else List(2) { "%${query.trim()}%" }).toTypedArray().ifEmpty { null }
        val order = "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC"
        val cursor = if (Build.VERSION.SDK_INT >= 30) resolver.query(table(video), columns, Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, values)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, order)
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
        }, null) else resolver.query(table(video), columns, where, values, "$order LIMIT $limit OFFSET $offset")
        checkNotNull(cursor).use { rows -> buildList {
            // Some providers ignore paging hints. Never materialise an entire gallery on one request.
            while (size < limit && rows.moveToNext()) add(rows.item(video))
        } }
    }

    private fun Cursor.item(video: Boolean) = MediaItem(
        ContentUris.withAppendedId(table(video), getLong(0)), getString(1) ?: if (video) "Video" else "Photo",
        getString(2) ?: if (video) "video/mp4" else "image/jpeg", getLong(3) * 1000, getLong(4), if (video) getLong(6) else 0, getString(5),
    )

    override suspend fun thumbnail(item: MediaItem): Bitmap? {
        thumbs[item.uri]?.let { return it }
        return withContext(decoding) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) resolver.loadThumbnail(item.uri, Size(320, 320), null)
                else if (item.video) MediaMetadataRetriever().let { reader ->
                    try { reader.setDataSource(context, item.uri); reader.getFrameAtTime(0) } finally { reader.release() }
                } else resolver.decode(item.uri, 320)
            }.getOrNull()?.also { thumbs.put(item.uri, it) }
        }
    }

    override suspend fun picture(item: MediaItem, side: Int): Bitmap? =
        if (item.video) thumbnail(item) else withContext(decoding) { runCatching { resolver.decode(item.uri, side) }.getOrNull() }

    override suspend fun describe(uris: List<Uri>) = withContext(Dispatchers.IO) { uris.map { resolver.describe(it) } }
}

internal fun ContentResolver.describe(uri: Uri): MediaItem {
    var name: String? = null
    var size = 0L
    runCatching {
        query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) { name = it.getString(0); if (!it.isNull(1)) size = it.getLong(1) }
        }
    }
    return MediaItem(uri, name?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Attachment", getType(uri) ?: "application/octet-stream", size = size)
}

/** Decodes no more pixels than needed, upright. */
internal fun ContentResolver.decode(uri: Uri, side: Int): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(this, uri)) { decoder, info, _ ->
        val scale = side.toFloat() / maxOf(info.size.width, info.size.height)
        if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / side).coerceAtLeast(1) }
    return checkNotNull(openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) })
}

/** An empty file the system camera can write one photo or video into. It lives in the cache and is never added to the gallery. */
internal fun cameraTarget(context: Context, video: Boolean): Uri {
    val folder = File(context.cacheDir, "activity-exports/camera").apply { mkdirs() }
    folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
    val file = File.createTempFile(if (video) "Video-" else "Photo-", if (video) ".mp4" else ".jpg", folder)
    return FileProvider.getUriForFile(context, "${context.packageName}.activity-export", file)
}
